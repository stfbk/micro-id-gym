"""Runs the conformance checker on every trace in expected.json and compares the reported deviations
with the expected ones.

Usage: python3 evaluation/evaluate.py
Writes evaluation/report.json and evaluation/results.md.

A trace counts as detected when every expected deviation code is reported; extra codes are false alarms.
Duplicate codes (e.g. two anomalous events) are counted once.
"""
import collections, json, os, subprocess

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
TOOL = os.path.join(ROOT, '..', '..', 'frontend', 'msc-logger-2')
JAVA = os.path.join(os.environ.get('JAVA_HOME', '/usr'), 'bin', 'java')
expected = json.load(open(os.path.join(HERE, 'expected.json')))

report_path = os.path.join(HERE, 'report.json')
subprocess.run([JAVA, '-cp', os.path.join(TOOL, 'msc-logger-2.jar'), 'eu.fbk.msclogger.conformance.Checker',
                os.path.join(TOOL, 'config', 'reference-oidc-code-confidential.json')]
               + [os.path.join(ROOT, t) for t in expected] + ['--json', report_path], check=True,
               stdout=subprocess.DEVNULL)
reports = {os.path.relpath(r['run'], ROOT): r for r in json.load(open(report_path))}

rows = []
for trace, info in expected.items():
    got = sorted({v['code'] for v in reports[trace]['violations']})
    exp = info['expected']
    rows.append(dict(info, trace=trace, got=got, detected=set(exp) <= set(got),
                     extra=sorted(set(got) - set(exp)), missed=sorted(set(exp) - set(got))))

lines = ['# Conformance checker: evaluation on Keycloak traces', '']
mut = [r for r in rows if r['operator'] not in ('none', 'live') and not r['operator'].startswith('limit-')]
lim = [r for r in rows if r['operator'].startswith('limit-')]
conf = [r for r in rows if r['operator'] == 'none']
live = [r for r in rows if r['operator'] == 'live']
lines.append(f"- Mutated traces: {len(mut)}; with all expected deviations reported: {sum(r['detected'] for r in mut)}; "
             f"with additional (unexpected) deviations: {sum(bool(r['extra']) for r in mut)}")
lines.append(f"- Unmodified conforming traces: {len(conf)}; reported as conforming: {sum(not r['got'] for r in conf)}")
lines.append(f"- Live scenarios: {len(live)}; matching the expected deviations exactly: "
             f"{sum(r['detected'] and not r['extra'] for r in live)}")
lines += ['', '## By operator (10 conforming bases each)', '', '| Category | Operator | Expected | Detected | Extra |', '|---|---|---|---|---|']
by_op = collections.OrderedDict()
for r in mut:
    by_op.setdefault((r['category'], r['operator']), []).append(r)
for (cat, op), rs in by_op.items():
    extra = sorted({c for r in rs for c in r['extra']})
    lines.append(f"| {cat} | {op} | {', '.join(rs[0]['expected'])} | {sum(r['detected'] for r in rs)}/{len(rs)} | {', '.join(extra) or '-'} |")
lines += ['', '## Live scenarios', '', '| Scenario | Description | Reported deviations | As expected |', '|---|---|---|---|']
for r in live:
    lines.append(f"| {r['base']} | {r['category']} | {', '.join(r['got']) or 'none (conforms)'} | {'yes' if r['detected'] and not r['extra'] else 'NO'} |")
lines += ['', '## Limits (10 conforming bases each)', '',
          '| Case | Category | Ground truth | Correct verdict | Reported deviations (example) |', '|---|---|---|---|---|']
by_lim = collections.OrderedDict()
for r in lim:
    by_lim.setdefault(r['operator'], []).append(r)
for op, rs in by_lim.items():
    correct = sum(r['detected'] and not r['extra'] for r in rs)
    gt = ', '.join(rs[0]['expected']) or 'no deviation'
    lines.append(f"| {op[6:]} | {rs[0]['category']} | {gt} | {correct}/{len(rs)} | {', '.join(rs[0]['got']) or 'none'} |")
problems = [r for r in rows if not r['operator'].startswith('limit-')
            and (not r['detected'] or r['extra'] or (r['operator'] == 'none' and r['got']))]
lines += ['', '## Traces not matching expectations', '']
lines += [f"- {r['trace']}: missed {r['missed']}, extra {r['extra']}" for r in problems] or ['- none']
open(os.path.join(HERE, 'results.md'), 'w').write('\n'.join(lines) + '\n')
print('\n'.join(lines))
