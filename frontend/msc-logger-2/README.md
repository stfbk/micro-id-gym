# MSC Logger 2

Capture component of MSC Drawer, rewritten so that it implements the approach described in the paper
(Phases 1–2), and sends the enriched events to the unchanged MSC Drawer web app (Phase 3, rendering).

It replaces the original `msc-logger.jar` (Burp extension, May 2020) in `../pentesting-tools`, whose behaviour
differed from the paper in four ways:

| | Original logger (2020) | MSC Logger 2 |
|---|---|---|
| Interception (Phase 1) | Whitelist of substrings in host, headers, parameters, body | Endpoint List: host and path of each endpoint, with the actor exposing it |
| Relevance filtering (Phase 2) | None beyond the whitelist | Field Relevance Configuration: expected methods, content types, required headers |
| Messages that fail filtering | Discarded | Retained (`keepAnomalous`, default true) and marked anomalous, with the reasons: a message to a known endpoint keeps its label and is reported by the checker as malformed; a message to an endpoint not in the list is `Unclassified` |
| Semantic labels | `METHOD host/path` or status code | Request, Response, Notification, Error, refined per protocol (e.g. AuthRequest, TokenRequest) |
| Sender of a request | Always `User Agent` | Actor bound to the proxy listener that received it (e.g. browser vs. Client back-channel) |
| Metadata | All parameters, no location | Configured protocol parameters, with their location (query, body, JSON, redirect, header); credentials not stored |
| Event log | None | Optional JSONL log of the event tuples |

## Automated conformance check (Phase 4)

`eu.fbk.msclogger.conformance.Checker` compares a run (the JSONL event log) against a reference model and
reports every deviation:

```
java -cp msc-logger-2.jar eu.fbk.msclogger.conformance.Checker config/reference-oidc-code-confidential.json events.jsonl
```

The reference model has three parts:

- **`transitions`:** the mandated messages, each with its label, sender, receiver, required fields, expected values, and field locations.
- **`auxiliary`:** the labels of implementation-specific messages that are allowed but not mandated, such as the login page.
- **`constraints`:** single-event constraints (`oneOf`), cross-event constraints (`equal`), and `absentIfViolated`. The last one states that a transition must not occur after a given constraint is violated; for example, the Client must not redeem the code after receiving a mismatching `state`.

The checker verifies four things:

- **Completeness:** every mandated transition is observed.
- **Order:** the observed transitions follow the reference order.
- **Absence of unauthorized transitions:** events that are unknown, duplicated, sent between the wrong actors, anomalous, or errors are reported.
- **Fields and constraints:** required fields, expected values and locations, and the constraints above hold.

Matching is linear: each event is matched to the first unmatched transition with the same label. Branching, legitimate repetitions such as a second login or a reloaded page, and the content of opaque tokens such as the claims of the ID Token are therefore not handled.

## Build and test

```
./build.sh
```

This needs JDK 11 or later. The legacy Burp Extender API interfaces are taken from the original jar at compile time only. The script produces `msc-logger-2.jar` and runs the tests in `test/`.

## Configuration

`config/oidc-example.json` is an example for an OIDC deployment with an authorization server on `localhost:8080` and a Client on `localhost:5050`. The fields are:

- **`listeners`:** maps each proxy listener port to the actor whose traffic it receives. For example, `8081` is the browser, i.e. the User-Agent, and `8082` is the Client, whose HTTP client must be configured to use that port as its proxy for back-channel requests.
- **`endpoints`:** the Endpoint List. Each entry has the actor, host, and path, and the Field Relevance Configuration of that endpoint: `methods`, `contentTypes`, `requiredHeaders`.
- **`labels`:** protocol-specific refinements of the generic labels. The first matching rule applies, matched by generic label, path, and required parameters.
- **`metadata`:** the protocol parameters to extract.
- **`webapp` and `sessionId`:** where to send the events. The session is the one entered in the web app.
- **`eventLog`:** optional JSONL file of the event tuples.

## Run

**In Burp Suite:**
1. Load `msc-logger-2.jar` as a Java extension (Extender → Extensions → Add).
2. Set `MSC_LOGGER_CONFIG` to the configuration file before starting Burp, or place it at `~/msc-logger.json`.
3. Add one proxy listener per entry of `listeners`, e.g. `127.0.0.1:8081` and `127.0.0.1:8082`.

**Standalone:** a plain-HTTP proxy, with no Burp and no TLS.

```
java -cp msc-logger-2.jar eu.fbk.msclogger.StandaloneProxy config/oidc-example.json
```

The Burp adapter has been compiled against the Extender API but not yet run inside Burp.
