# Re-check with the current reference model

After the runs, the requirement `Pragma: no-cache` of RFC 6749, Section 5.1, which the frozen model omitted, was added to the model of MSC Logger 2.
Re-checking the 25 recorded runs with the current model gives the same deviations for every run, since Dex sends `Pragma: no-cache`.

| Run | Deviations (frozen model) | Deviations (current model) |
|---|---|---|
| conforming-1 | none | none |
| conforming-2 | none | none |
| conforming-3 | none | none |
| conforming-4 | none | none |
| conforming-5 | none | none |
| state-checked-1 | constraint:C3, missing:T4, missing:T5, unexpected:Error | constraint:C3, missing:T4, missing:T5, unexpected:Error |
| state-checked-2 | constraint:C3, missing:T4, missing:T5, unexpected:Error | constraint:C3, missing:T4, missing:T5, unexpected:Error |
| state-checked-3 | constraint:C3, missing:T4, missing:T5, unexpected:Error | constraint:C3, missing:T4, missing:T5, unexpected:Error |
| state-checked-4 | constraint:C3, missing:T4, missing:T5, unexpected:Error | constraint:C3, missing:T4, missing:T5, unexpected:Error |
| state-checked-5 | constraint:C3, missing:T4, missing:T5, unexpected:Error | constraint:C3, missing:T4, missing:T5, unexpected:Error |
| csrf-1 | constraint:C3, constraint:C7 | constraint:C3, constraint:C7 |
| csrf-2 | constraint:C3, constraint:C7 | constraint:C3, constraint:C7 |
| csrf-3 | constraint:C3, constraint:C7 | constraint:C3, constraint:C7 |
| csrf-4 | constraint:C3, constraint:C7 | constraint:C3, constraint:C7 |
| csrf-5 | constraint:C3, constraint:C7 | constraint:C3, constraint:C7 |
| redirect-strict-1 | constraint:C1, missing:T2, missing:T3, missing:T4, missing:T5, unexpected:Error | constraint:C1, missing:T2, missing:T3, missing:T4, missing:T5, unexpected:Error |
| redirect-strict-2 | constraint:C1, missing:T2, missing:T3, missing:T4, missing:T5, unexpected:Error | constraint:C1, missing:T2, missing:T3, missing:T4, missing:T5, unexpected:Error |
| redirect-strict-3 | constraint:C1, missing:T2, missing:T3, missing:T4, missing:T5, unexpected:Error | constraint:C1, missing:T2, missing:T3, missing:T4, missing:T5, unexpected:Error |
| redirect-strict-4 | constraint:C1, missing:T2, missing:T3, missing:T4, missing:T5, unexpected:Error | constraint:C1, missing:T2, missing:T3, missing:T4, missing:T5, unexpected:Error |
| redirect-strict-5 | constraint:C1, missing:T2, missing:T3, missing:T4, missing:T5, unexpected:Error | constraint:C1, missing:T2, missing:T3, missing:T4, missing:T5, unexpected:Error |
| client-secret-post-1 | field:T4.Authorization, malformed:T4 | field:T4.Authorization, malformed:T4 |
| client-secret-post-2 | field:T4.Authorization, malformed:T4 | field:T4.Authorization, malformed:T4 |
| client-secret-post-3 | field:T4.Authorization, malformed:T4 | field:T4.Authorization, malformed:T4 |
| client-secret-post-4 | field:T4.Authorization, malformed:T4 | field:T4.Authorization, malformed:T4 |
| client-secret-post-5 | field:T4.Authorization, malformed:T4 | field:T4.Authorization, malformed:T4 |
