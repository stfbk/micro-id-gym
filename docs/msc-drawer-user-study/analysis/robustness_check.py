"""Robustness analyses for the mixed-effects logistic regression (plain Python 3, no third-party packages).

Run from the replication-package folder:
    python3 analysis/robustness_check.py <variant>

Variants (all fitted by maximum likelihood with Gauss-Hermite quadrature, Wald tests):
    main       Tool + System + Lab + Question(9) + (1|participant)
    date       main + Date (27 Nov vs 17 Dec 2019)
    items      Tool + Lab + Item(18 = Question x System) + (1|participant)
    session    main + random intercept per session (participant x tool), nested in participant
    nointernet main, excluding the 6 sessions in which the participant consulted the Internet
"""
import csv, math, sys, collections

variant = sys.argv[1] if len(sys.argv) > 1 else 'main'
rows = []
for r in csv.DictReader(open('data/answers.csv')):
    if r['correct'] == 'NA':
        continue
    if variant == 'nointernet' and r['consulted_internet'] == '1':
        continue
    y = int(r['correct'])
    zap = 1 if r['tool'] == 'ZAP' else 0
    st = 1 if r['system'] == 'S2' else 0
    lab2 = 1 if r['lab'] == '2' else 0
    q = int(r['question'])
    if variant == 'items':
        item = (q - 1) + 9 * st          # 0..17, reference = Q1 on S1
        X = [1, zap, lab2] + [1 if item == k else 0 for k in range(1, 18)]
    else:
        X = [1, zap, st, lab2] + [1 if q - 1 == k else 0 for k in range(1, 9)]
        if variant == 'date':
            X.append(1 if r['date'] == '2019-12-17' else 0)
    rows.append((r['participant'], r['tool'], y, X))

if variant == 'items':
    names = ['(Intercept)', 'Tool=ZAP', 'Lab=2'] + ['Item Q%d-%s' % (k % 9 + 1, 'S1' if k < 9 else 'S2') for k in range(1, 18)]
else:
    names = ['(Intercept)', 'Tool=ZAP', 'System=S2', 'Lab=2'] + ['Q%d' % (k + 1) for k in range(1, 9)] + (['Date=17Dec'] if variant == 'date' else [])
P = len(names)

clusters = collections.OrderedDict()
for pid, tool, y, X in rows:
    clusters.setdefault(pid, collections.OrderedDict()).setdefault(tool, []).append((y, X))


def gauher(n):
    EPS = 1e-14; PIM4 = 0.7511255444649425
    x = [0.0] * n; w = [0.0] * n; m = (n + 1) // 2
    for i in range(m):
        if i == 0: z = math.sqrt(2 * n + 1) - 1.85575 * (2 * n + 1) ** (-0.16667)
        elif i == 1: z -= 1.14 * n ** 0.426 / z
        elif i == 2: z = 1.86 * z - 0.86 * x[0]
        elif i == 3: z = 1.91 * z - 0.91 * x[1]
        else: z = 2.0 * z - x[i - 2]
        for _ in range(100):
            p1 = PIM4; p2 = 0.0
            for j in range(1, n + 1):
                p3 = p2; p2 = p1; p1 = z * math.sqrt(2.0 / j) * p2 - math.sqrt((j - 1) / j) * p3
            pp = math.sqrt(2 * n) * p2; z1 = z; z = z1 - p1 / pp
            if abs(z - z1) <= EPS: break
        x[i] = z; x[n - 1 - i] = -z; w[i] = 2.0 / (pp * pp); w[n - 1 - i] = w[i]
    return [(math.sqrt(2) * a, b / math.sqrt(math.pi)) for a, b in zip(x, w)]


NODES = gauher(20)
INNER = gauher(12)


def log1pexp(t):
    return t + math.log1p(math.exp(-t)) if t > 0 else math.log1p(math.exp(t))


def lse(v):
    m = max(v); return m + math.log(sum(math.exp(t - m) for t in v))


def loglik(th):
    b = th[:P]; s = math.exp(th[P])
    s2 = math.exp(th[P + 1]) if variant == 'session' else 0.0
    tot = 0.0
    for pid, sessions in clusters.items():
        sess = [[(y, sum(bi * xi for bi, xi in zip(b, X))) for y, X in obs] for obs in sessions.values()]
        terms = []
        for z, w in NODES:
            l = 0.0
            for etas in sess:
                if variant == 'session':
                    inner = []
                    for u, v in INNER:
                        li = 0.0
                        for y, e in etas:
                            e2 = e + s * z + s2 * u
                            li += y * e2 - log1pexp(e2)
                        inner.append(math.log(v) + li)
                    l += lse(inner)
                else:
                    for y, e in etas:
                        e2 = e + s * z
                        l += y * e2 - log1pexp(e2)
            terms.append(math.log(w) + l)
        tot += lse(terms)
    return tot


def grad(f, th, h=1e-5):
    g = []
    for i in range(len(th)):
        a = th[:]; a[i] += h; c = th[:]; c[i] -= h; g.append((f(a) - f(c)) / (2 * h))
    return g


def bfgs(f, th, iters=300):
    n = len(th); H = [[1.0 if i == j else 0.0 for j in range(n)] for i in range(n)]
    fx = f(th); g = grad(f, th)
    for it in range(iters):
        d = [-sum(H[i][j] * g[j] for j in range(n)) for i in range(n)]
        t = 1.0
        while True:
            nt = [a + t * c for a, c in zip(th, d)]; fn = f(nt)
            if fn <= fx + 1e-4 * t * sum(a * c for a, c in zip(g, d)) or t < 1e-10: break
            t *= 0.5
        gn = grad(f, nt); sv = [a - c for a, c in zip(nt, th)]; yv = [a - c for a, c in zip(gn, g)]
        sy = sum(a * c for a, c in zip(sv, yv)); old = fx
        th, fx, g = nt, fn, gn
        if sy > 1e-12:
            Hy = [sum(H[i][j] * yv[j] for j in range(n)) for i in range(n)]
            yHy = sum(a * c for a, c in zip(yv, Hy))
            for i in range(n):
                for j in range(n):
                    H[i][j] += ((sy + yHy) * sv[i] * sv[j]) / (sy * sy) - (Hy[i] * sv[j] + sv[i] * Hy[j]) / sy
        if max(abs(x) for x in g) < 1e-5 or abs(old - fx) < 1e-10: break
    return th, fx


def hessian(f, th, h=1e-4):
    n = len(th); Hm = [[0.0] * n for _ in range(n)]; f0 = f(th)
    for i in range(n):
        for j in range(i, n):
            def sh(di, dj):
                a = th[:]; a[i] += di; a[j] += dj; return f(a)
            v = (sh(h, 0) - 2 * f0 + sh(-h, 0)) / (h * h) if i == j else (sh(h, h) - sh(h, -h) - sh(-h, h) + sh(-h, -h)) / (4 * h * h)
            Hm[i][j] = Hm[j][i] = v
    return Hm


def inv(A):
    n = len(A); M = [row[:] + [1.0 if i == j else 0.0 for j in range(n)] for i, row in enumerate(A)]
    for c in range(n):
        p = max(range(c, n), key=lambda r: abs(M[r][c])); M[c], M[p] = M[p], M[c]
        pv = M[c][c]; M[c] = [x / pv for x in M[c]]
        for r in range(n):
            if r != c:
                fct = M[r][c]; M[r] = [a - fct * b for a, b in zip(M[r], M[c])]
    return [row[n:] for row in M]


f = lambda th: -loglik(th)
th0 = [0.0] * P + [math.log(1.0)] + ([math.log(0.5)] if variant == 'session' else [])
th, fx = bfgs(f, th0)
V = inv(hessian(f, th))
ncdf = lambda z: 0.5 * math.erfc(-z / math.sqrt(2))
print('variant', variant, 'N obs', len(rows), 'participants', len(clusters), 'logLik %.4f' % -fx)
for i, nm in enumerate(names):
    se = math.sqrt(V[i][i]); z = th[i] / se; p = 2 * (1 - ncdf(abs(z)))
    print('%-16s b=%8.4f se=%7.4f p=%.4f OR=%6.3f [%6.3f, %6.3f]' % (nm, th[i], se, p, math.exp(th[i]), math.exp(th[i] - 1.96 * se), math.exp(th[i] + 1.96 * se)))
print('SD participant %.4f' % math.exp(th[P]))
if variant == 'session':
    print('SD session (participant x tool) %.4f' % math.exp(th[P + 1]))
