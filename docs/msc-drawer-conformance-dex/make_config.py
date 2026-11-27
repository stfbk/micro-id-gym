"""Writes dex-config.yaml from .env (test values only). Usage: python3 make_config.py"""
import os, subprocess
HERE = os.path.dirname(os.path.abspath(__file__))
ENV = dict(l.strip().split('=', 1) for l in open(os.path.join(HERE, '.env')) if '=' in l)
h = subprocess.run(['htpasswd', '-nbBC', '10', 'x', ENV['TEST_USER_PASSWORD']], capture_output=True, text=True).stdout.strip().split(':', 1)[1]
cfg = f"""issuer: http://localhost:5556/dex
storage:
  type: memory
web:
  http: 0.0.0.0:5556
oauth2:
  skipApprovalScreen: true
enablePasswordDB: true
staticPasswords:
  - email: "{ENV['TEST_USER']}"
    hash: "{h}"
    username: "tester"
    userID: "08a8684b-db88-4b73-90a9-3cd1661f5466"
staticClients:
  - id: msc-rp
    name: MSC study Client
    secret: "{ENV['RP_CLIENT_SECRET']}"
    redirectURIs:
      - http://localhost:5050/cb
"""
open(os.path.join(HERE, 'dex-config.yaml'), 'w').write(cfg)
os.chmod(os.path.join(HERE, 'dex-config.yaml'), 0o600)
