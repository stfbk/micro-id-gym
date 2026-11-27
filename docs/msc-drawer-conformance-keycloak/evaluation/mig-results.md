# Automated check on the MIG vulnerable Keycloak 7 (systems of the 2019 user study)

5 runs per scenario. "Flagged" = the checker reports the constraint encoding the vulnerability.

| Scenario | Vulnerable | Runs | Flagged as vulnerable | Deviations reported (identical in all runs?) |
|---|---|---|---|---|
| mig-base-safe | no | 5 | 0/5 | none (conforms) (yes) |
| mig-base-vuln | no | 5 | 0/5 | none (conforms) (yes) |
| mig-s1-attack-safe | no | 5 | 0/5 | constraint:C1, missing:T2, missing:T3, missing:T4, missing:T5, unexpected:Error (yes) |
| mig-s1-attack-vuln | yes | 5 | 5/5 | constraint:C1, missing:T3, missing:T4, missing:T5 (yes) |
| mig-s2-attack-safe | no | 5 | 0/5 | constraint:C3, missing:T4, missing:T5, unexpected:Error (yes) |
| mig-s2-attack-vuln | yes | 5 | 5/5 | constraint:C3, constraint:C7 (yes) |

Vulnerable runs flagged: 10/10; non-vulnerable runs flagged: 0/20.
