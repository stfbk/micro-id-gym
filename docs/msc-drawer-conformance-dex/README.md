# Frozen reference model applied to an independent OpenID Provider (Dex)

The reference model `reference-oidc-code-confidential.json` of MSC Logger 2 was refined while it was tested on
other deployments. To check it on a deployment it had never seen, it was frozen (SHA-256 of its semantic content in `model.sha256`,
verified by `evaluate.py` before every check) and applied unchanged to [Dex](https://dexidp.io) v2.41.1, an
OpenID Provider written independently of the deployments used to build the model.

What was written for Dex, before running the checker:

- `config-dex.json`: the Endpoint List and labels of MSC Logger 2 for Dex (deployment-specific, not part of the model);
- `expected.json`: the deviations expected in each scenario, derived from the specifications and from what the scenario does.

## Run

```
python3 make_config.py          # writes dex-config.yaml from .env (create .env with TEST_USER, TEST_USER_PASSWORD, RP_CLIENT_SECRET)
docker compose up -d
JAVA_HOME=... python3 evaluate.py
```

`evaluate.py` runs five scenarios five times each through the logger proxy, with the test Client `rp/rp.py`
and the scripted browser `verify_flow.py`, and writes `results.md`.

## Result

See `results.md`: all 25 runs reported exactly the expected deviations; Dex itself conforms to the model.

The frozen model is in `reference-model-frozen.json`. After the runs, `Pragma: no-cache` (RFC 6749, Section 5.1) was added to the current model of MSC Logger 2; `recheck-current-model.md` shows that the 25 recorded runs give the same deviations with it.
