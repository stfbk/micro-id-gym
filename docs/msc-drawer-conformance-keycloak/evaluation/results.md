# Conformance checker: evaluation on Keycloak traces

- Mutated traces: 270; with all expected deviations reported: 270; with additional (unexpected) deviations: 0
- Unmodified conforming traces: 10; reported as conforming: 10
- Live scenarios: 6; matching the expected deviations exactly: 6

## By operator (10 conforming bases each)

| Category | Operator | Expected | Detected | Extra |
|---|---|---|---|---|
| missing message | delete-T1 | missing:T1 | 10/10 | - |
| missing message | delete-T2 | missing:T2 | 10/10 | - |
| missing message | delete-T3 | missing:T3 | 10/10 | - |
| missing message | delete-T4 | missing:T4 | 10/10 | - |
| missing message | delete-T5 | missing:T5 | 10/10 | - |
| wrong order | swap-T1-T2 | order:T1<T2 | 10/10 | - |
| wrong order | swap-T2-T3 | order:T2<T3 | 10/10 | - |
| wrong order | swap-T3-T4 | order:T3<T4 | 10/10 | - |
| wrong order | swap-T4-T5 | order:T4<T5 | 10/10 | - |
| extra message | replay-T3 | unexpected:duplicate:Callback | 10/10 | - |
| extra message | replay-T4 | unexpected:duplicate:TokenRequest | 10/10 | - |
| extra message | insert-error | unexpected:Error | 10/10 | - |
| extra message | insert-anomalous | unexpected:anomalous | 10/10 | - |
| wrong value | tamper-T3-state | constraint:C3, constraint:C7 | 10/10 | - |
| wrong value | tamper-T2-state | constraint:C2 | 10/10 | - |
| wrong value | tamper-T1-redirect | constraint:C1, constraint:C6 | 10/10 | - |
| wrong value | tamper-T4-redirect | constraint:C6 | 10/10 | - |
| wrong value | tamper-T3-code | constraint:C4, constraint:C5 | 10/10 | - |
| wrong value | tamper-T4-code | constraint:C5 | 10/10 | - |
| wrong value | tamper-T1-response_type | value:T1.response_type | 10/10 | - |
| wrong value | tamper-T5-token_type | value:T5.token_type | 10/10 | - |
| wrong value | tamper-T5-cache | value:T5.Cache-Control | 10/10 | - |
| missing field | drop-T5-pragma | field:T5.Pragma | 10/10 | - |
| missing field | drop-T1-state | field:T1.state | 10/10 | - |
| missing field | drop-T4-authorization | field:T4.Authorization | 10/10 | - |
| missing field | drop-T5-id_token | field:T5.id_token | 10/10 | - |
| wrong location | move-T4-code-query | location:T4.code | 10/10 | - |

## Live scenarios

| Scenario | Description | Reported deviations | As expected |
|---|---|---|---|
| conforming | conforming | none (conforms) | yes |
| state-checked | tampered state, Client rejects | constraint:C3, missing:T4, missing:T5, unexpected:Error | yes |
| csrf | tampered state, Client accepts | constraint:C3, constraint:C7 | yes |
| redirect-strict | unregistered redirect_uri, strict AS | constraint:C1, missing:T2, missing:T3, missing:T4, missing:T5, unexpected:Error | yes |
| redirect-lax | unregistered redirect_uri, wildcard AS | constraint:C1, missing:T3, missing:T4, missing:T5 | yes |
| client-secret-post | client credentials in the body | field:T4.Authorization, malformed:T4 | yes |

## Limits (10 conforming bases each)

| Case | Category | Ground truth | Correct verdict | Reported deviations (example) |
|---|---|---|---|---|
| two-logins | legitimate variant | no deviation | 0/10 | unexpected:duplicate:AuthRequest, unexpected:duplicate:AuthResponse, unexpected:duplicate:Callback, unexpected:duplicate:TokenRequest, unexpected:duplicate:TokenResponse |
| reload-auth | legitimate variant | no deviation | 0/10 | unexpected:duplicate:AuthRequest |
| idtoken-nonce | deviation inside a token | nonce-mismatch | 0/10 | none |

## Traces not matching expectations

- none
