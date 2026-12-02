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

rendered_previous = Path('build/reused-packaged-original')
rendered_reuse = root / 'reused-packaged-26d95ad1b013b'
if (rendered_previous / 'packaged').is_dir():
    shutil.copytree(rendered_previous / 'packaged', rendered_reuse, dirs_exist_ok=True)
if (rendered_previous / 'manifest.json').is_file():
    shutil.copy2(rendered_previous / 'manifest.json', rendered_reuse / 'original-collection-manifest.json')

def read_json(path):
    return json.loads(path.read_text()) if path.is_file() else {}

current_probe = read_json(current / 'packaged-manifest.json')
old_probe = read_json(rendered_reuse / 'packaged-manifest.json')
current_server = read_json(current / 'server-fixture.json')
old_server = read_json(rendered_reuse / 'server-fixture.json')
group_scope = os.environ.get('IIM_PACKAGED_GROUPS', 'all')
required_groups = ('storage-normal', 'storage-compact', 'native-fill', 'item-guide', 'vitamin')
coverage = []
for group in required_groups:
    reused = group_scope == 'guide-only' and group != 'item-guide'
    probe, server = (old_probe, old_server) if reused else (current_probe, current_server)
    rows = [r for r in probe.get('scenario_results', []) if r.get('group') == group]
    flag = {'storage-normal': 'storage', 'storage-compact': 'storage', 'native-fill': 'fill',
            'item-guide': 'sources', 'vitamin': 'brew'}[group]
    passed = bool(rows) and all(r.get('status') == 'passed' for r in rows)
    passed = passed and bool(server.get('status', {}).get(flag)) and not server.get('overall_failed', True)
    passed = passed and probe.get('candidate_sha256') == '7215c25a776d0dc8f24f1fe0576a2297b69350ac4fcc93466cb8c3cb4a5a919d'
    coverage.append({'group': group, 'passed': passed, 'reused': reused,
                     'actions_run': probe.get('actions_run', 'missing'),
                     'verification_commit': probe.get('harness_commit', 'missing'), 'scenario_count': len(rows)})

def runtime_hashes(probe):
    return {key: value.get('sha256') for key, value in probe.get('runtime', {}).get('verified_mod_files', {}).items()}

same_runtime = group_scope != 'guide-only' or (bool(runtime_hashes(current_probe)) and runtime_hashes(current_probe) == runtime_hashes(old_probe))
batch_passed = current_probe.get('status') == 'passed' and same_runtime and all(row['passed'] for row in coverage)

commit = os.environ['GITHUB_SHA']
run = f"{os.environ['GITHUB_SERVER_URL']}/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{os.environ['GITHUB_RUN_ID']}"
captures = [{'path': str(p.relative_to(root)), 'sha256': hashlib.sha256(p.read_bytes()).hexdigest(),
             'bytes': p.stat().st_size} for p in sorted(current.rglob('*.png'))]
reused_captures = [{'path': str(p.relative_to(root)), 'sha256': hashlib.sha256(p.read_bytes()).hexdigest(),
                    'bytes': p.stat().st_size, 'actions_run': old_probe.get('actions_run'),
                    'verification_commit': old_probe.get('harness_commit')}
                   for p in sorted(rendered_reuse.glob('*.png'))]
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
    'current_rendered_scope': group_scope,
    'reused_original_captures': reused_captures,
    'batch_status': 'passed' if batch_passed else 'incomplete_or_failed',
    'same_packaged_runtime_hashes_across_rendered_runs': same_runtime,
    'batch_coverage': coverage,
    'prior_run_capture_failure': 'Run 46809789741 completed Storage, fill and vitamin assertions; its Item Guide capture was rejected by an overly strict sampled-color heuristic. The original partial result is retained unchanged.',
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
        'batch_status': manifest['batch_status'],
        'batch_coverage': coverage,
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

This run's rendered scope is **{group_scope}**. Batch result: **{manifest['batch_status']}**.
`reused-packaged-26d95ad1b013b/` preserves the original ten captures and results from
run 46809789741. Its Storage normal/compact, native fill and real Protein brewing checks passed;
the old run remains labeled partial because an over-strict sampled-color heuristic rejected an
Item Guide capture. The focused continuation captures only the incomplete guide cases. Each
reused image retains its original run/commit/hash metadata. It is not a new capture from this run.
The batch coverage table in `manifest.json` requires successful independent groups, server
assertions and identical runtime JAR hashes before reporting combined completion.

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
if outcomes['visual'] == 'success' and not batch_passed:
    raise SystemExit('Rendered step returned success but combined evidence coverage or runtime identity is incomplete.')
