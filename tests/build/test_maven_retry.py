"""Exercise the real build wrapper with deterministic Maven/network failures."""
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

SCRIPT = Path(__file__).resolve().parents[2] / 'backend/.mvn/package-with-retry.sh'


class MavenRetryTest(unittest.TestCase):
    def run_build(self, scenario):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / 'mvn').write_text('''#!/bin/sh
n=0
[ ! -f "$TEST_STATE" ] || n=$(cat "$TEST_STATE")
n=$((n + 1))
printf '%s' "$n" > "$TEST_STATE"
printf '%s\\n' "$@" > "$TEST_ARGS"
case "$TEST_SCENARIO" in
  recover) [ "$n" -gt 2 ] && exit 0 ;;
  compile) echo '[ERROR] COMPILATION ERROR'; exit 2 ;;
  missing) echo '[ERROR] status code: 404 Not Found'; exit 3 ;;
esac
echo '[ERROR] Could not transfer parent POM: status code: 429 Too Many Requests'
exit 7
''')
            (root / 'sleep').write_text('#!/bin/sh\nprintf "%s\\n" "$1" >> "$TEST_SLEEPS"\n')
            for name in ('mvn', 'sleep'):
                (root / name).chmod(0o755)
            env = dict(os.environ, PATH=str(root) + os.pathsep + os.environ['PATH'],
                       TEST_STATE=str(root / 'state'), TEST_ARGS=str(root / 'args'),
                       TEST_SLEEPS=str(root / 'sleeps'), TEST_SCENARIO=scenario)
            result = subprocess.run(['sh', str(SCRIPT)], cwd=SCRIPT.parents[1], env=env,
                                    text=True, capture_output=True, timeout=10)
            sleeps = (root / 'sleeps').read_text().splitlines() if (root / 'sleeps').exists() else []
            return result, int((root / 'state').read_text()), sleeps, (root / 'args').read_text()

    def test_429_recovers_and_reuses_forced_update_and_settings(self):
        result, attempts, sleeps, args = self.run_build('recover')
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertEqual(attempts, 3)
        self.assertEqual(sleeps, ['10', '20'])
        for flag in ['--update-snapshots', '--settings', '.mvn/settings.xml', '-DskipTests', 'package']:
            self.assertIn(flag, args.splitlines())

    def test_persistent_429_stops_and_preserves_failure(self):
        result, attempts, sleeps, _ = self.run_build('exhausted')
        self.assertEqual(result.returncode, 7)
        self.assertEqual(attempts, 4)
        self.assertEqual(sleeps, ['10', '20', '40'])

    def test_compilation_error_is_not_retried(self):
        result, attempts, sleeps, _ = self.run_build('compile')
        self.assertEqual((result.returncode, attempts, sleeps), (2, 1, []))

    def test_missing_version_is_not_retried(self):
        result, attempts, sleeps, _ = self.run_build('missing')
        self.assertEqual((result.returncode, attempts, sleeps), (3, 1, []))


if __name__ == '__main__':
    unittest.main()
