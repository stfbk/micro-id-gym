"""Drive one Authorization Code Flow end to end, like a browser, and report the outcome.

Usage: python3 verify_flow.py [--proxy URL] [--tamper-state]
  --proxy URL      send the browser (front-channel) traffic through this proxy, e.g. http://127.0.0.1:8081
  --tamper-state   replace the state in the authorization response before it reaches the Client
                   (simulates an attacker-controlled callback, as in a login CSRF attack)
Prints only status lines, never credentials or tokens.
"""
import argparse, html.parser, http.cookiejar, os, re, urllib.parse, urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
ENV = dict(l.strip().split('=', 1) for l in open(os.path.join(HERE, '.env')) if '=' in l and not l.startswith('#'))
ap = argparse.ArgumentParser()
ap.add_argument('--proxy')
ap.add_argument('--tamper-state', action='store_true')
args = ap.parse_args()


class FormParser(html.parser.HTMLParser):
    """Finds the login form: the first POST form with a password field, and the names of its fields."""
    action = None; user_field = None; pass_field = None; _in = False; _form_action = None
    def handle_starttag(self, tag, attrs):
        a = dict(attrs)
        if tag == 'form' and (a.get('method') or '').lower() == 'post' and self.action is None:
            self._in, self._form_action = True, a.get('action') or ''
        if tag == 'input' and self._in:
            t = (a.get('type') or 'text').lower()
            if t == 'password': self.pass_field = a.get('name')
            elif t in ('text', 'email') and not self.user_field: self.user_field = a.get('name')
    def handle_endtag(self, tag):
        if tag == 'form' and self._in:
            self._in = False
            if self.pass_field: self.action = self._form_action


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *a, **k):
        return None


jar = http.cookiejar.CookieJar()
opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(jar), NoRedirect(),
                                     urllib.request.ProxyHandler({'http': args.proxy} if args.proxy else {}))


def fetch(url, data=None):
    """One request without following redirects; returns (status, location, body)."""
    for c in jar:            # some providers mark cookies Secure; browsers send them to http://localhost, cookiejar does not
        c.secure = False
    try:
        r = opener.open(urllib.request.Request(url, data=data), timeout=20)
        return r.status, r.headers.get('Location'), r.read().decode(errors='replace')
    except urllib.error.HTTPError as e:
        return e.code, e.headers.get('Location'), e.read().decode(errors='replace')
    except (urllib.error.URLError, OSError, Exception) as e:   # e.g. redirected to a host nobody listens on
        return 0, None, f'connection failed ({type(e).__name__})'


def follow(url, data=None, max_hops=6):
    for _ in range(max_hops):
        status, loc, body = fetch(url, data)
        data = None
        path = urllib.parse.urlparse(url).path
        print(f'  {status} {path}' + (f' -> {urllib.parse.urlparse(loc).netloc}{urllib.parse.urlparse(loc).path}' if loc else ''))
        if not loc:
            return status, url, body
        if args.tamper_state and urllib.parse.urlparse(loc).path == '/cb' and 'state=' in loc:
            loc = re.sub(r'state=[^&]*', 'state=attacker-chosen-state', loc)
            print('  (state replaced in the callback)')
        url = urllib.parse.urljoin(url, loc)
    return status, url, body


print('start login')
status, url, page = follow('http://localhost:5050/login')
p = FormParser(); p.feed(page)
if p.action is not None:
    p.action = urllib.parse.urljoin(url, p.action) if p.action else url
if not p.action:
    print('outcome: no login form (', status, re.sub(r'<[^>]+>', ' ', page)[:160].strip(), ')')
    raise SystemExit(0)
data = urllib.parse.urlencode({p.user_field: ENV['TEST_USER'], p.pass_field: ENV['TEST_USER_PASSWORD']}).encode()
print('submit credentials')
status, url, body = follow(p.action.replace('&amp;', '&'), data)
print('outcome:', status, re.sub(r'<[^>]+>', ' ', body)[:160].strip())
