"""Smoke-test the packaged backend with Render's PORT and isolated local storage."""
import json
import os
from pathlib import Path
import secrets
import socket
import subprocess
import tempfile
import time
import urllib.error
import urllib.request

jar = Path(__file__).resolve().parents[2] / 'backend/target/local/krikbuzz-1.0.0.jar'
if not jar.is_file():
    raise SystemExit('Package the backend with Maven -Plocal before running this check.')
with socket.socket() as sock:
    sock.bind(('127.0.0.1', 0))
    port = sock.getsockname()[1]
with tempfile.TemporaryDirectory(prefix='krikbuzz-port-') as directory:
    root = Path(directory)
    env = dict(os.environ, PORT=str(port), SPRING_PROFILES_ACTIVE='local',
               JWT_SECRET=secrets.token_urlsafe(48), REDIS_ENABLED='false',
               ADMIN_EMAIL='', ADMIN_PASSWORD='', GOOGLE_CLIENT_ID='',
               GEMINI_API_KEY='', GEMINI_MODEL='', VAPID_PUBLIC_KEY='',
               VAPID_PRIVATE_KEY='', VAPID_SUBJECT='', SIMULATOR_ENABLED='true',
               SIMULATOR_INTERVAL_MS='3000')
    env.pop('SERVER_PORT', None)
    def get(path):
        with urllib.request.urlopen(f'http://127.0.0.1:{port}' + path, timeout=2) as response:
            return json.load(response)
    with (root / 'startup.log').open('w') as log:
        process = subprocess.Popen([
            'java', '-jar', str(jar),
            '--spring.datasource.url=jdbc:h2:file:' + str(root / 'match')
            + ';MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH',
        ], env=env, cwd=root, stdout=log, stderr=subprocess.STDOUT)
        try:
            deadline = time.monotonic() + 60
            while True:
                if process.poll() is not None:
                    raise AssertionError('Backend exited before becoming healthy.')
                try:
                    if get('/api/health') == {'status': 'ok'}:
                        # The HTTP listener can start before the startup runner
                        # finishes creating the demo match. Wait for both.
                        first = get('/api/matches/demo')['seq']
                        break
                except (urllib.error.URLError, TimeoutError):
                    pass
                if time.monotonic() >= deadline:
                    raise AssertionError('Backend did not become healthy within 60 seconds.')
                time.sleep(0.25)
            time.sleep(7)  # Includes simulator startup delay and at least one scheduled delivery.
            second = get('/api/matches/demo')['seq']
            assert second > first, 'Simulator did not advance.'
            print(f'Render PORT binding and health passed; demo sequence advanced {first} -> {second}.')
        finally:
            process.terminate()
            try:
                process.wait(timeout=15)
            except subprocess.TimeoutExpired:
                process.kill()
                process.wait(timeout=5)
