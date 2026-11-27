"""Generates mutated traces from the conforming runs, each with the deviations expected for it.

Usage: python3 evaluation/mutate.py
Reads runs/base-*/events.jsonl; writes evaluation/traces/*.jsonl and evaluation/expected.json.

Each operator models one kind of deviation of an implementation (or of an attacker-influenced run) from the
OIDC Authorization Code Flow. The expected deviations are fixed here, from the specification of the operator,
before running the checker.
"""
import copy, glob, json, os

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
OUT = os.path.join(HERE, 'traces')
os.makedirs(OUT, exist_ok=True)

T = {'T1': 'AuthRequest', 'T2': 'AuthResponse', 'T3': 'Callback', 'T4': 'TokenRequest', 'T5': 'TokenResponse'}


def idx(run, t):
    return next(i for i, e in enumerate(run) if e['label'] == T[t])


def setf(run, t, field, value=None, location=None, remove=False):
    md = run[idx(run, t)]['metadata']
    if remove:
        md.pop(field, None)
    else:
        if value is not None:
            md[field]['value'] = value
        if location is not None:
            md[field]['location'] = location
    return run


def delete(t):
    def op(run):
        del run[idx(run, t)]
        return run
    return op


def swap(a, b):
    def op(run):
        i, j = idx(run, a), idx(run, b)
        run[i], run[j] = run[j], run[i]
        return run
    return op


def duplicate(t):
    def op(run):
        run.append(copy.deepcopy(run[idx(run, t)]))
        return run
    return op


def insert(event):
    def op(run):
        run.append(copy.deepcopy(event))
        return run
    return op


ERROR_EVENT = {'src': 'AS', 'dst': 'Client', 'genericLabel': 'Error', 'label': 'Error', 'http': '400',
               'status': 'received', 'metadata': {'error': {'value': 'invalid_grant', 'location': 'json body'}},
               'anomalous': False, 'anomalies': []}
ANOMALOUS_EVENT = {'src': 'Client', 'dst': 'AS', 'genericLabel': 'Request', 'label': 'Unclassified',
                   'http': 'GET /realms/msc-study/protocol/openid-connect/token', 'status': 'sent', 'metadata': {},
                   'anomalous': True, 'anomalies': ['unexpected method GET (expected [POST])']}

# operator name -> (category, function, expected deviation codes)
OPERATORS = {
    'delete-T1':            ('missing message', delete('T1'), ['missing:T1']),
    'delete-T2':            ('missing message', delete('T2'), ['missing:T2']),
    'delete-T3':            ('missing message', delete('T3'), ['missing:T3']),
    'delete-T4':            ('missing message', delete('T4'), ['missing:T4']),
    'delete-T5':            ('missing message', delete('T5'), ['missing:T5']),
    'swap-T1-T2':           ('wrong order', swap('T1', 'T2'), ['order:T1<T2']),
    'swap-T2-T3':           ('wrong order', swap('T2', 'T3'), ['order:T2<T3']),
    'swap-T3-T4':           ('wrong order', swap('T3', 'T4'), ['order:T3<T4']),
    'swap-T4-T5':           ('wrong order', swap('T4', 'T5'), ['order:T4<T5']),
    'replay-T3':            ('extra message', duplicate('T3'), ['unexpected:duplicate:Callback']),
    'replay-T4':            ('extra message', duplicate('T4'), ['unexpected:duplicate:TokenRequest']),
    'insert-error':         ('extra message', insert(ERROR_EVENT), ['unexpected:Error']),
    'insert-anomalous':     ('extra message', insert(ANOMALOUS_EVENT), ['unexpected:anomalous']),
    'tamper-T3-state':      ('wrong value', lambda r: setf(r, 'T3', 'state', 'attacker-state'), ['constraint:C3', 'constraint:C7']),
    'tamper-T2-state':      ('wrong value', lambda r: setf(r, 'T2', 'state', 'other-state'), ['constraint:C2']),
    'tamper-T1-redirect':   ('wrong value', lambda r: setf(r, 'T1', 'redirect_uri', 'http://attacker.localhost:6060/cb'), ['constraint:C1', 'constraint:C6']),
    'tamper-T4-redirect':   ('wrong value', lambda r: setf(r, 'T4', 'redirect_uri', 'http://localhost:5050/other'), ['constraint:C6']),
    'tamper-T3-code':       ('wrong value', lambda r: setf(r, 'T3', 'code', 'injected-code'), ['constraint:C4', 'constraint:C5']),
    'tamper-T4-code':       ('wrong value', lambda r: setf(r, 'T4', 'code', 'other-code'), ['constraint:C5']),
    'tamper-T1-response_type': ('wrong value', lambda r: setf(r, 'T1', 'response_type', 'token'), ['value:T1.response_type']),
    'tamper-T5-token_type': ('wrong value', lambda r: setf(r, 'T5', 'token_type', 'mac'), ['value:T5.token_type']),
    'tamper-T5-cache':      ('wrong value', lambda r: setf(r, 'T5', 'Cache-Control', 'no-cache'), ['value:T5.Cache-Control']),
    'drop-T5-pragma':       ('missing field', lambda r: setf(r, 'T5', 'Pragma', remove=True), ['field:T5.Pragma']),
    'drop-T1-state':        ('missing field', lambda r: setf(r, 'T1', 'state', remove=True), ['field:T1.state']),
    'drop-T4-authorization': ('missing field', lambda r: setf(r, 'T4', 'Authorization', remove=True), ['field:T4.Authorization']),
    'drop-T5-id_token':     ('missing field', lambda r: setf(r, 'T5', 'id_token', remove=True), ['field:T5.id_token']),
    'move-T4-code-query':   ('wrong location', lambda r: setf(r, 'T4', 'code', location='query'), ['location:T4.code']),
}

expected = {}
bases = sorted(glob.glob(os.path.join(ROOT, 'runs', 'base-*', 'events.jsonl')))
for b in bases:
    name = os.path.basename(os.path.dirname(b))
    run = [json.loads(l) for l in open(b) if l.strip()]
    out = os.path.join(OUT, f'{name}__none.jsonl')
    with open(out, 'w') as f:
        f.writelines(json.dumps(e) + '\n' for e in run)
    expected[os.path.relpath(out, ROOT)] = {'base': name, 'operator': 'none', 'category': 'conforming', 'expected': []}
    for op, (cat, fn, exp) in OPERATORS.items():
        mutated = fn(copy.deepcopy(run))
        out = os.path.join(OUT, f'{name}__{op}.jsonl')
        with open(out, 'w') as f:
            f.writelines(json.dumps(e) + '\n' for e in mutated)
        expected[os.path.relpath(out, ROOT)] = {'base': name, 'operator': op, 'category': cat, 'expected': sorted(exp)}

# Limits of the checker. For these traces the ground truth differs from what a linear, field-level checker can
# report: legitimate variants that are not deviations, and a deviation hidden inside an opaque token.
base_runs = [[json.loads(l) for l in open(b) if l.strip()] for b in bases]
LIMITS = {
    # a second, legitimate login in the same capture: no deviation, but linear matching sees duplicates
    'two-logins': ('legitimate variant', lambda i: base_runs[i] + base_runs[(i + 1) % len(base_runs)], []),
    # the user reloads the login page: the AuthRequest is sent twice, which the specification allows
    'reload-auth': ('legitimate variant', lambda i: (lambda r: r[:idx(r, 'T1') + 2] + copy.deepcopy(r[idx(r, 'T1'):idx(r, 'T1') + 2]) + r[idx(r, 'T1') + 2:])(copy.deepcopy(base_runs[i])), []),
    # the nonce inside the ID Token differs from the one sent: a real deviation, invisible without decoding the JWT
    'idtoken-nonce': ('deviation inside a token', lambda i: setf(copy.deepcopy(base_runs[i]), 'T5', 'id_token', 'eyJ...nonce-of-another-session...'), ['nonce-mismatch']),
}
for i, b in enumerate(bases):
    name = os.path.basename(os.path.dirname(b))
    for op, (cat, fn, exp) in LIMITS.items():
        out = os.path.join(OUT, f'{name}__limit-{op}.jsonl')
        with open(out, 'w') as f:
            f.writelines(json.dumps(e) + '\n' for e in fn(i))
        expected[os.path.relpath(out, ROOT)] = {'base': name, 'operator': 'limit-' + op, 'category': cat, 'expected': sorted(exp)}

# the six live scenarios, with the deviations expected from what each scenario does
LIVE = {
    'conforming':         ('conforming', []),
    'state-checked':      ('tampered state, Client rejects', ['constraint:C3', 'missing:T4', 'missing:T5', 'unexpected:Error']),
    'csrf':               ('tampered state, Client accepts', ['constraint:C3', 'constraint:C7']),
    'redirect-strict':    ('unregistered redirect_uri, strict AS', ['constraint:C1', 'missing:T2', 'missing:T3', 'missing:T4', 'missing:T5', 'unexpected:Error']),
    'redirect-lax':       ('unregistered redirect_uri, wildcard AS', ['constraint:C1', 'missing:T3', 'missing:T4', 'missing:T5']),
    # the AS accepts client_secret_post (HTTP 200), so T4 and T5 occur; T4 lacks the Authorization header required
    # by the model (client_secret_basic): the token request is malformed, not missing
    'client-secret-post': ('client credentials in the body', ['field:T4.Authorization', 'malformed:T4']),
}
for name, (desc, exp) in LIVE.items():
    p = os.path.join('runs', name, 'events.jsonl')
    expected[p] = {'base': name, 'operator': 'live', 'category': desc, 'expected': sorted(exp)}

json.dump(expected, open(os.path.join(HERE, 'expected.json'), 'w'), indent=1)
print(len(expected), 'traces:', len(bases), 'conforming bases x', len(OPERATORS), 'operators +', len(bases), 'unmodified +', len(LIVE), 'live')
