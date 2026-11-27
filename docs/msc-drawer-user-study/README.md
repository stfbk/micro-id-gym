# Replication package — MSC Drawer vs. ZAP controlled user study

Data and analysis scripts for the controlled user study in
*MSC Drawer: Visual and Automated Conformance Analysis of Identity Management Protocol Traces*.

The study was run at the University of Trento on 27 November and 17 December 2019 with 42 students.
A preliminary summary appeared in Bisegna et al., ETAA 2020.

Participation was voluntary. All participants gave their informed consent, which covered the public release of the anonymized data. The data contain no names or e-mail addresses: participants are identified only as P01–P42.

## Design

Every participant took part in two labs. Each lab used a different system and a different tool:

| Group | Lab 1 | Lab 2 | Participants |
|---|---|---|---|
| A | S1 with ZAP | S2 with MSC Drawer | 12 |
| B | S1 with MSC Drawer | S2 with ZAP | 11 |
| C | S2 with ZAP | S1 with MSC Drawer | 11 |
| D | S2 with MSC Drawer | S1 with ZAP | 8 |

- **S1:** an OAuth deployment with a missing check of `redirect_uri`.
- **S2:** an OAuth deployment with a missing check of `state`.
- **Group assignment:** participants were assigned to groups so as to balance their background, as reported in the pre-experiment survey.
- **Missing sessions:** four participants (three in Group A, one in Group C) left before Lab 2. Their Lab 2 answers are coded `NA`.

## Data (`data/`)

All participants are identified by pseudonymous IDs (`P01`–`P42`). E-mail addresses and free-text answers have been removed.

| File | Content |
|---|---|
| `answers.csv` | One row per participant × lab × question (756 rows): `participant, group, date, lab, system, vulnerability, tool, question (1–9), correct (1/0/NA), consulted_internet (1/0/NA)` |
| `sessions.csv` | One row per participant × lab (84 rows): `date`, `completed`, `duration_min`, `n_correct` (out of 9), `consulted_internet` |

`date` is the date on which the participant took part (12 participants on 27 November 2019, 30 on 17 December 2019). `consulted_internet` comes from Q4 of the questionnaire at the end of that lab (NA when the questionnaire was not filled in).
| `questionnaire_lab1_intermediate.csv` | Questionnaire at the end of Lab 1, 38 responses, by group (not linked to participant IDs) |
| `questionnaire_lab2_final.csv` | Final questionnaire at the end of Lab 2, 36 responses, with Q5–Q7 asked once about both labs |

**Questionnaire coding**
- **Q1** (*I had enough time to perform the tasks*) and **Q2** (*I experienced no difficulty in detecting the vulnerability*) use a 1–5 scale: 1 = Disagree, 2 = Partially disagree, 3 = Neither, 4 = Partially agree, 5 = Agree. The paper counts 4–5 as *Yes*.
- **Q4** (*Did you consult the Internet?*) was coded by hand from the free-text answer: 1 = yes, 0 = no.

**Data-cleaning notes**
- **Test response removed:** one test submission in the Group D intermediate questionnaire (16 December 2019, nonsense text) was removed.
- **Ambiguous Q4 answer:** one Group A answer to Q4 (*"the content of the questionnaire on the introduction part"*) is ambiguous and is coded as 1, as in the paper.
- **Shared e-mail address:** two participants (one in Group C, one in Group D) submitted the forms with the same e-mail address. Their two final-questionnaire responses are assigned to them in an arbitrary order. Their coded Q1, Q2 and Q4 answers are identical, so per-tool counts do not depend on that order.

## Analysis (`analysis/`)

- `analysis.R` reproduces the results reported in the paper (output in `analysis_output.txt`). It needs R with `lme4`; `coin` is optional and enables the exact Wilcoxon test. It computes:
  - accuracies by tool and by tool × system;
  - the **main model** `correct ~ tool + lab + item + (1 + tool | participant)`, where `item` is the 18-level Question × System factor, fitted with the Laplace approximation (the only one `lme4` offers for a random slope), with odds ratios and 95% Wald CIs;
  - likelihood-ratio tests: random slope vs. random intercept, Item vs. separate Question and System, Tool × System interaction, date of the experiment;
  - the variants of the robustness table (unanswered questions counted as wrong, without Internet consultation, with date, random intercept only with 20-point adaptive quadrature, Question + System, session random intercept);
  - the per-participant Wilcoxon signed-rank test;
  - the feedback counts.

  Run it from this folder:

  ```
  Rscript analysis/analysis.R
  ```

- `glmm_check.py` and `robustness_check.py` are an independent implementation in plain Python 3, with no third-party packages, of the **random-intercept** models (maximum likelihood with 20-point Gauss–Hermite quadrature). They reproduce the random-intercept variants of the robustness table; they do not implement the random slope of the main model.

  ```
  python3 analysis/glmm_check.py                   # Question + System, random intercept
  python3 analysis/glmm_check.py itt               # unanswered counted as wrong
  python3 analysis/robustness_check.py items       # Item, random intercept
  python3 analysis/robustness_check.py date        # + date of the experiment
  python3 analysis/robustness_check.py session     # + random intercept per participant x tool (a few minutes)
  python3 analysis/robustness_check.py nointernet  # without the 6 sessions with Internet consultation
  ```

- `analysis_v1_question_system.R` and `analysis_output_v1.txt` are the previous version of the analysis, whose main model had separate Question and System factors and a random intercept only.

## Questions (identical wording for all groups, except where noted)

1. Authorization server (URL)
2. Client (URL)
3. Resource server (URL)
4. What is the authorization endpoint?
5. Is the protocol vulnerable due to a missing check of the `redirect_uri` (S1) / `state` (S2) parameter?
6. What is the value of the `redirect_uri` parameter (S1) / of the `state` parameter provided by the client (S2)?
7. Which is the ID of the HTTP message where the tester changed the value of the parameter?
8. Is it a request or a response?
9. S1: what should be the value of `redirect_uri` without the intervention of the tester? S2: which is the new value of `state` set by the tester?

Questions 1–4 are identical for the two systems; questions 5–9 are parallel but specific to each vulnerability.

The accepted answers are in [rubric.md](rubric.md).

## Training (about one hour, before the labs)

An online form, given by members of the research group, that alternated explanations and exercises in this order:

1. OAuth roles and the Authorization Code Grant (RFC 6749).
2. The two vulnerabilities of the study (missing check of `redirect_uri`, missing check of `state`), each with the steps a tester follows to check it (not how to exploit it).
3. ZAP: intercepting traffic with the proxied browser, the Sites and History views, an exercise on a screenshot, and a working example (an OAuth flow with PKCE run through ZAP, two questions on the authorization request).
4. MSC Drawer: reading an MSC and the names of its entities, and a working example on a hosted MSC Drawer instance (two questions on the authorization request).

Tools: ZAP 2.8.0 (the stable release available in October 2019) and the original 2019 MSC Drawer logger.

Participants were told that they would not be graded, that they could not cooperate, and that each lab lasted at most 30 minutes.
