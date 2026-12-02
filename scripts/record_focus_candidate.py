"""Record a newly assembled UI candidate on the authorized hosted runner."""
from pathlib import Path
import hashlib
import json
import os
import shutil

if os.environ.get('GITHUB_ACTIONS') != 'true':
    raise SystemExit('Hosted Actions only.')
jars = list(Path('build/libs').glob('*.jar'))
if len(jars) != 1:
    raise SystemExit('Expected exactly one standalone production JAR.')
jar = jars[0]
commit = os.environ['GITHUB_SHA']
run_id = int(os.environ['GITHUB_RUN_ID'])
run = f"{os.environ['GITHUB_SERVER_URL']}/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{run_id}"
identity = {
    'production_commit': commit, 'filename': jar.name,
    'sha256': hashlib.sha256(jar.read_bytes()).hexdigest(), 'bytes': jar.stat().st_size,
    'build_run_id': run_id, 'build_run_url': run,
    'jar_artifact': f'IIM-focus-candidate-{commit}', 'evidence_artifact': f'IIM-focus-build-evidence-{commit}',
}
destination = Path('build/focus-delivery')
destination.mkdir(parents=True, exist_ok=True)
shutil.copy2(jar, destination / jar.name)
(destination / 'candidate.json').write_text(json.dumps(identity, indent=2) + '\n')
(destination / 'COMMIT.txt').write_text(commit + '\n')
(destination / 'ACTIONS_RUN.txt').write_text(run + '\n')
(destination / 'SHA256SUMS.txt').write_text(identity['sha256'] + '  ' + jar.name + '\n')
evidence = Path('build/focus-build-evidence')
evidence.mkdir(parents=True, exist_ok=True)
shutil.copy2('focus-build-console.log', evidence / 'compile.log')
(evidence / 'manifest.json').write_text(json.dumps({
    'candidate': identity, 'scope': 'Assembly and standalone packaging only; previous green Protein/fill tests were not rerun.',
    'headless_tests_executed': False, 'screenshots': [],
}, indent=2) + '\n')
print(json.dumps(identity))
