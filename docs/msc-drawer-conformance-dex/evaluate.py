"""Runs the five scenarios on Dex, 5 times each, and checks every run with the frozen reference model.
Usage: python3 evaluate.py   (needs Dex up: docker compose up -d). Writes results.md and report.json."""
import hashlib, json, os, subprocess
HERE = os.path.dirname(os.path.abspath(__file__))
TOOL = os.path.join(HERE, '..', '..', 'frontend', 'msc-logger-2')
MODEL = os.path.join(HERE, 'reference-model-frozen.json')   # the model as frozen before the runs
JAVA = os.path.join(os.environ['JAVA_HOME'], 'bin', 'java')
frozen = open(os.path.join(HERE, 'model.sha256')).read().split()[0]
_m = json.load(open(MODEL)); _m.pop('notes', None); _m.pop('name', None)       # free text, not read by the checker
assert hashlib.sha256(json.dumps(_m, sort_keys=True, separators=(',', ':')).encode()).hexdigest() == frozen, \
    'reference model changed since it was frozen'
exp = {k: v for k, v in json.load(open(os.path.join(HERE, 'expected.json'))).items() if not k.startswith('_')}
ARGS = {'conforming': ('', ''), 'state-checked': ('', '--tamper-state'), 'csrf': ('CHECK_STATE=0', '--tamper-state'),
        'redirect-strict': ('REDIRECT_URI=http://attacker.localhost:6060/cb', ''), 'client-secret-post': ('CLIENT_AUTH=post', '')}
REPS = 5
report, lines = {}, ['# Frozen reference model applied to Dex (independent OpenID Provider)', '',
                     f'Model SHA-256 {frozen[:16]}..., unchanged. {REPS} runs per scenario.', '',
                     '| Scenario | Expected deviations | Reported deviations | Runs as expected | Identical in all runs |', '|---|---|---|---|---|']
for name, (rpenv, vopts) in ARGS.items():
    got_all = []
    for k in range(1, REPS + 1):
        run = f'{name}-{k}'
        with open(os.path.join(HERE, 'runs', run + '.txt'), 'w') as f:
            subprocess.run([os.path.join(HERE, 'run_scenario.sh'), run, rpenv, vopts], cwd=HERE, stdout=f, stderr=subprocess.STDOUT)
        out = os.path.join(HERE, 'runs', run, 'check.json')
        subprocess.run([JAVA, '-cp', os.path.join(TOOL, 'msc-logger-2.jar'), 'eu.fbk.msclogger.conformance.Checker', MODEL,
                        os.path.join(HERE, 'runs', run, 'events.jsonl'), '--json', out], capture_output=True)
        got = sorted({v['code'] for v in json.load(open(out))[0]['violations']})
        report[run] = got; got_all.append(got)
    ok = sum(g == sorted(exp[name]['expected']) for g in got_all)
    same = all(g == got_all[0] for g in got_all)
    lines.append(f"| {name} | {', '.join(exp[name]['expected']) or 'none'} | {', '.join(got_all[0]) or 'none (conforms)'} | {ok}/{REPS} | {'yes' if same else 'NO'} |")
json.dump(report, open(os.path.join(HERE, 'report.json'), 'w'), indent=1)
open(os.path.join(HERE, 'results.md'), 'w').write('\n'.join(lines) + '\n')
print('\n'.join(lines))
