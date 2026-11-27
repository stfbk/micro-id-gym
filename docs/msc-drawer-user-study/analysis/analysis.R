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
  glmer(formula, data = d, family = binomial, nAGQ = 20,
        control = glmerControl(optimizer = "bobyqa"))
}
report <- function(m) {
  co <- summary(m)$coefficients
  ci <- confint(m, parm = "beta_", method = "Wald")
  out <- data.frame(estimate = co[, 1], se = co[, 2], OR = exp(co[, 1]),
                    OR_low = exp(ci[, 1]), OR_high = exp(ci[, 2]), p = co[, 4])
  print(round(out, 4))
  cat("Random intercept SD (participant):",
      round(attr(VarCorr(m)$participant, "stddev"), 3), "\n")
}

f_main  <- correct ~ tool + system + lab + question + (1 | participant)
f_inter <- correct ~ tool * system + lab + question + (1 | participant)

cat("\n== Main model: answered questions (Table in the paper) ==\n")
m_obs <- fit_glmm(obs, f_main)
report(m_obs)

cat("\n== Tool x System interaction (likelihood-ratio test) ==\n")
m_obs_i <- fit_glmm(obs, f_inter)
print(anova(m_obs, m_obs_i))

cat("\n== Sensitivity: unanswered questions of the 4 missing sessions counted as wrong ==\n")
itt <- ans
itt$correct[is.na(itt$correct)] <- 0
m_itt <- fit_glmm(itt, f_main)
report(m_itt)

cat("\n== Robustness variants (effect of Tool) ==\n")
obs$item <- interaction(obs$question, obs$system)
obs$date <- factor(obs$date)
tool_row <- function(m) {
  co <- summary(m)$coefficients["toolZAP", ]
  c(OR = exp(co[1]), low = exp(co[1] - 1.96 * co[2]), high = exp(co[1] + 1.96 * co[2]), p = co[4])
}
m_items <- fit_glmm(obs, correct ~ tool + lab + item + (1 | participant))
cat("Item (Question x System):\n"); print(round(tool_row(m_items), 4)); print(anova(m_obs, m_items))
m_date <- fit_glmm(obs, correct ~ tool + system + lab + question + date + (1 | participant))
cat("With date:\n"); print(round(tool_row(m_date), 4)); print(anova(m_obs, m_date))
# Models with more than one random-effects term only support the Laplace approximation (nAGQ = 1)
m_sess <- glmer(correct ~ tool + system + lab + question + (1 | participant) + (1 | participant:tool), data = obs,
                family = binomial, control = glmerControl(optimizer = "bobyqa"))
cat("Session random intercept (participant:tool), Laplace approximation:\n"); print(round(tool_row(m_sess), 4)); print(VarCorr(m_sess))
# Random slope for Tool (correlated); nAGQ > 1 is not available with more than one random effect term
m_slope <- glmer(correct ~ tool + system + lab + question + (1 + tool | participant), data = obs,
                 family = binomial, control = glmerControl(optimizer = "bobyqa"))
cat("Random slope (1 + tool | participant), Laplace approximation:\n"); print(round(tool_row(m_slope), 4)); print(VarCorr(m_slope))
# keep sessions without a questionnaire (consulted_internet = NA); drop only those with a reported consultation
m_noint <- fit_glmm(subset(obs, is.na(consulted_internet) | consulted_internet != 1), f_main)
cat("Without sessions with Internet consultation:\n"); print(round(tool_row(m_noint), 4))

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
