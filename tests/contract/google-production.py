#!/usr/bin/env python3
"""Production OAuth transport/readiness probes. Does NOT certify a real Google account login."""
import json
import os
import secrets
import urllib.error
import urllib.parse
import urllib.request

front = os.getenv('FRONTEND_BASE_URL', 'https://krikbuzz-flax-two.vercel.app').rstrip('/')
back = os.getenv('BACKEND_BASE_URL', 'https://krikbuzz-g6gx.onrender.com').rstrip('/')
class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None
opener = urllib.request.build_opener(NoRedirect)
failures = []
def request(url, body=None):
    headers = {'Origin': front}
    if body is not None:
        headers['Content-Type'] = 'application/json'
    req = urllib.request.Request(url, data=json.dumps(body).encode() if body is not None else None, headers=headers)
    try:
        response = opener.open(req, timeout=45)
    except urllib.error.HTTPError as error:
        response = error
    return response.code, response.headers, response.read()
def check(label, ok):
    print(('PASS ' if ok else 'FAIL ') + label)
    if not ok:
        failures.append(label)
for path in ['/', '/login', '/auth/google/callback']:
    status, headers, _ = request(front + path)
    check('frontend route ' + path, status == 200)
    check('COOP ' + path, headers.get('Cross-Origin-Opener-Policy') == 'same-origin-allow-popups')
status, headers, body = request(back + '/api/auth/google/config')
config = json.loads(body) if status == 200 else {}
check('backend public client configured', status == 200 and bool(config.get('clientId')))
check('secure redirect configured', config.get('redirectEnabled') is True)
check('production CORS origin', headers.get('Access-Control-Allow-Origin') == front)
check('client secret not exposed', 'clientSecret' not in config and 'client_secret' not in config)
status, _, error_body = request(back + '/api/auth/google', {'credential': 'invalid-token'})
if status != 401:
    try:
        print('Authentication dependency response:', status, json.loads(error_body).get('message', ''))
    except (ValueError, AttributeError):
        print('Authentication dependency HTTP:', status)
check('invalid ID token rejected', status == 401)
query = urllib.parse.urlencode({'challenge': secrets.token_urlsafe(32), 'flow': secrets.token_urlsafe(32), 'mode': 'redirect'})
status, headers, _ = request(back + '/api/auth/google/start?' + query)
location = urllib.parse.urlparse(headers.get('Location', ''))
check('authorization starts at Google', status == 302 and location.hostname == 'accounts.google.com')
check('browser cookie protected', all(value in headers.get('Set-Cookie', '') for value in ['HttpOnly', 'Secure', 'SameSite=Lax']))
if location.hostname == 'accounts.google.com':
    params = urllib.parse.parse_qs(location.query)
    check('exact Google callback', params.get('redirect_uri') == [back + '/api/auth/google/callback'])
    check('PKCE and nonce', params.get('code_challenge_method') == ['S256'] and bool(params.get('nonce')))
status, headers, _ = request(back + '/api/auth/google/callback')
check('missing state rejected safely', status == 302 and headers.get('Location', '') == front + '/auth/google/callback#error=invalid_state')
print('Real Google consent/account login still requires an interactive user; these probes do not claim it passed.')
raise SystemExit(1 if failures else 0)
