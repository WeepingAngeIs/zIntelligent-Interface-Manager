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
world_visible = scope == 'world-visible'
toggle_fix = scope == 'fill-recovery' and focus.get('confirmed_fix', {}).get('reproduced_run') == 46933639354
toggle_class_delta = ['dev/anya/iim/client/IimClient$Session.class', 'dev/anya/iim/client/IimClient.class']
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

world_input = Path('build/reused-world-baseline')
world_history = root / 'reused-recovery-cc52059c8b1b'
if world_visible:
    copy_reports(world_input, world_history)
visibility_partial_evidence = []
for partial in (focus.get('visibility_partial_runs', []) if world_visible else []):
    source = Path('build/reused-visibility-partial-' + str(partial['run']))
    destination = root / ('partial-visibility-' + str(partial['run']))
    copy_reports(source / 'packaged', destination / 'packaged')
    original = read(source / 'manifest.json')
    partial_url = f"https://github.com/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{partial['run']}"
    check('prior_visibility_attempt_' + str(partial['run']),
          original.get('actions_run') == partial_url
          and original.get('candidate', {}).get('sha256') == pin.get('sha256')
          and original.get('current_scenario_selection') == 'world-visible'
          and original.get('batch_status') == 'failed_or_incomplete')
    if (source / 'manifest.json').is_file():
        shutil.copy2(source / 'manifest.json', destination / 'original-manifest.json')
    visibility_partial_evidence.append(partial | {'directory': destination.name, 'actions_run': partial_url,
        'candidate_sha256': pin.get('sha256'), 'original_metadata_preserved': True,
        'current_pass_claim': False})
green_input = world_input / 'reused-green-ad52b5bf4571' if world_visible else Path('build/reused-green')
green = read(green_input / 'manifest.json')
green_dir = world_history / 'reused-green-ad52b5bf4571' if world_visible else root / 'reused-green-ad52b5bf4571'
if not world_visible:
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

if not world_visible and focus.get('focus_baseline_run'):
    baseline = Path('build/reused-focus-baseline')
    destination = root / ('focus-baseline-' + str(focus['focus_baseline_run']))
    copy_reports(baseline / 'packaged', destination / 'packaged')
    if (baseline / 'manifest.json').is_file():
        shutil.copy2(baseline / 'manifest.json', destination / 'original-manifest.json')

if not world_visible and focus.get('prior_build_run'):
    destination = root / ('assembly-check-failure-' + str(focus['prior_build_run']))
    copy_reports(Path('build/reused-focus-build-failure'), destination)
    write(destination / 'scope.json', {
        'actions_run': f"https://github.com/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{focus['prior_build_run']}",
        'scope': 'Java assembly passed; an outdated exact client-mixin packaging allow-list rejected the added keyboard hook. No rendered or headless tests ran.',
        'artifact': focus['prior_build_evidence_artifact'], 'screenshots': [],
    })

for partial in ([] if world_visible else focus.get('partial_runs', [])):
    source = Path('build/reused-focus-partial-' + str(partial['run']))
    destination = root / ('partial-focus-' + str(partial['run']))
    copy_reports(source / 'packaged', destination / 'packaged')
    if (source / 'manifest.json').is_file():
        shutil.copy2(source / 'manifest.json', destination / 'original-manifest.json')

focus_reuse = {}
if scope in {'text-only', 'search-input', 'fill-recovery'}:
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
    if toggle_fix:
        focus_reuse['scope'] = 'Historical focus/shortcut/fullscreen results retain their original JAR and run. IimClient and Session changed for the confirmed opening-toggle defect; current Storage reopen and native fill recovery cover the affected path, not every historical keyboard combination.'
        check('only_declared_keyboard_classes_changed', focus_reuse.get('changed_classes') == toggle_class_delta, focus_reuse)
    else:
        check('unchanged_keyboard_and_other_classes', focus_reuse['unchanged_outside_recipe_panel'], focus_reuse)
    write(root / 'reused-focus-comparison.json', focus_reuse)

latest_reuse = {}
if scope in {'search-input', 'fill-recovery'}:
    prior = focus.get('reused_latest', {})
    source = Path('build/reused-latest-passing')
    prior_manifest = read(source / 'manifest.json')
    prior_run = f"https://github.com/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{prior.get('run')}"
    check('latest_passing_candidate_preserved', prior_manifest.get('batch_status') == 'passed'
          and prior_manifest.get('candidate', {}).get('sha256') == prior.get('sha256')
          and prior_manifest.get('candidate', {}).get('production_commit') == prior.get('production_commit')
          and (toggle_fix or prior.get('sha256') == pin.get('sha256') and prior.get('production_commit') == pin.get('production_commit'))
          and prior_manifest.get('actions_run') == prior_run)
    destination = root / 'reused-text-10b12be90d0b'
    copy_reports(source / 'packaged', destination / 'packaged')
    if (source / 'manifest.json').is_file():
        shutil.copy2(source / 'manifest.json', destination / 'original-manifest.json')
    latest_reuse = {'actions_run': prior_run, 'candidate_sha256': prior.get('sha256'),
                    'same_exact_candidate': prior.get('sha256') == pin.get('sha256'),
                    'directory': destination.name, 'scope': 'Historical complete-notice refresh/resize evidence retains its original candidate and run; no Details scenario repeated.'}
    if toggle_fix:
        prior_jars = list(Path('build/reused-latest-jar').glob('*.jar'))
        valid_jar = len(prior_jars) == 1 and digest(prior_jars[0]) == prior.get('sha256')
        check('latest_passing_jar_identity', valid_jar)
        delta = {'baseline_sha256': prior.get('sha256'), 'candidate_sha256': pin.get('sha256'),
                 'scope': 'All production classes; only the confirmed toggle-character ownership fix may differ', 'changed_classes': []}
        if valid_jar and candidate.is_file():
            def all_classes(path):
                with zipfile.ZipFile(path) as jar:
                    return {name: hashlib.sha256(jar.read(name)).hexdigest() for name in jar.namelist()
                            if name.startswith('dev/anya/iim/') and name.endswith('.class')}
            previous, now = all_classes(prior_jars[0]), all_classes(candidate)
            delta.update(compared_classes=len(previous), changed_classes=sorted(
                name for name in previous.keys() | now.keys() if previous.get(name) != now.get(name)))
        check('exact_confirmed_toggle_fix_delta', valid_jar and delta['changed_classes'] == toggle_class_delta, delta)
        latest_reuse['class_comparison'] = delta
        write(root / 'latest-candidate-comparison.json', delta)

search_reuse = {}
if scope == 'fill-recovery':
    prior = focus.get('reused_search', {})
    source = Path('build/reused-search-passing')
    prior_manifest = read(source / 'manifest.json')
    prior_run = f"https://github.com/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{prior.get('run')}"
    check('passing_search_evidence_preserved', prior_manifest.get('batch_status') == 'passed'
          and prior_manifest.get('candidate', {}).get('sha256') == prior.get('sha256')
          and (toggle_fix or prior.get('sha256') == pin.get('sha256'))
          and prior_manifest.get('actions_run') == prior_run and prior_manifest.get('current_scenario_selection') == 'search-input')
    destination = root / 'reused-search-107051647ca2'
    copy_reports(source / 'packaged', destination / 'packaged')
    if (source / 'manifest.json').is_file():
        shutil.copy2(source / 'manifest.json', destination / 'original-manifest.json')
    search_reuse = {'actions_run': prior_run, 'candidate_sha256': prior.get('sha256'),
                    'same_exact_candidate': prior.get('sha256') == pin.get('sha256'),
                    'directory': destination.name, 'scope': 'Historical rapid-input, clipboard and warm search measurements retain their original candidate and run; current ordinary typing and native return checks cover the changed toggle ownership, not a new performance measurement.'}

recovery_reuse = {}
if world_visible:
    prior = focus.get('reused_recovery', {})
    prior_manifest = read(world_input / 'manifest.json')
    prior_run = f"https://github.com/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{prior.get('run')}"
    check('passing_cursor_recovery_evidence_preserved', prior_manifest.get('batch_status') == 'passed'
          and prior_manifest.get('candidate', {}).get('sha256') == prior.get('sha256')
          and prior_manifest.get('candidate', {}).get('production_commit') == prior.get('production_commit')
          and prior_manifest.get('actions_run') == prior_run
          and prior_manifest.get('current_scenario_selection') == 'fill-recovery')
    prior_jars = list(Path('build/reused-world-baseline-jar').glob('*.jar'))
    valid_jar = len(prior_jars) == 1 and digest(prior_jars[0]) == prior.get('sha256')
    check('recent_toggle_fix_jar_identity', valid_jar)
    delta = {'scope': 'All production classes compared with the latest verified Alt+R/recovery candidate',
             'baseline_sha256': prior.get('sha256'), 'candidate_sha256': pin.get('sha256'), 'changed_classes': []}
    if valid_jar and candidate.is_file():
        def world_classes(path):
            with zipfile.ZipFile(path) as jar:
                return {name: hashlib.sha256(jar.read(name)).hexdigest() for name in jar.namelist()
                        if name.startswith('dev/anya/iim/') and name.endswith('.class')}
        previous, now = world_classes(prior_jars[0]), world_classes(candidate)
        delta.update(compared_classes=len(previous), changed_classes=sorted(
            name for name in previous.keys() | now.keys() if previous.get(name) != now.get(name)))
    check('only_modal_geometry_and_render_classes_changed', valid_jar and delta['changed_classes'] == toggle_class_delta, delta)
    source_path = 'src/main/java/dev/anya/iim/client/IimClient.java'
    previous_source = subprocess.check_output(['git', 'show', prior['production_commit'] + ':' + source_path], text=True)
    current_source = Path(source_path).read_text()
    def input_routes(source):
        start = source.index('    private void rawMouse(')
        end = source.index('\n    /** One live session only:', start)
        return source[start:end].encode()
    before_routes, after_routes = input_routes(previous_source), input_routes(current_source)
    routes = {'scope': 'Complete raw mouse, screen-input, key/character and release routes, including the recent toggleKeys fix',
              'baseline_sha256': hashlib.sha256(before_routes).hexdigest(),
              'candidate_sha256': hashlib.sha256(after_routes).hexdigest(), 'unchanged': before_routes == after_routes}
    check('recent_alt_r_and_input_routes_unchanged', routes['unchanged'], routes)
    recovery_reuse = {'actions_run': prior_run, 'candidate_sha256': prior.get('sha256'), 'directory': world_history.name,
                     'scope': 'Entire previously consolidated evidence preserved under its original run/JAR identity; no fill recovery, Protein, source-rule or performance suite repeated.',
                     'same_exact_candidate': prior.get('sha256') == pin.get('sha256'), 'class_comparison': delta,
                     'preserved_input_routes': routes, 'historical_ui_does_not_prove_world_visibility': True}
    write(root / 'reused-recovery-comparison.json', recovery_reuse)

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
flags = server.get('tested_flags', {})
if scope == 'fill-recovery':
    check('focused_recovery_scope_only', probe.get('scenario_selection') == scope
          and probe.get('focus_phase') == focus.get('phase') and probe.get('protein_executed') is False
          and probe.get('recipe_fill_executed') is True and server.get('required_scope') == scope
          and server.get('required_checks') == ['storage', 'cursor_refusal', 'fill'])
    check('no_unrelated_scenarios_repeated', flags.get('brew') is False
          and flags.get('sources') is False and all(server.get('check_outcomes', {}).get(name) == 'not_executed'
                                                 for name in ('brew', 'sources')))
    check('affected_storage_reopen_inventory_conserved', flags.get('storage') is True
          and server.get('check_outcomes', {}).get('storage') == 'passed')
    recovery = server.get('fill_recovery', {})
    check('server_refusal_and_same_menu_recovery', flags.get('cursor_refusal') is True and flags.get('fill') is True
          and recovery.get('cursor_refusal_verified') is True and recovery.get('same_menu_retry_verified') is True
          and recovery.get('original_menu_id') == recovery.get('current_menu_id')
          and server.get('status', {}).get('finished') is True and server.get('overall_failed') is False and not server.get('failures'))
else:
    check('focused_scope_only', probe.get('scenario_selection') == scope
          and probe.get('focus_phase') == focus.get('phase') and probe.get('protein_and_fill_executed') is False
          and server.get('required_scope') == scope and server.get('required_checks') == ['storage'])
    check('no_repeated_protein_or_fill_checks', flags.get('fill') is False and flags.get('brew') is False
          and flags.get('sources') is False and all(server.get('check_outcomes', {}).get(name) == 'not_executed'
                                                 for name in ('fill', 'brew', 'sources')))
    check('storage_inventory_conserved', flags.get('storage') is True and server.get('status', {}).get('finished') is True
          and server.get('overall_failed') is False and not server.get('failures'))
results = probe.get('scenario_results', [])
groups = ({'bootstrap', 'toggle-recovery', 'fill-recovery', 'server-summary'} if scope == 'fill-recovery'
          else {'bootstrap', 'world-normal', 'world-resize', 'world-compact', 'world-return', 'server-summary'} if world_visible
          else {'bootstrap', 'search-input', 'server-summary'} if scope == 'search-input'
          else {'bootstrap', 'text-snapshot', 'server-summary'} if scope == 'text-only'
          else {'bootstrap', 'focus-storage', 'focus-emi', 'focus-shortcuts', 'server-summary'})
if focus.get('phase') == 'candidate' and scope not in {'text-only', 'search-input', 'fill-recovery', 'world-visible'}:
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
expected = 13 if world_visible else 7 if scope == 'fill-recovery' else 4 if scope == 'search-input' else 3 if scope == 'text-only' else 5 if focus.get('phase') == 'baseline' else 9
check('original_captures', len([row for row in captures if row['successful']]) == expected
      and len({row['file'] for row in captures}) == len(captures), f'Expected {expected} successful original images.')
if world_visible:
    observations = probe.get('world_visibility', {})
    surface_names = {f'world-{size}-{view}.png' for size in ('normal', 'compact')
                     for view in ('items', 'recipes', 'guide', 'preferences', 'details')}
    surfaces = [row for row in captures if row.get('file') in surface_names]
    references = {row.get('file'): row for row in captures if row.get('world_visibility', {}).get('role') == 'world-reference'}
    check('original_world_references_at_both_sizes', set(references) == {
        'world-00-normal-reference.png', 'world-00-compact-reference.png'}
        and all(row.get('successful') and row.get('world_visibility', {}).get('camera_kept_fixed_with_native_chat') is True
                for row in references.values()))
    world_details = []
    for row in surfaces:
        observation = row.get('world_visibility', {})
        reference = references.get(observation.get('reference_file'), {})
        box = observation.get('panel_bounds', {})
        w, h = observation.get('viewport_gui_width', 0), observation.get('viewport_gui_height', 0)
        geometry = w > 0 and h > 0 and box.get('x', 0) >= w // 8 and w - box.get('x', 0) - box.get('width', w) >= w // 8
        geometry = geometry and box.get('y', 0) >= 6 and h - box.get('y', 0) - box.get('height', h) >= 6
        verified = row.get('successful') and observation.get('role') == 'bounded-iim' and observation.get('passed') is True
        verified = verified and reference.get('successful') and reference.get('sha256') == observation.get('reference_sha256')
        verified = verified and geometry and observation.get('sampled_original_world_pixels', 0) > 1000
        verified = verified and observation.get('world_pixel_match_fraction', 0) >= 0.85
        verified = verified and observation.get('per_channel_match_tolerance') == 8 and observation.get('minimum_world_match_fraction') == 0.85
        verified = verified and observation.get('current_rendered_hits_inside_card') is True and observation.get('world_pixels_modified_by_probe') is False
        sample = observation.get('sample_gui_bounds', {})
        verified = verified and sample == {'x': 8, 'y': max(30, h // 3), 'width': max(1, box.get('x', 0) - 16),
                                          'height': max(1, h * 3 // 5 - max(30, h // 3))}
        world_details.append({'file': row['file'], 'passed': bool(verified), 'world_pixel_match_fraction': observation.get('world_pixel_match_fraction'),
                              'uncovered_by_iim_card_fraction': observation.get('uncovered_by_iim_card_fraction'), 'panel_bounds': box})
    check('every_owned_view_keeps_actual_world_visible', {row['file'] for row in surfaces} == surface_names
          and all(row['passed'] for row in world_details), world_details)
    check('current_world_views_use_actual_storage', len(surfaces) == 10
          and all(row.get('ui', {}).get('screen_class') == 'dev.anya.storage.Client$Screen'
                  and row.get('ui', {}).get('menu_class') == 'dev.anya.storage.StoreMenu'
                  and row.get('ui', {}).get('iim_expanded') is True and row.get('ui', {}).get('iim_layout') == 'SEPARATE'
                  and row.get('ui', {}).get('storage_query') == 'iron' and row.get('ui', {}).get('emi_search_text') == 'diamond'
                  for row in surfaces))
    guide_frames = [row for row in surfaces if row['file'].endswith('-guide.png')]
    check('readable_searchable_guide_in_bounded_card', len(guide_frames) == 2
          and all(row.get('ui', {}).get('guide_visible') is True and row.get('ui', {}).get('guide_query') == 'evoker'
                  and row.get('ui', {}).get('selected_item') == 'minecraft:totem_of_undying'
                  and any(source.get('kind') == 'mob' and source.get('sourceId') == 'minecraft:entities/evoker'
                          for source in row.get('ui', {}).get('visible_guide_sources', [])) for row in guide_frames))
    clicks = observations.get('clicks', [])
    controls = ['Change button color', 'Prefer the other side', 'Toggle a larger separate recipe view', 'Read full status', 'How to get this item']
    check('native_toolbar_guide_and_details_clicks_at_both_sizes', all(
        any(row.get('control') == control and row.get('gui_scale') == scale and row.get('rendered_hitbox')
            and row.get('input') == 'physical native mouse click' for row in clicks)
        for control in controls for scale in (2, 3)))
    check('outside_card_clicks_do_not_escape_modal_input', len([row for row in clicks if row.get('control') == 'outside-card']) == 2
          and all(row.get('gui_x', 100000) < row.get('panel_bounds', {}).get('x', 0)
                  for row in clicks if row.get('control') == 'outside-card')
          and any(row.get('control') == 'Collapse / return' and row.get('gui_scale') == 3 for row in clicks))
    by_name = {row['file']: row for row in surfaces}
    check('toolbar_configuration_remains_local_and_saved', all(
        by_name.get(f'world-{size}-preferences.png', {}).get('world_visibility', {}).get('button_color')
            != by_name.get(f'world-{size}-guide.png', {}).get('world_visibility', {}).get('button_color')
        and by_name.get(f'world-{size}-preferences.png', {}).get('world_visibility', {}).get('preferred_side')
            != by_name.get(f'world-{size}-guide.png', {}).get('world_visibility', {}).get('preferred_side')
        for size in ('normal', 'compact')) and observations.get('server_disclosure_policy_changed') is False
          and observations.get('native_storage_screen_modified') is False)
    returns = observations.get('alt_r_returns', {})
    check('recent_toggle_fix_preserved_in_recipe_and_guide', set(returns) == {'normal-recipe', 'compact-guide'}
          and returns.get('normal-recipe', {}).get('query') == 'minecraft:oak_planks'
          and returns.get('normal-recipe', {}).get('guide') is False
          and returns.get('compact-guide', {}).get('query') == 'evoker' and returns.get('compact-guide', {}).get('guide') is True
          and all(row.get('owned_keys_released') is True and row.get('native_context_intact') is True for row in returns.values()))
    resize = observations.get('open_resize', {})
    check('open_resize_preserves_native_context', resize.get('same_original_screen_and_menu') is True
          and resize.get('native_queries_and_inventory_preserved') is True and resize.get('gui_scale') == 3)
    detail_frames = [row for row in surfaces if row['file'].endswith('-details.png')]
    check('full_details_and_native_compact_scroll_remain_accessible', len(detail_frames) == 2
          and all(row.get('ui', {}).get('details_visible') is True and len(row.get('ui', {}).get('details_text', '')) > 100 for row in detail_frames)
          and by_name.get('world-compact-details.png', {}).get('ui', {}).get('details_scroll', 0) > 0
          and any(row.get('step') == 'Scroll compact Details using the physical wheel' and row.get('status') == 'passed' for row in results))
    check('world_scope_reuses_completed_recipe_checks', observations.get('recipe_fill_or_brewing_executed') is False
          and observations.get('new_source_rule_validation_executed') is False)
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
if scope == 'fill-recovery':
    recovery = probe.get('fill_recovery', {})
    observations = recovery.get('observations', {})
    held, refused, restored, reopened, retry, native = [observations.get(name, {}) for name in ('held', 'refused', 'restored', 'reopened', 'retry', 'native-result')]
    clicks = recovery.get('fill_clicks', [])
    check('actual_refusal_button_path', len(clicks) == 2 and [row.get('phase') for row in clicks] == ['occupied-cursor', 'cursor-cleared-retry']
          and [row.get('cursor_count') for row in clicks] == [16, 0]
          and all(row.get('recipe_id') == 'minecraft:oak_planks' and row.get('input') == 'physical native mouse click' for row in clicks))
    check('cursor_refusal_feedback_and_conservation', held.get('cursor_count') == 16 and refused.get('cursor_count') == 16
          and refused.get('feedback') == 'Put down the item on your cursor before filling.'
          and refused.get('grid_and_output_empty') is True and refused.get('inventory_logs') == 0 and refused.get('inventory_planks') == 64)
    check('physical_restore_then_validated_retry', restored.get('cursor_count') == 0 and restored.get('inventory_logs') == 16
          and restored.get('grid_and_output_empty') is True and retry.get('cursor_count') == 0
          and retry.get('inventory_logs') == 15 and retry.get('grid_logs') == 1 and retry.get('inventory_planks') == 64
          and retry.get('output_item') == 'minecraft:oak_planks' and retry.get('output_count') == 4
          and native.get('output_count') == 4 and native.get('iim_expanded') is False)
    check('selected_recipe_retained_on_retry', reopened.get('iim_query') == 'minecraft:oak_planks'
          and reopened.get('selected_item') == 'minecraft:oak_planks' and reopened.get('iim_expanded') is True
          and reopened.get('cursor_count') == 0 and reopened.get('grid_and_output_empty') is True)
    check('native_context_retained_during_recovery', set(observations) == {'held', 'refused', 'restored', 'reopened', 'retry', 'native-result'}
          and len({row.get('menu_id') for row in observations.values()}) == 1
          and all(row.get('same_original_screen') is True and row.get('same_original_menu') is True
                  and row.get('emi_query') == '' and row.get('gui_scale') == 3 for row in observations.values()))
    check('recovery_not_simulated_or_storage_fill_claim', recovery.get('fixture_command_inventory_writes_after_prepare') is False
          and recovery.get('production_fill_method_called_directly_by_probe') is False
          and recovery.get('storage_ui_executed') is True and recovery.get('storage_fill_executed') is False)
    toggles = recovery.get('toggle_observations', {})
    check('actual_storage_selected_recipe_reopen_at_both_scales', set(toggles) == {'normal-reopen', 'compact-reopen', 'native-return'}
          and toggles.get('normal-reopen', {}).get('gui_scale') == 2 and toggles.get('compact-reopen', {}).get('gui_scale') == 3
          and all(row.get('screen_class') == 'dev.anya.storage.Client$Screen' and row.get('same_original_screen') is True
                  and row.get('native_context_intact') is True and row.get('owned_keys_released') is True
                  and row.get('iim_query') == 'minecraft:oak_planks' and row.get('selected_item') == 'minecraft:oak_planks'
                  and row.get('recipe_id') == 'minecraft:oak_planks' and row.get('storage_query') == 'iron'
                  and row.get('emi_query') == 'diamond' for row in toggles.values())
          and len({row.get('menu_id') for row in toggles.values()}) == 1
          and toggles.get('native-return', {}).get('iim_expanded') is False and toggles.get('native-return', {}).get('emi_focused') is True)
for step in ('INPUTS', 'COMPILE', 'VISUAL'):
    check('hosted_' + step.lower(), os.environ.get('IIM_' + step + '_OUTCOME') == 'success')
passed = all(check['passed'] for check in checks) and not diagnostics
manifest = {
    'format': 1, 'batch_status': 'passed' if passed else 'failed_or_incomplete',
    'verification_commit': commit, 'actions_run': run, 'artifact_name': 'IIM-focus-evidence-' + commit,
    'candidate': pin, 'phase': focus.get('phase'), 'scope': focus.get('scope'),
    'current_scenario_selection': scope, 'reused_focus': focus_reuse, 'reused_latest': latest_reuse, 'reused_search': search_reuse,
    'reused_recovery': recovery_reuse, 'partial_visibility_attempts': visibility_partial_evidence,
    'current_original_captures': captures, 'validation_checks': checks, 'collection_diagnostics': diagnostics,
    'reused_green': {'directory': str(green_dir.relative_to(root)), 'run': green_run, 'sha256': green_sha,
                    'original_metadata_preserved': True, 'logic_comparison': class_comparison,
                    'earlier_ui_results_are_not_new_candidate_results': True},
    'headless_checks_executed_this_run': False, 'protein_or_recipe_fill_executed_this_run': scope == 'fill-recovery',
    'protein_executed_this_run': False, 'recipe_fill_executed_this_run': scope == 'fill-recovery',
    'recipe_fill_execution_scope': 'New occupied-cursor refusal and same-menu retry only' if scope == 'fill-recovery' else 'none',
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
    "Earlier green results remain under the reused directories declared in the manifest, with their original run and JAR identities. "
    "The nonclient production class comparison supports reuse of unchanged logic; it does not relabel historical UI captures as a new candidate pass. "
    "Only the current scenario selection executes. World-visible checks item/recipe/Guide/Details and toolbar views with native input and original-world framebuffer comparisons; it reuses the previous fill-recovery and Protein results. "
    "No current headless test screenshots exist because no headless suite ran. "
    "This fixture does not establish full-pack parity, private live profile byte identity, or viewer cutover.\n")
print(json.dumps({'status': manifest['batch_status'], 'checks': checks, 'diagnostics': diagnostics}, indent=2))
if not passed:
    raise SystemExit(1)

