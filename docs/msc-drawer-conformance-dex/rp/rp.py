"""Minimal OIDC Relying Party (Client) for the MSC Drawer study, standard library only.

Implements the Authorization Code Flow against the local OpenID Provider (here Dex):
  GET /login  -> 302 to the authorization endpoint (response_type=code, client_id, redirect_uri, scope, state, nonce)
  GET /cb     -> checks state, then POSTs the code to the token endpoint (back-channel, HTTP Basic client auth)
  GET /       -> status page

Environment variables:
  CLIENT_ID        msc-rp (default) or msc-rp-lax
  CHECK_STATE      1 (default) verifies state; 0 skips the check (deliberately vulnerable, CSRF scenario)
  REDIRECT_URI     redirect_uri sent in the authorization request (default http://localhost:5050/cb)
  HTTP_PROXY       if set (e.g. http://127.0.0.1:8081), back-channel requests go through this proxy,
                   so that an interception proxy can capture the token request
"""
import base64, http.cookies, http.server, json, os, secrets, sys, urllib.parse, urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
ENV = dict(l.strip().split('=', 1) for l in open(os.path.join(HERE, '..', '.env')) if '=' in l and not l.startswith('#'))
ISSUER = os.environ.get('ISSUER', 'http://localhost:5556/dex')
AUTH = os.environ.get('AUTH_URL', ISSUER + '/auth')
TOKEN = os.environ.get('TOKEN_URL', ISSUER + '/token')
CLIENT_ID = os.environ.get('CLIENT_ID', 'msc-rp')
SECRET = ENV['RP_LAX_CLIENT_SECRET'] if CLIENT_ID == 'msc-rp-lax' else ENV['RP_CLIENT_SECRET']
REDIRECT_URI = os.environ.get('REDIRECT_URI', 'http://localhost:5050/cb')
CHECK_STATE = os.environ.get('CHECK_STATE', '1') == '1'
CLIENT_AUTH = os.environ.get('CLIENT_AUTH', 'basic')   # basic (client_secret_basic) or post (client_secret_post)
PROXY = os.environ.get('HTTP_PROXY') or os.environ.get('http_proxy')
SESSIONS = {}
opener = urllib.request.build_opener(urllib.request.ProxyHandler({'http': PROXY} if PROXY else {}))


class Handler(http.server.BaseHTTPRequestHandler):
    def _session(self):
        c = http.cookies.SimpleCookie(self.headers.get('Cookie', ''))
        sid = c['sid'].value if 'sid' in c and c['sid'].value in SESSIONS else None
        return sid

    def _send(self, code, body, headers=()):
        self.send_response(code)
        for k, v in headers:
            self.send_header(k, v)
        self.send_header('Content-Type', 'text/html; charset=utf-8')
        self.end_headers()
        self.wfile.write(body.encode())

    def do_GET(self):
        u = urllib.parse.urlparse(self.path)
        q = dict(urllib.parse.parse_qsl(u.query))
        if u.path == '/login':
            sid = secrets.token_urlsafe(16)
            state, nonce = secrets.token_urlsafe(16), secrets.token_urlsafe(16)
            SESSIONS[sid] = {'state': state, 'nonce': nonce}
            params = {'response_type': 'code', 'client_id': CLIENT_ID, 'redirect_uri': REDIRECT_URI,
                      'scope': 'openid profile', 'state': state, 'nonce': nonce}
            self._send(302, '', [('Location', AUTH + '?' + urllib.parse.urlencode(params)),
                                 ('Set-Cookie', f'sid={sid}; Path=/; HttpOnly')])
        elif u.path == '/cb':
            sid = self._session()
            if 'error' in q:
                return self._send(400, f"<p>Authorization error: {q['error']}</p>")
            if CHECK_STATE and (not sid or q.get('state') != SESSIONS[sid]['state']):
                return self._send(400, '<p>Invalid state: request rejected.</p>')
            form = {'grant_type': 'authorization_code', 'code': q.get('code', ''), 'redirect_uri': REDIRECT_URI}
            headers = {'Content-Type': 'application/x-www-form-urlencoded'}
            if CLIENT_AUTH == 'post':      # client_secret_post: credentials in the body, no Authorization header
                form.update({'client_id': CLIENT_ID, 'client_secret': SECRET})
            else:                          # client_secret_basic (default)
                headers['Authorization'] = 'Basic ' + base64.b64encode(f'{CLIENT_ID}:{SECRET}'.encode()).decode()
            req = urllib.request.Request(TOKEN, data=urllib.parse.urlencode(form).encode(), headers=headers)
            try:
                with opener.open(req, timeout=15) as r:
                    tok = json.load(r)
                ok = 'access_token' in tok
                self._send(200 if ok else 502, f"<p>Login {'completed' if ok else 'failed'} "
                           f"(token_type={tok.get('token_type')}, id_token={'yes' if 'id_token' in tok else 'no'}).</p>")
            except urllib.error.HTTPError as e:
                self._send(502, f'<p>Token request failed: HTTP {e.code}</p>')
        else:
            self._send(200, f'<p>MSC study RP ({CLIENT_ID}, CHECK_STATE={int(CHECK_STATE)}). '
                            f'<a href="/login">Log in</a></p>')

    def log_message(self, fmt, *args):
        sys.stderr.write('RP %s\n' % (fmt % args))


if __name__ == '__main__':
    port = int(os.environ.get('PORT', '5050'))
    http.server.ThreadingHTTPServer(('127.0.0.1', port), Handler).serve_forever()
