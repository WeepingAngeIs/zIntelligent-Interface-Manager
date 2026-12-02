"""Consolidate existing evidence only. Never launch or repeat a test."""
from pathlib import Path
import hashlib
import json
import os
import shutil

if os.environ.get('GITHUB_ACTIONS') != 'true':
    raise SystemExit('Evidence collection belongs to the authorized hosted workflow.')

root = Path('build/evidence')
current = root / 'packaged'
current.mkdir(parents=True, exist_ok=True)
for side in ('client', 'server'):
    log = Path(f'packaged-verification/run-{side}/logs/latest.log')
    if log.is_file():
        shutil.copy2(log, current / f'{side}-latest.log')

previous = Path('build/reused-original')
if (previous / 'headless').is_dir():
    shutil.copytree(previous / 'headless', root / 'reused-235d24915758/headless', dirs_exist_ok=True)
if (previous / 'manifest.json').is_file():
    (root / 'reused-235d24915758').mkdir(parents=True, exist_ok=True)
    shutil.copy2(previous / 'manifest.json', root / 'reused-235d24915758/original-manifest.json')

commit = os.environ['GITHUB_SHA']
run = f"{os.environ['GITHUB_SERVER_URL']}/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{os.environ['GITHUB_RUN_ID']}"
captures = [{'path': str(p.relative_to(root)), 'sha256': hashlib.sha256(p.read_bytes()).hexdigest(),
             'bytes': p.stat().st_size} for p in sorted(current.rglob('*.png'))]
outcomes = {key: os.environ.get(f'IIM_{key.upper()}_OUTCOME', 'unknown')
            for key in ('inputs', 'compile', 'visual')}
manifest = {
    'verification_commit': commit, 'actions_run': run,
    'artifact_name': f'IIM-packaged-evidence-{commit}',
    'production_commit': '235d24915758adada01078f52fe79302629463ba',
    'production_jar': 'intelligent-interface-manager-1.21.1-0.1.0-test.235d24915758.jar',
    'production_jar_sha256': '7215c25a776d0dc8f24f1fe0576a2297b69350ac4fcc93466cb8c3cb4a5a919d',
    'production_jar_bytes': 165442,
    'scope': 'Exact packaged IIM in a real rendered client with the pinned public integration fixture',
    'full_unyielding_pack': False,
    'step_outcomes': outcomes, 'original_captures': captures,
    'reused_headless': {
        'run': 'https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/46523570591',
        'commit': '235d24915758adada01078f52fe79302629463ba',
        'junit_tests': 10, 'minecraft_gametests': 14,
        'rerun': False, 'screenshots': [],
        'included': (root / 'reused-235d24915758/headless').is_dir(),
    },
    'private_inputs_or_existing_player_data_used': False,
    'third_party_dependency_jars_in_artifact': False,
}
(root / 'manifest.json').write_text(json.dumps(manifest, indent=2) + '\n')
candidate_dir = Path('packaged-verification/inputs/candidate')
if candidate_dir.is_dir():
    (candidate_dir / 'PACKAGED_VERIFICATION.json').write_text(json.dumps({
        'production_commit': manifest['production_commit'],
        'production_jar': manifest['production_jar'],
        'production_jar_sha256': manifest['production_jar_sha256'],
        'production_jar_bytes': manifest['production_jar_bytes'],
        'original_build_run': manifest['reused_headless']['run'],
        'verification_commit': commit,
        'verification_run': run,
        'step_outcomes': outcomes,
        'evidence_artifact': manifest['artifact_name'],
        'note': 'Original COMMIT.txt/ACTIONS_RUN.txt identify the JAR build; this file identifies its separate packaged verification.',
    }, indent=2) + '\n')
(root / 'README.md').write_text(f'''# IIM exact packaged-JAR verification

Verification commit: `{commit}`

Actions run: {run}

Production JAR: `{manifest['production_jar']}`

Production SHA-256: `{manifest['production_jar_sha256']}`

## New rendered evidence

`packaged/` contains original framebuffer captures and client/server results from this run.
The test-only probe must verify IIM's owning file in the runtime mods directory against the
original packaged JAR hash. Its own compiled classes are separate from the IIM implementation.
Native OS input exercises Minecraft and the installed overlay handlers. A failed or incomplete
scenario is not a pass; consult the probe report and step outcomes: {json.dumps(outcomes)}.

The dependency manifest identifies exactly which public Storage/EMI/JEI/Cobblemon fixture was
assembled. This is not a complete Unyielding pack or a test on live/Windows TEST. No private
input, player data, existing world, soundtrack or recording is used. Third-party dependency
JARs are not distributed in this evidence artifact. Original captures are not cropped or edited.

## Reused headless evidence

`reused-235d24915758/` retains the already passing 10 unit tests and 14 Minecraft GameTests
from run 46523570591. They were not rerun for this task and have no screenshots. The original
manifest also names that old run's separate baseline demo; its images are not presented here
as new integration proof. New screenshots are only the files enumerated in this run's manifest.
''')
print(f'IIM_PACKAGED_EVIDENCE_COLLECTED: {len(captures)} original captures; {run}')
