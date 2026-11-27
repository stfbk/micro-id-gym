"""Pure-Python check of the mixed-effects logistic regression (no third-party packages).

Usage, from the replication-package folder:
    python3 analysis/glmm_check.py                 # answered questions, main model
    python3 analysis/glmm_check.py itt             # unanswered questions counted as wrong
    python3 analysis/glmm_check.py obs inter       # with the Tool x System interaction
Model: logit P(correct) = Tool + System + Lab + Question(factor) + participant random intercept,
fitted by maximum likelihood with 20-point Gauss-Hermite quadrature; Wald tests.
"""
import csv, math, sys, collections
MISSING_AS_WRONG = len(sys.argv) > 1 and sys.argv[1] == 'itt'
INTER = len(sys.argv) > 2 and sys.argv[2] == 'inter'
rows = []
for r in csv.DictReader(open('data/answers.csv')):
    if r['correct'] == 'NA':
        if not MISSING_AS_WRONG: continue
        y = 0
    else: y = int(r['correct'])
    zap = 1 if r['tool'] == 'ZAP' else 0
    st = 1 if r['system'] == 'S2' else 0
    lab2 = 1 if r['lab'] == '2' else 0
    qi = int(r['question']) - 1
    X = [1, zap, st, lab2] + ([zap*st] if INTER else []) + [1 if qi == k else 0 for k in range(1, 9)]
    rows.append((r['participant'], y, X))
names = ['(Intercept)', 'Tool=ZAP', 'System=S2(state)', 'Lab=2'] + (['ZAP x S2'] if INTER else []) + ['Q%d' % (k+1) for k in range(1, 9)]
P = len(names)
clusters = collections.OrderedDict()
for pid, y, X in rows: clusters.setdefault(pid, []).append((y, X))
# Gauss-Hermite nodes (physicists'), Numerical Recipes gauher
def gauher(n):
    EPS=1e-14; PIM4=0.7511255444649425
    x=[0.0]*n; w=[0.0]*n; m=(n+1)//2
    for i in range(m):
        if i==0: z=math.sqrt(2*n+1)-1.85575*(2*n+1)**(-0.16667)
        elif i==1: z-=1.14*n**0.426/z
        elif i==2: z=1.86*z-0.86*x[0]
        elif i==3: z=1.91*z-0.91*x[1]
        else: z=2.0*z-x[i-2]
        for _ in range(100):
            p1=PIM4; p2=0.0
            for j in range(1,n+1):
                p3=p2; p2=p1; p1=z*math.sqrt(2.0/j)*p2-math.sqrt((j-1)/j)*p3
            pp=math.sqrt(2*n)*p2; z1=z; z=z1-p1/pp
            if abs(z-z1)<=EPS: break
        x[i]=z; x[n-1-i]=-z; w[i]=2.0/(pp*pp); w[n-1-i]=w[i]
    return x,w
GX,GW=gauher(20)
NODES=[(math.sqrt(2)*xx, ww/math.sqrt(math.pi)) for xx,ww in zip(GX,GW)]
def log1pexp(t): return t+math.log1p(math.exp(-t)) if t>0 else math.log1p(math.exp(t))
def loglik(th, fixed_sigma=None):
    b=th[:P]; s=math.exp(th[P]) if fixed_sigma is None else fixed_sigma
    tot=0.0
    for pid,obs in clusters.items():
        etas=[(y,sum(bi*xi for bi,xi in zip(b,X))) for y,X in obs]
        terms=[]
        for z,w in NODES:
            l=0.0
            for y,e in etas:
                e2=e+s*z
                l+= y*e2-log1pexp(e2)
            terms.append(math.log(w)+l)
        mx=max(terms); tot+=mx+math.log(sum(math.exp(t-mx) for t in terms))
    return tot
def grad(f,th,h=1e-5):
    g=[]
    for i in range(len(th)):
        a=th[:];a[i]+=h;b=th[:];b[i]-=h;g.append((f(a)-f(b))/(2*h))
    return g
def bfgs(f,th,iters=300):
    n=len(th);H=[[1.0 if i==j else 0.0 for j in range(n)] for i in range(n)]
    fx=f(th);g=grad(f,th)
    for it in range(iters):
        d=[-sum(H[i][j]*g[j] for j in range(n)) for i in range(n)]
        # we minimize f
        t=1.0
        while True:
            nt=[a+t*b for a,b in zip(th,d)];fn=f(nt)
            if fn<=fx+1e-4*t*sum(a*b for a,b in zip(g,d)) or t<1e-10: break
            t*=0.5
        gn=grad(f,nt);sv=[a-b for a,b in zip(nt,th)];yv=[a-b for a,b in zip(gn,g)]
        sy=sum(a*b for a,b in zip(sv,yv))
        th,fx_old,fx,g=nt,fx,fn,gn
        if sy>1e-12:
            Hy=[sum(H[i][j]*yv[j] for j in range(n)) for i in range(n)]
            yHy=sum(a*b for a,b in zip(yv,Hy))
            for i in range(n):
                for j in range(n):
                    H[i][j]+=((sy+yHy)*sv[i]*sv[j])/(sy*sy)-(Hy[i]*sv[j]+sv[i]*Hy[j])/sy
        if max(abs(x) for x in g)<1e-5 or abs(fx_old-fx)<1e-10: break
    return th,fx,it
def hessian(f,th,h=1e-4):
    n=len(th);Hm=[[0.0]*n for _ in range(n)];f0=f(th)
    for i in range(n):
        for j in range(i,n):
            def sh(di,dj):
                a=th[:];a[i]+=di;a[j]+=dj;return f(a)
            if i==j: v=(sh(h,0)-2*f0+sh(-h,0))/(h*h)
            else: v=(sh(h,h)-sh(h,-h)-sh(-h,h)+sh(-h,-h))/(4*h*h)
            Hm[i][j]=Hm[j][i]=v
    return Hm
def inv(A):
    n=len(A);M=[row[:]+[1.0 if i==j else 0.0 for j in range(n)] for i,row in enumerate(A)]
    for c in range(n):
        p=max(range(c,n),key=lambda r:abs(M[r][c]));M[c],M[p]=M[p],M[c]
        pv=M[c][c];M[c]=[x/pv for x in M[c]]
        for r in range(n):
            if r!=c:
                fct=M[r][c];M[r]=[a-fct*b for a,b in zip(M[r],M[c])]
    return [row[n:] for row in M]
def ncdf(z): return 0.5*math.erfc(-z/math.sqrt(2))
mode='glmm'
if mode=='glm':
    f=lambda th: -loglik(th+[0.0],fixed_sigma=0.0)
    th,fx,it=bfgs(f,[0.0]*P); Hm=hessian(f,th); npar=P
else:
    f=lambda th: -loglik(th)
    th0=[0.0]*P+[math.log(0.5)]
    th,fx,it=bfgs(f,th0); Hm=hessian(f,th); npar=P+1
V=inv(Hm)
print('missing_as_wrong',MISSING_AS_WRONG,'interaction',INTER,'N obs',len(rows),'clusters',len(clusters),'iters',it,'logLik %.4f'%(-fx))
for i,nm in enumerate(names):
    se=math.sqrt(V[i][i]);z=th[i]/se;p=2*(1-ncdf(abs(z)))
    print('%-18s b=%8.4f se=%7.4f z=%6.2f p=%.4f OR=%6.3f [%6.3f, %6.3f]'%(nm,th[i],se,z,p,math.exp(th[i]),math.exp(th[i]-1.96*se),math.exp(th[i]+1.96*se)))
if mode!='glm':
    print('sigma_participant %.4f (log se %.4f)'%(math.exp(th[P]),math.sqrt(V[P][P])))

