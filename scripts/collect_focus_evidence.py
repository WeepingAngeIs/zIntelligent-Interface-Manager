"""Collect the focused hosted run, retaining earlier evidence under its own identity."""
from pathlib import Path
import hashlib
import json
import os
import shutil
import subprocess
import zipfile

if os.environ.get('GITHUB_ACTIONS') != 'true':
    raise SystemExit('Hosted Actions only.')

root = Path('build/evidence')
current = root / 'packaged'
current.mkdir(parents=True, exist_ok=True)
commit = os.environ['GITHUB_SHA']
run = f"{os.environ['GITHUB_SERVER_URL']}/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{os.environ['GITHUB_RUN_ID']}"
checks = []
diagnostics = []


def read(path):
    try:
        return json.loads(path.read_text())
    except (OSError, ValueError) as error:
        diagnostics.append({'path': str(path), 'error': str(error)})
        return {}


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=2) + '\n')


def digest(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def check(name, passed, detail=''):
    checks.append({'check': name, 'passed': bool(passed), 'detail': detail})


def copy_reports(source, destination):
    # Only designated evidence directories, never worlds or dependency archives.
    suffixes = {'.json', '.png', '.log', '.txt', '.md', '.xml', '.html', '.css', '.js'}
    for path in source.rglob('*'):
        relative = path.relative_to(source)
        if (not path.is_file() or path.is_symlink() or path.suffix.lower() not in suffixes
                or any(p in {'world', 'worlds', 'mods', 'playerdata', 'region', 'entities', 'poi', 'binary'} for p in relative.parts)
                or not path.resolve().is_relative_to(source.resolve())):
            continue
        target = destination / relative
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(path, target)


focus = read(Path('packaged-verification/focus.json'))
scope = focus.get('groups', 'focus')
pin = read(Path('packaged-verification/candidate.json'))
write(current / 'candidate-pin.json', pin)
write(current / 'focus-scope.json', focus)
candidate_dir = Path('packaged-verification/inputs/candidate')
candidate = candidate_dir / pin.get('filename', 'missing.jar')
check('candidate_bytes', candidate.is_file() and digest(candidate) == pin.get('sha256')
      and candidate.stat().st_size == pin.get('bytes'))
for name, value in [('COMMIT.txt', pin.get('production_commit')), ('ACTIONS_RUN.txt', pin.get('build_run_url'))]:
    path = candidate_dir / name
    check('candidate_' + name, path.is_file() and path.read_text().strip() == value)
for side in ('client', 'server'):
    source = Path(f'packaged-verification/run-{side}/logs/latest.log')
    if source.is_file():
        shutil.copy2(source, current / f'{side}-latest.log')

copy_reports(Path('build/reused-current-assembly'), root / 'current-assembly')

green_input = Path('build/reused-green')
green = read(green_input / 'manifest.json')
green_dir = root / 'reused-green-ad52b5bf4571'
copy_reports(green_input, green_dir)
green_sha = '21228074c4511998335866b3f36d3d8cea62cefb01bc5b61a15081f7a4fd433f'
green_run = f"https://github.com/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{focus.get('green_run')}"
check('earlier_green_identity', green.get('batch_status') == 'passed' and green.get('actions_run') == green_run
      and green.get('production_jar_sha256') == green_sha)
green_jars = list(Path('build/reused-green-jar').glob('*.jar'))
check('earlier_green_jar', len(green_jars) == 1 and digest(green_jars[0]) == green_sha)
class_comparison = {'scope': 'All production IIM classes outside dev/anya/iim/client/',
                    'baseline_sha256': green_sha, 'baseline_run': green_run,
                    'candidate_sha256': pin.get('sha256'), 'unchanged': False}
if candidate.is_file() and len(green_jars) == 1:
    def backend_classes(path):
        with zipfile.ZipFile(path) as jar:
            return {name: hashlib.sha256(jar.read(name)).hexdigest() for name in jar.namelist()
                    if name.startswith('dev/anya/iim/') and not name.startswith('dev/anya/iim/client/') and name.endswith('.class')}
    previous, now = backend_classes(green_jars[0]), backend_classes(candidate)
    changed = sorted(name for name in previous.keys() | now.keys() if previous.get(name) != now.get(name))
    class_comparison.update(unchanged=bool(previous) and not changed, compared_classes=len(previous), changed_classes=changed)
check('unchanged_recipe_fill_brewing_server_code', class_comparison['unchanged'], class_comparison)
write(root / 'reused-logic-comparison.json', class_comparison)

if focus.get('focus_baseline_run'):
    baseline = Path('build/reused-focus-baseline')
    destination = root / ('focus-baseline-' + str(focus['focus_baseline_run']))
    copy_reports(baseline / 'packaged', destination / 'packaged')
    if (baseline / 'manifest.json').is_file():
        shutil.copy2(baseline / 'manifest.json', destination / 'original-manifest.json')

if focus.get('prior_build_run'):
    destination = root / ('assembly-check-failure-' + str(focus['prior_build_run']))
    copy_reports(Path('build/reused-focus-build-failure'), destination)
    write(destination / 'scope.json', {
        'actions_run': f"https://github.com/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{focus['prior_build_run']}",
        'scope': 'Java assembly passed; an outdated exact client-mixin packaging allow-list rejected the added keyboard hook. No rendered or headless tests ran.',
        'artifact': focus['prior_build_evidence_artifact'], 'screenshots': [],
    })

for partial in focus.get('partial_runs', []):
    source = Path('build/reused-focus-partial-' + str(partial['run']))
    destination = root / ('partial-focus-' + str(partial['run']))
    copy_reports(source / 'packaged', destination / 'packaged')
    if (source / 'manifest.json').is_file():
        shutil.copy2(source / 'manifest.json', destination / 'original-manifest.json')

focus_reuse = {}
if scope in {'text-only', 'search-input'}:
    prior = focus.get('reused_focus', {})
    source = Path('build/reused-focus-green')
    prior_manifest = read(source / 'manifest.json')
    prior_run = f"https://github.com/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{prior.get('run')}"
    check('reused_focus_identity', prior_manifest.get('batch_status') == 'passed'
          and prior_manifest.get('candidate', {}).get('sha256') == prior.get('sha256')
          and prior_manifest.get('actions_run') == prior_run)
    destination = root / 'reused-focus-a2621c48bafb'
    copy_reports(source / 'packaged', destination / 'packaged')
    if (source / 'manifest.json').is_file():
        shutil.copy2(source / 'manifest.json', destination / 'original-manifest.json')
    previous_jars = list(Path('build/reused-focus-green-jar').glob('*.jar'))
    valid_jar = len(previous_jars) == 1 and digest(previous_jars[0]) == prior.get('sha256')
    check('reused_focus_jar_identity', valid_jar)
    focus_reuse = {'actions_run': prior_run, 'candidate_sha256': prior.get('sha256'),
                  'scope': 'Earlier keyboard/focus/shortcut/fullscreen results retain their original JAR and run; consult current_scenario_selection for the new checks.',
                  'unchanged_outside_recipe_panel': False, 'directory': destination.name,
                  'visual_review_limit': 'The earlier compact End capture showed a transient loading notice; it is not proof that the complete original notice survived refresh.'}
    if valid_jar and candidate.is_file():
        def other_classes(path):
            with zipfile.ZipFile(path) as jar:
                return {name: hashlib.sha256(jar.read(name)).hexdigest() for name in jar.namelist()
                        if name.startswith('dev/anya/iim/') and name.endswith('.class')
                        and name != 'dev/anya/iim/client/RecipePanel.class'
                        and not name.startswith('dev/anya/iim/client/RecipePanel$')}
        previous, now = other_classes(previous_jars[0]), other_classes(candidate)
        changed = sorted(name for name in previous.keys() | now.keys() if previous.get(name) != now.get(name))
        focus_reuse.update(unchanged_outside_recipe_panel=bool(previous) and not changed,
                           compared_classes=len(previous), changed_classes=changed)
    check('unchanged_keyboard_and_other_classes', focus_reuse['unchanged_outside_recipe_panel'], focus_reuse)
    write(root / 'reused-focus-comparison.json', focus_reuse)

latest_reuse = {}
if scope == 'search-input':
    prior = focus.get('reused_latest', {})
    source = Path('build/reused-latest-passing')
    prior_manifest = read(source / 'manifest.json')
    prior_run = f"https://github.com/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{prior.get('run')}"
    check('latest_passing_candidate_preserved', prior_manifest.get('batch_status') == 'passed'
          and prior_manifest.get('candidate', {}).get('sha256') == prior.get('sha256') == pin.get('sha256')
          and prior.get('production_commit') == pin.get('production_commit')
          and prior_manifest.get('actions_run') == prior_run)
    destination = root / 'reused-text-10b12be90d0b'
    copy_reports(source / 'packaged', destination / 'packaged')
    if (source / 'manifest.json').is_file():
        shutil.copy2(source / 'manifest.json', destination / 'original-manifest.json')
    latest_reuse = {'actions_run': prior_run, 'candidate_sha256': prior.get('sha256'), 'same_exact_candidate': True,
                    'directory': destination.name, 'scope': 'Passing complete-notice refresh/resize evidence reused unchanged; no Details scenario repeated.'}

# Export only handler call names for input-order diagnostics. The temporary
# Minecraft class/decompilation is never copied into an artifact.
keyboard_class = Path('packaged-verification/run-client/.mixin.out/class/net/minecraft/client/KeyboardHandler.class')
if keyboard_class.is_file():
    inspected = subprocess.run(['javap', '-p', '-c', str(keyboard_class)], capture_output=True, text=True)
    callbacks = [line.strip().split('//', 1)[-1].strip() for line in inspected.stdout.splitlines()
                 if 'invoke' in line and '//' in line and ('handler$' in line or 'iim$owned' in line)]
    write(current / 'keyboard-handler-order.json', {'scope': 'Read-only transformed handler symbol order; no Minecraft bytecode included',
          'actions_run': run, 'candidate_sha256': pin.get('sha256'), 'callbacks': callbacks})

probe = read(current / 'packaged-manifest.json')
server = read(current / 'server-fixture.json')
identities = {side: read(current / f'runtime-identity-{side}.json') for side in ('client', 'server')}
for side, identity in identities.items():
    check(side + '_actual_packaged_identity', identity.get('sha256') == pin.get('sha256')
          and identity.get('production_commit') == pin.get('production_commit')
          and identity.get('harness_commit') == commit and identity.get('actions_run') == run
          and identity.get('iim_source_output_loaded') is False and identity.get('required_scope') == scope)
check('client_probe_identity', probe.get('candidate_sha256') == pin.get('sha256')
      and probe.get('production_commit') == pin.get('production_commit')
      and probe.get('harness_commit') == commit and probe.get('actions_run') == run
      and probe.get('unchanged_production_jar_verified') is True)
check('focused_scope_only', probe.get('scenario_selection') == scope
      and probe.get('focus_phase') == focus.get('phase') and probe.get('protein_and_fill_executed') is False
      and server.get('required_scope') == scope and server.get('required_checks') == ['storage'])
flags = server.get('tested_flags', {})
check('no_repeated_protein_or_fill_checks', flags.get('fill') is False and flags.get('brew') is False
      and flags.get('sources') is False and all(server.get('check_outcomes', {}).get(name) == 'not_executed'
                                             for name in ('fill', 'brew', 'sources')))
check('storage_inventory_conserved', flags.get('storage') is True and server.get('status', {}).get('finished') is True
      and server.get('overall_failed') is False and not server.get('failures'))
results = probe.get('scenario_results', [])
groups = ({'bootstrap', 'search-input', 'server-summary'} if scope == 'search-input'
          else {'bootstrap', 'text-snapshot', 'server-summary'} if scope == 'text-only'
          else {'bootstrap', 'focus-storage', 'focus-emi', 'focus-shortcuts', 'server-summary'})
if focus.get('phase') == 'candidate' and scope not in {'text-only', 'search-input'}:
    groups |= {'text-normal', 'text-compact'}
check('complete_focused_scenarios', probe.get('status') == 'passed' and not probe.get('failures')
      and not probe.get('pending_scenarios') and {row.get('group') for row in results} == groups
      and all(row.get('status') == 'passed' for row in results))
check('actual_overlay_fixture', probe.get('overlays_disabled_for_test') is False and probe.get('synthetic_screen_used') is False
      and {'minecraft@1.21.1', 'neoforge@21.1.249', 'anyastorage@0.3.0-beta.9-camera',
           'emi@1.1.24+1.21.1+neoforge', 'jei@19.56.0.441', 'cobblemon@1.8.4+1.21.1'}
      <= set(probe.get('runtime', {}).get('loaded_mods', [])))

captures = []
for row in probe.get('captures', []):
    name = row.get('file', '')
    path = current / name
    safe = bool(name) and Path(name).name == name and name.endswith('.png')
    verified = safe and path.is_file() and digest(path) == row.get('sha256') and path.stat().st_size == row.get('bytes')
    verified = verified and row.get('original_framebuffer_capture') is True and row.get('image_modified_after_capture') is False
    verified = verified and row.get('candidate_sha256') == pin.get('sha256') and row.get('actions_run') == run
    verified = verified and row.get('harness_commit') == commit and row.get('production_commit') == pin.get('production_commit')
    succeeded = verified and row.get('failure_evidence') is False and any(
        result.get('step') == row.get('scenario') and result.get('status') == 'passed' for result in results)
    captures.append({'path': 'packaged/' + name, 'original_verified': verified, 'successful': succeeded, **row})
expected = 4 if scope == 'search-input' else 3 if scope == 'text-only' else 5 if focus.get('phase') == 'baseline' else 9
check('original_captures', len([row for row in captures if row['successful']]) == expected
      and len({row['file'] for row in captures}) == len(captures), f'Expected {expected} successful original images.')
if scope == 'text-only':
    snapshot = probe.get('text_snapshot', {})
    notice, full = snapshot.get('original_notice', ''), snapshot.get('complete_text', '')
    check('original_ready_notice_survives_refresh_and_resize', len(notice) > 100 and notice in full
          and snapshot.get('current_guide_revision', 0) > snapshot.get('initial_guide_revision', 0)
          and all(row.get('ui', {}).get('details_text') == full for row in captures if row['successful']))
if scope == 'search-input':
    measurements = probe.get('search_input', {})
    samples = measurements.get('samples', [])
    check('measured_physical_search_bursts', measurements.get('burst_samples') == 8 and len(samples) == 13
          and sum(row.get('kind') == 'burst' and row.get('issued_search_requests', 0) >= 60 for row in samples) == 8
          and {row.get('gui_scale') for row in samples} == {2, 3}
          and all(row.get('status') == 'passed' for row in samples))
    check('search_work_and_cache_bounded', bool(samples) and all(row.get('pending_query_capacity') == 1
          and row.get('observed_peak_pending_queries', 2) <= 1 and row.get('observed_peak_active_workers', 2) <= 1
          and row.get('item_index_snapshot_reused') is True and row.get('native_queries_and_inventory_preserved') is True
          for row in samples))
    check('clipboard_and_empty_result_recovery', {'copy-cut', 'paste-home-delete-end', 'no-results'} <= {row.get('label') for row in samples}
          and all(row.get('result_count') == 0 for row in samples if row.get('label') == 'no-results')
          and all(row.get('result_count') == measurements.get('item_index_size') for row in samples if row.get('label') == 'copy-cut'))
    check('performance_report_identity', measurements.get('candidate_sha256') == pin.get('sha256')
          and measurements.get('production_commit') == pin.get('production_commit')
          and measurements.get('harness_commit') == commit and measurements.get('actions_run') == run)
for step in ('INPUTS', 'COMPILE', 'VISUAL'):
    check('hosted_' + step.lower(), os.environ.get('IIM_' + step + '_OUTCOME') == 'success')
passed = all(check['passed'] for check in checks) and not diagnostics
manifest = {
    'format': 1, 'batch_status': 'passed' if passed else 'failed_or_incomplete',
    'verification_commit': commit, 'actions_run': run, 'artifact_name': 'IIM-focus-evidence-' + commit,
    'candidate': pin, 'phase': focus.get('phase'), 'scope': focus.get('scope'),
    'current_scenario_selection': scope, 'reused_focus': focus_reuse, 'reused_latest': latest_reuse,
    'current_original_captures': captures, 'validation_checks': checks, 'collection_diagnostics': diagnostics,
    'reused_green': {'directory': green_dir.name, 'run': green_run, 'sha256': green_sha,
                    'original_metadata_preserved': True, 'logic_comparison': class_comparison,
                    'earlier_ui_results_are_not_new_candidate_results': True},
    'headless_checks_executed_this_run': False, 'protein_or_recipe_fill_executed_this_run': False,
    'full_pack_verified': False, 'private_inputs_or_existing_player_data_used': False,
    'third_party_jars_in_evidence': False,
}
write(root / 'manifest.json', manifest)
write(candidate_dir / 'FOCUS_VERIFICATION.json', manifest | {'current_original_captures': [
    {'path': row['path'], 'scenario': row.get('scenario'), 'sha256': row.get('sha256')} for row in captures]})
(root / 'README.md').write_text(
    f"# IIM focused verification\n\nStatus: {manifest['batch_status']}\n\nRun: {run}\n\n"
    f"Verification commit: {commit}\n\nProduction candidate: {pin.get('filename')}\n\nSHA-256: {pin.get('sha256')}\n\n"
    "`packaged/` contains the current actual Minecraft framebuffer captures, scenario metadata, native input logs, and server reports. "
    "This is a disposable exact public Storage/EMI/JEI/Cobblemon fixture launched with ModDev and a separate test probe; IIM loads only from its packaged JAR. "
    "Earlier green results remain in `reused-green-ad52b5bf4571/` with their original run and JAR identities. "
    "The nonclient production class comparison supports reuse of unchanged logic; it does not relabel historical UI captures as a new candidate pass. "
    "Protein brewing and recipe filling were not repeated. No current headless test screenshots exist because no headless suite ran. "
    "This fixture does not establish full-pack parity, private live profile byte identity, or viewer cutover.\n")
print(json.dumps({'status': manifest['batch_status'], 'checks': checks, 'diagnostics': diagnostics}, indent=2))
if not passed:
    raise SystemExit(1)
