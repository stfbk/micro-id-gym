# Replication script for the controlled user study on MSC Drawer vs. ZAP.
# Run from the replication-package folder:  Rscript analysis/analysis.R
# Requires: lme4 (install.packages("lme4"))

suppressPackageStartupMessages(library(lme4))

ans <- read.csv("data/answers.csv", stringsAsFactors = FALSE)
ans$tool     <- relevel(factor(ans$tool), ref = "MSCDrawer")
ans$system   <- relevel(factor(ans$system), ref = "S1")
ans$lab      <- factor(ans$lab)
ans$question <- factor(ans$question)
ans$participant <- factor(ans$participant)

cat("== Accuracy by tool (answered questions) ==\n")
obs <- subset(ans, !is.na(correct))
print(aggregate(correct ~ tool, obs, function(x) c(n = length(x), correct = sum(x), acc = mean(x))))

cat("\n== Accuracy by tool and system ==\n")
print(aggregate(correct ~ tool + system, obs, mean))

fit_glmm <- function(d, formula) {
  # adaptive Gauss-Hermite quadrature: only for a single scalar random intercept
  glmer(formula, data = d, family = binomial, nAGQ = 20,
        control = glmerControl(optimizer = "bobyqa"))
}
fit_laplace <- function(d, formula) {
  # models with a random slope or several random terms: Laplace approximation (nAGQ = 1)
  glmer(formula, data = d, family = binomial,
        control = glmerControl(optimizer = "bobyqa", optCtrl = list(maxfun = 1e5)))
}
report <- function(m) {
  co <- summary(m)$coefficients
  ci <- confint(m, parm = "beta_", method = "Wald")
  out <- data.frame(estimate = co[, 1], se = co[, 2], OR = exp(co[, 1]),
                    OR_low = exp(ci[, 1]), OR_high = exp(ci[, 2]), p = co[, 4])
  print(round(out, 4))
  print(VarCorr(m), comp = c("Std.Dev.", "Variance"))
  cat("singular fit:", isSingular(m), "\n")
}
tool_row <- function(m) {
  co <- summary(m)$coefficients["toolZAP", ]
  c(OR = exp(co[1]), low = exp(co[1] - 1.96 * co[2]), high = exp(co[1] + 1.96 * co[2]), p = co[4])
}

obs$item <- interaction(obs$question, obs$system)   # 18 items: questions 5-9 differ between the systems
obs$date <- factor(obs$date)

# Main model: Item (Question x System) as fixed effect, Tool varying within participants (random slope)
f_main <- correct ~ tool + lab + item + (1 + tool | participant)

cat("\n== Main model: Item + random slope for Tool, answered questions (Laplace) ==\n")
m_main <- fit_laplace(obs, f_main)
report(m_main)

cat("\n== Does the random slope improve on the random intercept? (likelihood-ratio test, Laplace) ==\n")
m_int_lap <- fit_laplace(obs, correct ~ tool + lab + item + (1 | participant))
print(anova(m_int_lap, m_main))

cat("\n== Item vs. Question + System (random intercept, AGQ 20) ==\n")
m_qs  <- fit_glmm(obs, correct ~ tool + system + lab + question + (1 | participant))
m_it  <- fit_glmm(obs, correct ~ tool + lab + item + (1 | participant))
print(anova(m_qs, m_it))

cat("\n== Tool x System interaction on the main model ==\n")
m_inter <- fit_laplace(obs, correct ~ tool * system + lab + item + (1 + tool | participant))
print(anova(m_main, m_inter))

cat("\n== Variants (effect of Tool) ==\n")
itt <- ans; itt$correct[is.na(itt$correct)] <- 0
itt$item <- interaction(itt$question, itt$system)
rows <- list(
  "Main model" = m_main,
  "Missing sessions counted as wrong" = fit_laplace(itt, f_main),
  "Without sessions with Internet consultation" =
    fit_laplace(subset(obs, is.na(consulted_internet) | consulted_internet != 1), f_main),
  "With date of the experiment" = fit_laplace(obs, correct ~ tool + lab + item + date + (1 + tool | participant)),
  "Random intercept only (AGQ 20)" = m_it,
  "Question and System instead of Item, random intercept (AGQ 20)" = m_qs,
  "Question and System instead of Item, random slope" =
    fit_laplace(obs, correct ~ tool + system + lab + question + (1 + tool | participant)),
  "Session random intercept instead of slope" =
    fit_laplace(obs, correct ~ tool + lab + item + (1 | participant) + (1 | participant:tool))
)
for (k in names(rows)) { cat(sprintf("%-70s", k)); print(round(tool_row(rows[[k]]), 4)) }
cat("n answers (ITT):", nrow(itt), " without Internet:", nrow(subset(obs, is.na(consulted_internet) | consulted_internet != 1)), "\n")
cat("date LRT:\n"); print(anova(m_main, rows[["With date of the experiment"]]))

cat("\n== Per-participant check: Wilcoxon signed-rank on paired scores ==\n")
ses <- read.csv("data/sessions.csv", stringsAsFactors = FALSE)
ses <- subset(ses, completed == 1)
w <- reshape(ses[, c("participant", "tool", "n_correct")], idvar = "participant",
             timevar = "tool", direction = "wide")
w <- na.omit(w)
d <- w$n_correct.MSCDrawer - w$n_correct.ZAP
cat("paired participants:", nrow(w), " better/worse/equal with MSC Drawer:",
    sum(d > 0), sum(d < 0), sum(d == 0), " mean difference:", round(mean(d), 2), "\n")
# exact test on the non-zero differences (ties among |d| are handled by coin, if available)
if (requireNamespace("coin", quietly = TRUE)) {
  print(coin::wilcoxsign_test(n_correct.MSCDrawer ~ n_correct.ZAP, data = w,
                              distribution = "exact", zero.method = "Wilcoxon"))
} else {
  print(wilcox.test(w$n_correct.MSCDrawer, w$n_correct.ZAP, paired = TRUE))
}

cat("\n== Feedback questionnaire (answers 4-5 counted as Yes for Q1, Q2) ==\n")
q1 <- read.csv("data/questionnaire_lab1_intermediate.csv", stringsAsFactors = FALSE)
q2 <- read.csv("data/questionnaire_lab2_final.csv", stringsAsFactors = FALSE)
fb <- rbind(data.frame(tool = q1$lab1_tool, Q1 = q1$Q1_enough_time, Q2 = q1$Q2_no_difficulty, Q4 = q1$Q4_consulted_internet),
            data.frame(tool = q2$lab2_tool, Q1 = q2$Q1_enough_time, Q2 = q2$Q2_no_difficulty, Q4 = q2$Q4_consulted_internet))
print(aggregate(cbind(n = 1, Q1_yes = Q1 >= 4, Q2_yes = Q2 >= 4, Q4_yes = Q4 == 1) ~ tool, fb, sum))
for (k in c("Q5_more_useful", "Q6a_more_intuitive", "Q6b_more_difficult", "Q7_would_use")) {
  cat(k, ":\n"); print(table(q2[[k]]))
}
