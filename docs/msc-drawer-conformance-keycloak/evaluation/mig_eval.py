"""Runs the S1/S2 scenarios on the MIG vulnerable Keycloak 7 of the 2019 user study, five times each, and
checks every captured run with the conformance checker.

Usage: python3 evaluation/mig_eval.py   (needs mig-s1/ running, the MSC Drawer web app, and JAVA_HOME)
Writes evaluation/mig-results.md and evaluation/mig-report.json.

Ground truth: whether the deployment is vulnerable in each scenario is known by construction
(KEYCLOAKVULN on the AS, CHECK_STATE on the Client). A run is flagged as vulnerable when the checker reports
the constraint that encodes the vulnerability: C1 together with a delivered authorization response (S1, the code
reaches an unregistered redirect URI), or C7 (S2, the Client redeems a code after a mismatching state).
"""
import json, os, subprocess

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
TOOL = os.path.join(ROOT, '..', '..', 'frontend', 'msc-logger-2')
JAVA = os.path.join(os.environ['JAVA_HOME'], 'bin', 'java')
REPS = 5
ATTACKER = 'REDIRECT_URI=http://attacker.localhost:6060/cb'
SAFE, VULN = 'localhost:9100', 'localhost:9101'

# name, AS, Client env, browser options, vulnerable?, attack attempted?
SCENARIOS = [
    ('mig-base-safe',        SAFE, '',              '',               False, False),
    ('mig-base-vuln',        VULN, '',              '',               False, False),
    ('mig-s1-attack-safe',   SAFE, ATTACKER,        '',               False, True),
    ('mig-s1-attack-vuln',   VULN, ATTACKER,        '',               True,  True),
    ('mig-s2-attack-safe',   SAFE, '',              '--tamper-state', False, True),
    ('mig-s2-attack-vuln',   SAFE, 'CHECK_STATE=0', '--tamper-state', True,  True),
]


def flagged(codes):
    s1 = 'constraint:C1' in codes and 'missing:T2' not in codes     # code delivered to an unregistered redirect URI
    s2 = 'constraint:C7' in codes                                  # code redeemed after a mismatching state
    return s1 or s2


rows, report = [], {}
for name, host, rpenv, vopts, vulnerable, attack in SCENARIOS:
    for k in range(1, REPS + 1):
        run = f'{name}-{k}'
        env = dict(os.environ, AS_HOST=host, REALM_PATH='/auth/realms/demo')
        subprocess.run([os.path.join(ROOT, 'run_scenario.sh'), run, rpenv, vopts], env=env, cwd=ROOT,
                       stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        out = subprocess.run([JAVA, '-cp', os.path.join(TOOL, 'msc-logger-2.jar'), 'eu.fbk.msclogger.conformance.Checker',
                              os.path.join(TOOL, 'config', 'reference-oidc-code-confidential.json'),
                              os.path.join(ROOT, 'runs', run, 'events.jsonl'), '--json', os.path.join(ROOT, 'runs', run, 'check.json')],
                             capture_output=True, text=True)
        res = json.load(open(os.path.join(ROOT, 'runs', run, 'check.json')))[0]
        codes = sorted({v['code'] for v in res['violations']})
        report[run] = codes
        rows.append((name, vulnerable, attack, codes, flagged(codes)))

lines = ['# Automated check on the MIG vulnerable Keycloak 7 (systems of the 2019 user study)', '',
         f'{REPS} runs per scenario. "Flagged" = the checker reports the constraint encoding the vulnerability.', '',
         '| Scenario | Vulnerable | Runs | Flagged as vulnerable | Deviations reported (identical in all runs?) |', '|---|---|---|---|---|']
tp = fp = fn = tn = 0
for name, *_ in SCENARIOS:
    rs = [r for r in rows if r[0] == name]
    vul = rs[0][1]
    nflag = sum(r[4] for r in rs)
    same = all(r[3] == rs[0][3] for r in rs)
    tp += nflag if vul else 0; fn += (len(rs) - nflag) if vul else 0
    fp += nflag if not vul else 0; tn += (len(rs) - nflag) if not vul else 0
    lines.append(f"| {name} | {'yes' if vul else 'no'} | {len(rs)} | {nflag}/{len(rs)} | {', '.join(rs[0][3]) or 'none (conforms)'} ({'yes' if same else 'NO'}) |")
lines += ['', f'Vulnerable runs flagged: {tp}/{tp + fn}; non-vulnerable runs flagged: {fp}/{fp + tn}.']
open(os.path.join(HERE, 'mig-results.md'), 'w').write('\n'.join(lines) + '\n')
json.dump(report, open(os.path.join(HERE, 'mig-report.json'), 'w'), indent=1)
print('\n'.join(lines))
