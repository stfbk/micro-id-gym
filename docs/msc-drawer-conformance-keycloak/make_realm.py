"""Generate realm/msc-study-realm.json from the test credentials in .env.

Two clients are defined, both using the OIDC Authorization Code Flow:
  msc-rp      confidential client, exact redirect URI (conforming configuration)
  msc-rp-lax  confidential client, wildcard redirect URI (deliberately vulnerable:
              the AS accepts any redirect_uri, enabling the open-redirect scenario)
"""
import json, os

env = dict(l.strip().split('=', 1) for l in open(os.path.join(os.path.dirname(__file__), '.env'))
           if '=' in l and not l.startswith('#'))
RP = 'http://localhost:5050'

def client(cid, secret, redirects):
    return {
        'clientId': cid, 'name': cid, 'enabled': True, 'protocol': 'openid-connect',
        'publicClient': False, 'clientAuthenticatorType': 'client-secret', 'secret': secret,
        'standardFlowEnabled': True, 'implicitFlowEnabled': False,
        'directAccessGrantsEnabled': False, 'serviceAccountsEnabled': False,
        'redirectUris': redirects, 'webOrigins': [RP], 'rootUrl': RP,
        'attributes': {'pkce.code.challenge.method': ''},
    }

realm = {
    'realm': 'msc-study', 'enabled': True, 'sslRequired': 'none',
    'clients': [
        client('msc-rp', env['RP_CLIENT_SECRET'], [RP + '/cb']),
        client('msc-rp-lax', env['RP_LAX_CLIENT_SECRET'], ['*']),
    ],
    'users': [{
        'username': env['TEST_USER'], 'enabled': True, 'emailVerified': True,
        'email': env['TEST_USER'] + '@example.org', 'firstName': 'Alice', 'lastName': 'Tester',
        'credentials': [{'type': 'password', 'value': env['TEST_USER_PASSWORD'], 'temporary': False}],
    }],
}
os.makedirs(os.path.join(os.path.dirname(__file__), 'realm'), exist_ok=True)
with open(os.path.join(os.path.dirname(__file__), 'realm', 'msc-study-realm.json'), 'w') as f:
    json.dump(realm, f, indent=2)
print('realm written')
