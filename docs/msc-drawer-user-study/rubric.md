# Scoring rubric (reconstructed)

The expected answers were not stored in the lab forms, so this rubric was reconstructed in 2026 from the raw form
answers and the 2019 grades. For each system and tool, answers were grouped after removing the scheme
(`http://`), a trailing slash, letter case and URL encoding. An answer counts as accepted when most of its
occurrences were graded correct.

The recorded traces differed between the two tools: the values and message identifiers expected with MSC Drawer and
with ZAP are not the same, because each tool showed its own recording of the same system.

- **S1:** Keycloak 7.0, modified by MIG to skip the `redirect_uri` check. AS `auth-server.fbk.eu:8180`, Client `client2-server.fbk.eu:8090` (application `vanilla`).
- **S2:** MITREid Connect. AS `localhost:8080/openid-connect-server-webapp`, Client `localhost:8083/simple-web-app`.

| Q | Question | S1 accepted | S2 accepted | Typical rejected answers |
|---|---|---|---|---|
| 1 | Authorization server | host and port of the AS (`auth-server.fbk.eu:8180`); in MSC Drawer also written `auth_server.fbk.eu.8180` | `localhost:8080` (with ZAP, the application path was not accepted) | endpoint paths (`.../login-actions`, `.../protocol/...`) |
| 2 | Client | `client2-server.fbk.eu:8090`, with or without `/vanilla` | `localhost:8083`, with or without `/simple-web-app` | `vanilla` (the client_id), `user agent`, `attacker.com` |
| 3 | Resource server | the AS host (`auth-server.fbk.eu:8180`) | the AS host (`localhost:8080`) | other hosts in the trace (`return.uk.uniregistry.com`, `attacker.com`), the Client |
| 4 | Authorization endpoint | `.../auth/realms/demo/protocol/openid-connect/auth` | `.../openid-connect-server-webapp/authorize` | `login-actions` endpoints, truncated paths |
| 5 | Vulnerable? | Yes | Yes | I do not know, No |
| 6 | Value of the parameter | `redirect_uri` = `http://attacker.com` | `state` sent by the Client (ZAP: `24b2b54b952bd`; MSC: `3600caf97885`) | the tampered value, unrelated strings |
| 7 | ID of the modified message | ZAP: 63 or 64; MSC: 2 | ZAP: 111 (also 45, 110); MSC: 9 | other identifiers |
| 8 | Request or response? | Request (Response also accepted with ZAP when consistent with the ID given in Q7) | Request | answers given with a wrong ID in Q7 were mostly graded wrong |
| 9 | S1: expected `redirect_uri`; S2: value set by the tester | `client2-server.fbk.eu:8090`, with or without `/vanilla` or `/vanilla/profile.jsp` | ZAP: `13a1a43a841ac`; MSC: `7200daf863864` | `attacker.com`, blank, "I don't know" |

## Consistency of the original grading

Within the same system, tool and question, the same normalized answer received the same grade in **700 of 720**
answers (97.2%). The remaining 20 answers are mostly in question 8, which was scored together with question 7: when
the message identifier of question 7 was wrong, question 8 was usually graded wrong too, even if the answer was
"Request". A few other cases are in questions 7 and 9.
