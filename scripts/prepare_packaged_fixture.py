"""Fetch only pinned public dependencies for the authorized disposable hosted run."""
from pathlib import Path
import hashlib
import json
import os
import shutil
from urllib.request import Request, urlopen

if os.environ.get('GITHUB_ACTIONS') != 'true':
    raise SystemExit('Packaged verification is authorized only on GitHub Actions.')

root = Path('packaged-verification')
pins = json.loads((root / 'dependencies.json').read_text())
identity = json.loads((root / 'candidate.json').read_text())
candidate_name = identity['filename']
expected = identity['sha256']
candidate = root / 'inputs/candidate' / candidate_name
if (candidate.parent / 'COMMIT.txt').read_text().strip() != identity['production_commit']:
    raise SystemExit('The candidate artifact was built from a different production commit.')
if (candidate.parent / 'ACTIONS_RUN.txt').read_text().strip() != identity['build_run_url']:
    raise SystemExit('The candidate artifact came from a different build run.')
if not candidate.is_file() or hashlib.sha256(candidate.read_bytes()).hexdigest() != expected:
    raise SystemExit('The original packaged IIM artifact is missing or its SHA-256 changed.')
if candidate.stat().st_size != identity['bytes']:
    raise SystemExit('The original packaged IIM byte size changed.')

evidence = Path('build/evidence/packaged')
evidence.mkdir(parents=True, exist_ok=True)
verified = []
downloads = root / 'inputs/dependencies'
downloads.mkdir(parents=True, exist_ok=True)
for pin in pins['dependencies']:
    target = downloads / pin['filename']
    request = Request(pin['url'], headers={'User-Agent': 'IIM-hosted-verification/1.0'})
    with urlopen(request, timeout=120) as response, target.open('wb') as out:
        shutil.copyfileobj(response, out)
    digest = hashlib.sha256(target.read_bytes()).hexdigest()
    size = target.stat().st_size
    if digest != pin['sha256'] or size != pin['bytes']:
        raise SystemExit(f"Dependency identity mismatch: {pin['filename']} ({size}, {digest})")
    verified.append({**pin, 'verified_sha256': digest, 'verified_bytes': size})
    print(f"IIM_DEPENDENCY_VERIFIED: {pin['filename']} bytes={size} sha256={digest}")

for side in ('server', 'client'):
    mods = root / f'run-{side}' / 'mods'
    mods.mkdir(parents=True, exist_ok=True)
    if list(mods.iterdir()):
        raise SystemExit(f'Refusing to reuse a populated mods directory: {mods}')
    shutil.copy2(candidate, mods / candidate.name)
    for pin in verified:
        if pin['side'] in ('both', side):
            shutil.copy2(downloads / pin['filename'], mods / pin['filename'])

(evidence / 'dependency-manifest.json').write_text(json.dumps({
    'scope': 'Exact packaged IIM with pinned public Storage, EMI/JEI and Cobblemon fixture; not a complete Unyielding pack',
    'production_commit': identity['production_commit'],
    'candidate': identity,
    'dependencies': verified,
}, indent=2) + '\n')
