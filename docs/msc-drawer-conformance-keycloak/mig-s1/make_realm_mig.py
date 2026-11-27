"""Builds realm-demo.json for the MIG vulnerable Keycloak (7.0.0-SNAPSHOT) used in the 2019 user study.

Starts from the original realm export (backend/idp-repository/OAuth-OIDC/keycloak/keycloakDetails.json, unchanged)
and only adds what is needed to drive the flow with the study's test Client:
  - client "msc-rp": confidential, client_secret_basic, redirect URI http://localhost:5050/cb
  - user from .env, with a plain-text test password
The vulnerability itself is not touched: it is switched on by KEYCLOAKVULN=1, as in MIG.
"""
import json, os

HERE = os.path.dirname(os.path.abspath(__file__))
ENV = dict(l.strip().split('=', 1) for l in open(os.path.join(HERE, '..', '.env')) if '=' in l and not l.startswith('#'))
SRC = os.path.join(HERE, '..', '..', '..', 'backend', 'idp-repository', 'OAuth-OIDC', 'keycloak', 'keycloakDetails.json')

realms = json.load(open(SRC))
realm = realms[0]
realm['clients'].append({
    'clientId': 'msc-rp', 'enabled': True, 'protocol': 'openid-connect', 'publicClient': False,
    'clientAuthenticatorType': 'client-secret', 'secret': ENV['RP_CLIENT_SECRET'],
    'standardFlowEnabled': True, 'implicitFlowEnabled': False, 'directAccessGrantsEnabled': False,
    'redirectUris': ['http://localhost:5050/cb'], 'webOrigins': ['http://localhost:5050'],
})
realm.setdefault('users', []).append({
    'username': ENV['TEST_USER'], 'enabled': True, 'emailVerified': True, 'email': ENV['TEST_USER'] + '@example.org',
    'firstName': 'Alice', 'lastName': 'Tester',
    'credentials': [{'type': 'password', 'value': ENV['TEST_USER_PASSWORD'], 'temporary': False}],
})
json.dump(realms, open(os.path.join(HERE, 'realm-demo.json'), 'w'), indent=1)
print('realm-demo.json written:', [c['clientId'] for c in realm['clients'] if c['clientId'] in ('vanilla', 'msc-rp')])
