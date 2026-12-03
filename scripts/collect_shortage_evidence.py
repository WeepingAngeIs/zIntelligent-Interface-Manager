"""Collect one rendered insufficient-ingredient fill; preserve passing coverage once."""
from pathlib import Path
import hashlib
import json
import os
import shutil
import subprocess

if os.environ.get('GITHUB_ACTIONS') != 'true':
    raise SystemExit('Hosted Actions only.')

root = Path('build/evidence')
current = root / 'packaged'
current.mkdir(parents=True, exist_ok=True)
commit = os.environ['GITHUB_SHA']
run = f"{os.environ['GITHUB_SERVER_URL']}/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{os.environ['GITHUB_RUN_ID']}"
checks, diagnostics = [], []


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
    for path in source.rglob('*'):
        relative = path.relative_to(source)
        if (not path.is_file() or path.is_symlink()
                or path.suffix.lower() not in {'.json', '.png', '.log', '.txt', '.md', '.xml', '.html', '.css', '.js'}
                or any(p in {'world', 'worlds', 'mods', 'playerdata', 'region', 'entities', 'poi', 'binary'} for p in relative.parts)
                or not path.resolve().is_relative_to(source.resolve())):
            continue
        target = destination / relative
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(path, target)


pin = read(Path('packaged-verification/candidate.json'))
focus = read(Path('packaged-verification/focus.json'))
candidate_dir = Path('packaged-verification/inputs/candidate')
candidate = candidate_dir / pin.get('filename', 'missing.jar')
check('exact_approved_candidate', pin.get('production_commit') == '65ec65c120cff37ab159a57cb1269d93cd5403a9'
      and pin.get('sha256') == 'ae2c48a9d2fc1c3fc328ca8c9a1292fd78a1cd3d5099d9ac3af8383077e8da15'
      and candidate.is_file() and digest(candidate) == pin['sha256'] and candidate.stat().st_size == pin['bytes'] == 170712)
write(current / 'candidate-pin.json', pin)
write(current / 'focus-scope.json', focus)
for side in ('client', 'server'):
    log = Path(f'packaged-verification/run-{side}/logs/latest.log')
    if log.is_file():
        shutil.copy2(log, current / f'{side}-latest.log')
prior = focus.get('reused_shortage_baseline', {})
prior_input = Path('build/reused-shortage-baseline')
prior_manifest = read(prior_input / 'manifest.json')
prior_run = f"https://github.com/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{prior.get('run')}"
prior_dir = root / 'reused-guide-031472e2b88c'
copy_reports(prior_input, prior_dir)
copy_reports(Path('build/reused-current-assembly'), root / 'current-assembly')
check('completed_exact_candidate_batch_reused', prior_manifest.get('batch_status') == 'passed'
      and prior_manifest.get('candidate', {}).get('sha256') == pin['sha256'] == prior.get('sha256')
      and prior_manifest.get('evidence_collection_run', prior_manifest.get('actions_run')) == prior_run
      and prior_manifest.get('current_scenario_selection') == 'guide-chest')
prior_jars = list(Path('build/reused-shortage-baseline-jar').glob('*.jar'))
check('whole_jar_identical_to_passing_candidate', len(prior_jars) == 1 and digest(prior_jars[0]) == pin['sha256'])
changes = subprocess.check_output(['git', 'diff', '--name-only', pin['production_commit'], 'HEAD', '--',
    'src/main', 'build.gradle', 'settings.gradle', 'gradle.properties'], text=True).splitlines()
check('no_product_changes_or_rebuild', not changes and focus.get('candidate_source') == 'pinned', changes)
check('hundred_prior_original_captures_retained', len(list(prior_dir.rglob('*.png'))) == 100)

probe = read(current / 'packaged-manifest.json')
server = read(current / 'server-fixture.json')
shortage = read(current / 'shortage-server.json')
for side in ('client', 'server'):
    identity = read(current / f'runtime-identity-{side}.json')
    check('exact_runtime_' + side, identity.get('sha256') == pin['sha256']
          and identity.get('production_commit') == pin['production_commit'] and identity.get('harness_commit') == commit
          and identity.get('actions_run') == run and identity.get('iim_source_output_loaded') is False
          and identity.get('required_scope') == 'fill-shortage')
check('client_provenance', probe.get('candidate_sha256') == pin['sha256'] and probe.get('production_commit') == pin['production_commit']
      and probe.get('harness_commit') == commit and probe.get('actions_run') == run and probe.get('unchanged_production_jar_verified') is True)
results = probe.get('scenario_results', [])
check('complete_single_shortage_path', probe.get('status') == 'passed' and not probe.get('failures') and not probe.get('pending_scenarios')
      and len(results) == 14 and {r.get('group') for r in results} == {'bootstrap', 'fill-shortage', 'server-summary'}
      and all(r.get('status') == 'passed' for r in results))
check('passing_suites_not_repeated', focus.get('groups') == probe.get('scenario_selection') == server.get('required_scope') == 'fill-shortage'
      and server.get('required_checks') == ['fill_shortage'] and server.get('check_outcomes', {}).get('fill_shortage') == 'passed'
      and all(server.get('tested_flags', {}).get(k) is False for k in ('storage', 'fill', 'brew', 'sources', 'cursor_refusal'))
      and probe.get('positive_fill_executed') is False and probe.get('protein_executed') is False)
check('actual_approved_dependency_fixture', probe.get('synthetic_screen_used') is False and probe.get('overlays_disabled_for_test') is False
      and {'minecraft@1.21.1', 'neoforge@21.1.249', 'anyastorage@0.3.0-beta.9-camera', 'emi@1.1.24+1.21.1+neoforge',
           'jei@19.56.0.441', 'cobblemon@1.8.4+1.21.1'} <= set(probe.get('runtime', {}).get('loaded_mods', [])))
check('server_observation_provenance', shortage.get('candidate_sha256') == pin['sha256'] and shortage.get('production_commit') == pin['production_commit']
      and shortage.get('harness_commit') == commit and shortage.get('actions_run') == run)
check('ordinary_unlocked_supported_recipe_with_partial_ingredients', shortage.get('recipe') == 'minecraft:hopper'
      and shortage.get('recipe_unlocked') is True and shortage.get('ordinary_non_operator') is True
      and shortage.get('required_iron_ingots') == 5 and shortage.get('available_iron_ingots') == 16
      and shortage.get('chests') == shortage.get('hoppers') == 0)
check('server_every_original_slot_component_and_result_unchanged', shortage.get('passed') is True
      and shortage.get('original_menu_id') == shortage.get('menu_id') and shortage.get('inventory_slots_checked', 0) >= 36
      and len(shortage.get('baseline_slots', [])) == shortage.get('inventory_slots_checked')
      and shortage.get('all_slots_items_counts_components_unchanged') is True and shortage.get('grid_output_cursor_empty') is True
      and shortage.get('fixture_inventory_writes_after_prepare') is False and shortage.get('production_fill_method_called_directly_by_probe') is False)
data = probe.get('fill_shortage', {})
clicks = data.get('fill_clicks', [])
check('one_rendered_native_fill_attempt_only', probe.get('recipe_fill_attempts') == len(clicks) == 1
      and clicks[0].get('recipe_id') == 'minecraft:hopper' and clicks[0].get('input') == 'physical native mouse click'
      and data.get('production_fill_method_called_directly_by_probe') is False and data.get('fixture_inventory_writes_after_prepare') is False)
observations = data.get('observations', {})
check('original_native_context_and_inventory_retained', set(observations) == {'before', 'refused', 'details', 'native-return'}
      and all(r.get('same_native_context') is True and r.get('inventory_unchanged') is True and r.get('grid_output_cursor_empty') is True
              and r.get('iron_ingots') == 16 and r.get('chests') == r.get('hoppers') == 0 for r in observations.values()))
feedback = data.get('complete_feedback', '')
check('actual_server_names_the_shortage', feedback.startswith('Missing ordinary ingredients. Modified item components are preserved; place those items manually. Missing: 1 × ')
      and 'Chest' in feedback and observations.get('refused', {}).get('feedback') == feedback
      and observations.get('before', {}).get('feedback') == '')
check('footer_communicates_shortage', 'Missing ordinary ingredients' in observations.get('refused', {}).get('visible_footer', ''))
details = observations.get('details', {})
check('complete_shortage_visible_through_native_details', bool(feedback) and details.get('details_visible') is True
      and ''.join(feedback.split()) in ''.join(details.get('visible_details', '').split())
      and feedback in details.get('complete_details', ''))
check('compact_world_visible_card_geometry', all(observations.get(stage, {}).get('panel_bounds') == {'x': 41, 'y': 10, 'width': 252, 'height': 230}
      and observations.get(stage, {}).get('gui_scale') == 3 and observations.get(stage, {}).get('gui_width') == 334
      and observations.get(stage, {}).get('gui_height') == 250 and observations.get(stage, {}).get('iim_layout') == 'SEPARATE'
      for stage in ('before', 'refused', 'details')))
check('native_return_has_no_invalid_result', observations.get('native-return', {}).get('iim_expanded') is False
      and observations.get('native-return', {}).get('grid_output_cursor_empty') is True)
native = [r.get('command', []) for r in probe.get('input_log', []) if r.get('step') == 'Attempt Fill once with the chest missing']
check('single_os_fill_click_recorded', sum(c[-2:] == ['click', '1'] for c in native) == 1)
names = {'shortage-01-before-fill.png', 'shortage-02-shortage-feedback.png', 'shortage-03-complete-feedback.png', 'shortage-04-native-unchanged.png'}
captures = []
for row in probe.get('captures', []):
    name = row.get('file', '')
    path = current / name
    verified = bool(name) and Path(name).name == name and name.endswith('.png') and path.is_file()
    verified = verified and digest(path) == row.get('sha256') and path.stat().st_size == row.get('bytes')
    verified = verified and row.get('original_framebuffer_capture') is True and row.get('image_modified_after_capture') is False
    verified = verified and row.get('candidate_sha256') == pin['sha256'] and row.get('production_commit') == pin['production_commit']
    verified = verified and row.get('harness_commit') == commit and row.get('actions_run') == run and row.get('failure_evidence') is False
    verified = verified and any(r.get('step') == row.get('scenario') and r.get('status') == 'passed' for r in results)
    captures.append({'path': 'packaged/' + name, 'original_verified': verified, **row})
check('four_original_current_captures', {r['file'] for r in captures} == names and len(captures) == 4 and all(r['original_verified'] for r in captures))
for step in ('INPUTS', 'COMPILE', 'VISUAL'):
    check('hosted_' + step.lower(), os.environ.get('IIM_' + step + '_OUTCOME') == 'success')

passed = all(r['passed'] for r in checks) and not diagnostics
manifest = {'format': 1, 'batch_status': 'passed' if passed else 'failed_or_incomplete', 'verification_commit': commit,
    'actions_run': run, 'artifact_name': 'IIM-focus-evidence-' + commit, 'candidate': pin, 'scope': focus.get('scope'),
    'current_scenario_selection': 'fill-shortage', 'validation_checks': checks, 'collection_diagnostics': diagnostics,
    'current_original_captures': captures, 'reused_batch': {'directory': prior_dir.name, 'actions_run': prior_run,
        'same_exact_candidate': True, 'original_metadata_preserved': True}, 'headless_checks_executed_this_run': False,
    'positive_fill_executed_this_run': False, 'fill_attempts_this_run': len(clicks), 'protein_executed_this_run': False,
    'full_pack_verified': False, 'private_inputs_or_existing_player_data_used': False, 'third_party_jars_in_evidence': False}
write(root / 'manifest.json', manifest)
write(candidate_dir / 'FOCUS_VERIFICATION.json', manifest)
(root / 'README.md').write_text(f"# IIM ordinary insufficient-ingredient fill\n\nStatus: {manifest['batch_status']}\n\nRun: {run}\n\n"
    f"Verification commit: {commit}\n\nExact candidate: {pin['filename']}\n\nSHA-256: {pin['sha256']}\n\n"
    "One ordinary rendered hopper Fill attempt has sixteen iron ingots available but no chest. The footer reports the shortage, "
    "the real Details button exposes the complete missing-chest message, and the server verifies every original slot/count/component "
    "plus the empty grid/result/cursor. Four original screenshots and native OS input are in packaged/. "
    "The previous 100 original captures and their exact identities are preserved once in reused-guide-031472e2b88c/. "
    "No successful-fill control, cursor retry, Storage, Protein, source, headless or broad visibility/performance suite was rerun. "
    "There is no new headless screenshot and no full-pack or viewer-removal clearance.\n")
print(json.dumps({'status': manifest['batch_status'], 'checks': checks, 'diagnostics': diagnostics}, indent=2))
if not passed:
    raise SystemExit(1)
