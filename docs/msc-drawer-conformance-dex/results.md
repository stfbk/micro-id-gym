# Frozen reference model applied to Dex (independent OpenID Provider)

Model SHA-256 ac65e3c35e1c2cb7..., unchanged. 5 runs per scenario.

| Scenario | Expected deviations | Reported deviations | Runs as expected | Identical in all runs |
|---|---|---|---|---|
| conforming | none | none (conforms) | 5/5 | yes |
| state-checked | constraint:C3, missing:T4, missing:T5, unexpected:Error | constraint:C3, missing:T4, missing:T5, unexpected:Error | 5/5 | yes |
| csrf | constraint:C3, constraint:C7 | constraint:C3, constraint:C7 | 5/5 | yes |
| redirect-strict | constraint:C1, missing:T2, missing:T3, missing:T4, missing:T5, unexpected:Error | constraint:C1, missing:T2, missing:T3, missing:T4, missing:T5, unexpected:Error | 5/5 | yes |
| client-secret-post | field:T4.Authorization, malformed:T4 | field:T4.Authorization, malformed:T4 | 5/5 | yes |
