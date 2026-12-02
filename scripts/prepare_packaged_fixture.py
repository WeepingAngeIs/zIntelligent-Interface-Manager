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
candidate_name = 'intelligent-interface-manager-1.21.1-0.1.0-test.235d24915758.jar'
expected = '7215c25a776d0dc8f24f1fe0576a2297b69350ac4fcc93466cb8c3cb4a5a919d'
candidate = root / 'inputs/candidate' / candidate_name
if not candidate.is_file() or hashlib.sha256(candidate.read_bytes()).hexdigest() != expected:
    raise SystemExit('The original packaged IIM artifact is missing or its SHA-256 changed.')
if candidate.stat().st_size != 165442:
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
    'production_commit': '235d24915758adada01078f52fe79302629463ba',
    'candidate': {'filename': candidate_name, 'sha256': expected, 'bytes': 165442},
    'dependencies': verified,
}, indent=2) + '\n')
