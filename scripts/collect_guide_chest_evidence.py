"""Collect one exact-JAR rendered acquisition path; preserve completed evidence once."""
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
collection_commit = os.environ['GITHUB_SHA']
collection_run = f"{os.environ['GITHUB_SERVER_URL']}/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{os.environ['GITHUB_RUN_ID']}"
commit, run = collection_commit, collection_run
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
        if (not path.is_file() or path.is_symlink() or path.suffix.lower() not in {'.json', '.png', '.log', '.txt', '.md', '.xml', '.html', '.css', '.js'}
                or any(p in {'world', 'worlds', 'mods', 'playerdata', 'region', 'entities', 'poi', 'binary'} for p in relative.parts)
                or not path.resolve().is_relative_to(source.resolve())):
            continue
        target = destination / relative
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(path, target)


pin = read(Path('packaged-verification/candidate.json'))
focus = read(Path('packaged-verification/focus.json'))
reuse = focus.get('guide_chest_reuse')
origin = {}
if reuse:
    # Evidence-only recovery keeps the actual capture/runtime identity. Never
    # relabel already completed gameplay as a new client run.
    commit = reuse['harness_commit']
    run = f"https://github.com/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{reuse['run']}"
    origin = read(root / 'original-actions.json')
    check('original_failed_consolidation_provenance', origin.get('run', {}).get('id') == reuse['run']
          and origin.get('run', {}).get('head_sha') == commit and origin.get('run', {}).get('status') == 'completed'
          and origin.get('run', {}).get('conclusion') == 'failure' and origin.get('job', {}).get('id') == reuse['job']
          and origin.get('job', {}).get('run_id') == reuse['run']
          and origin.get('archive_sha256') == reuse['artifact_sha256'])
    unchanged_probe = subprocess.check_output(['git', 'diff', '--name-only', commit, 'HEAD', '--',
        'packaged-verification/src', 'packaged-verification/build.gradle', 'src/gameTest'], text=True).splitlines()
    check('passed_gameplay_probe_not_changed_or_reexecuted', not unchanged_probe, unchanged_probe)
candidate_dir = Path('packaged-verification/inputs/candidate')
candidate = candidate_dir / pin.get('filename', 'missing.jar')
check('exact_candidate_bytes', candidate.is_file() and digest(candidate) == pin.get('sha256') and candidate.stat().st_size == pin.get('bytes'))
write(current / 'candidate-pin.json', pin)
write(current / 'focus-scope.json', focus)
for side in ('client', 'server'):
    log = Path(f'packaged-verification/run-{side}/logs/latest.log')
    if log.is_file():
        shutil.copy2(log, current / f'{side}-latest.log')

prior = focus.get('reused_world', {})
prior_input = Path('build/reused-guide-world')
prior_manifest = read(prior_input / 'manifest.json')
prior_run = f"https://github.com/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{prior.get('run')}"
prior_dir = root / 'reused-world-5659f319461a'
copy_reports(prior_input, prior_dir)
copy_reports(Path('build/reused-current-assembly'), root / 'current-assembly')
check('passing_exact_candidate_world_evidence_preserved', prior_manifest.get('batch_status') == 'passed'
      and prior_manifest.get('candidate', {}).get('sha256') == pin.get('sha256') == prior.get('sha256')
      and prior_manifest.get('actions_run') == prior_run and prior_manifest.get('current_scenario_selection') == 'world-visible')
prior_jars = list(Path('build/reused-guide-world-jar').glob('*.jar'))
check('same_exact_previously_verified_jar', len(prior_jars) == 1 and digest(prior_jars[0]) == pin.get('sha256'))
production_changes = subprocess.check_output(['git', 'diff', '--name-only', pin['production_commit'], 'HEAD', '--',
    'src/main', 'build.gradle', 'settings.gradle', 'gradle.properties'], text=True).splitlines()
check('no_product_source_changes_or_rebuild', not production_changes and focus.get('candidate_source') == 'pinned', production_changes)
classes = {}
if candidate.is_file() and len(prior_jars) == 1:
    def class_hashes(path):
        with zipfile.ZipFile(path) as jar:
            return {name: hashlib.sha256(jar.read(name)).hexdigest() for name in jar.namelist()
                    if name.startswith('dev/anya/iim/') and name.endswith('.class')}
    before, now = class_hashes(prior_jars[0]), class_hashes(candidate)
    classes = {'compared_classes': len(before), 'changed_classes': sorted(k for k in before.keys() | now.keys() if before.get(k) != now.get(k))}
check('all_production_classes_identical', classes.get('compared_classes') == 66 and classes.get('changed_classes') == [], classes)

probe = read(current / 'packaged-manifest.json')
server = read(current / 'server-fixture.json')
acquisition = read(current / 'guide-chest-server.json')
for side in ('client', 'server'):
    identity = read(current / f'runtime-identity-{side}.json')
    check('runtime_' + side + '_exact_jar', identity.get('sha256') == pin.get('sha256')
          and identity.get('production_commit') == pin.get('production_commit') and identity.get('harness_commit') == commit
          and identity.get('actions_run') == run and identity.get('iim_source_output_loaded') is False
          and identity.get('required_scope') == 'guide-chest')
check('client_provenance', probe.get('candidate_sha256') == pin.get('sha256') and probe.get('production_commit') == pin.get('production_commit')
      and probe.get('harness_commit') == commit and probe.get('actions_run') == run and probe.get('unchanged_production_jar_verified') is True)
results = probe.get('scenario_results', [])
check('complete_single_acquisition_path', probe.get('status') == 'passed' and not probe.get('failures') and not probe.get('pending_scenarios')
      and {row.get('group') for row in results} == {'bootstrap', 'guide-menu', 'guide-craft', 'guide-loot', 'server-summary'}
      and all(row.get('status') == 'passed' for row in results))
flags = server.get('tested_flags', {})
check('scope_does_not_repeat_passing_suites', focus.get('groups') == probe.get('scenario_selection') == server.get('required_scope') == 'guide-chest'
      and probe.get('protein_and_fill_executed') is False and server.get('required_checks') == ['sources', 'disabled_native_craft', 'alternate_chest_acquisition']
      and flags.get('sources') is True and all(flags.get(k) is False for k in ('storage', 'fill', 'brew', 'cursor_refusal'))
      and all(server.get('check_outcomes', {}).get(k) == 'not_executed' for k in ('storage', 'fill', 'brew', 'cursor_refusal')))
check('actual_approved_dependency_fixture', probe.get('synthetic_screen_used') is False and probe.get('overlays_disabled_for_test') is False
      and {'minecraft@1.21.1', 'neoforge@21.1.249', 'anyastorage@0.3.0-beta.9-camera', 'emi@1.1.24+1.21.1+neoforge',
           'jei@19.56.0.441', 'cobblemon@1.8.4+1.21.1'} <= set(probe.get('runtime', {}).get('loaded_mods', [])))
check('acquisition_server_provenance', acquisition.get('candidate_sha256') == pin.get('sha256') and acquisition.get('production_commit') == pin.get('production_commit')
      and acquisition.get('harness_commit') == commit and acquisition.get('actions_run') == run)
check('ordinary_player_and_unchanged_policy', acquisition.get('ordinary_non_operator') is True
      and acquisition.get('guide_permissions_changed') is False and acquisition.get('fixture_inventory_writes_after_prepare') is False
      and acquisition.get('production_jar_changed') is False)
fixtures = acquisition.get('effective_existing_fixture_resources', {})
fixture_hashes = {
    'iim_test:recipe/disabled_recipe.json': '753d30e32143dba938b7c01d71cda9ff074d4f51b0e151e6f8d7693608222e39',
    'minecraft:loot_table/chests/iim_test_enabled.json': '24b8df398ea730a4161914a0eacd7055730216d59d680d0d5a2c600e32dabaee',
    'minecraft:loot_table/chests/iim_test_disabled.json': '62a9cd3622b17470e71b358786d8df768048fde698c84c76a80f86abaf118ced',
    'iim_private:loot_table/chests/secret_fixture.json': '24b8df398ea730a4161914a0eacd7055730216d59d680d0d5a2c600e32dabaee'}
check('existing_synthetic_resources_verbatim', acquisition.get('existing_fixture_resources_changed') is False
      and set(fixtures) == set(fixture_hashes) and all(fixtures[k].get('sha256') == v for k, v in fixture_hashes.items()))
check('disabled_recipe_and_private_sources_excluded', acquisition.get('disabled_recipe') == 'iim_test:disabled_recipe'
      and acquisition.get('disabled_recipe_absent_from_manager_catalog_and_guide') is True
      and acquisition.get('existing_enabled_disabled_private_source_guards') is True)
target = 'minecraft:emerald_block'
alternate = 'minecraft:chests/trial_chambers/intersection'
check('effective_same_item_chest_source', acquisition.get('target_item') == target and acquisition.get('alternate_source') == alternate
      and any(s.get('kind') == 'chest' and s.get('sourceId') == alternate for s in acquisition.get('alternate_sources', []))
      and len(acquisition.get('alternate_loaded_table_sha256', '')) == 64)
stone = acquisition.get('ordinary_stone_craft', {})
check('ordinary_stone_craft_does_not_offer_disabled_result', stone.get('grid_stone') == 1 and stone.get('native_preview') == 'minecraft:stone_button'
      and stone.get('disabled_emerald_output_absent') is True and stone.get('preview_output_taken') is False
      and stone.get('item_components_conserved') is True and stone.get('recipe_packet_or_fill_invoked') is False)
opened = acquisition.get('actual_opened_chest', {})
claimed = acquisition.get('ordinary_collection', {})
check('fresh_chest_native_generation', acquisition.get('fresh_chest_ungenerated') is True and acquisition.get('inventory_restored_before_chest') is True
      and acquisition.get('seed_selection_is_fixture_setup_not_gameplay_evidence') is True
      and 0 < acquisition.get('selected_loot_seed', 0) <= acquisition.get('bounded_seed_limit', 0) == 256
      and opened.get('loot_generated_by_native_open') is True and opened.get('fixture_granted_output') is False
      and opened.get('matches_effective_table_roll') is True and opened.get('emerald_blocks', 0) > 0)
check('actual_collection_conserves_all_items_and_components', acquisition.get('passed') is True
      and server.get('guide_chest_acquisition_passed') is True and server.get('status', {}).get('finished') is True
      and server.get('overall_failed') is False and not server.get('failures')
      and claimed.get('native_menu_id') == opened.get('native_menu_id')
      and claimed.get('emerald_blocks_in_inventory') == opened.get('emerald_blocks') and claimed.get('emerald_blocks_remaining_in_chest') == 0
      and claimed.get('cursor_empty') is True and claimed.get('all_item_components_conserved') is True)

names = {'guide-chest-01-active-only-recipes.png', 'guide-chest-02-alternate-source.png', 'guide-chest-03-disabled-native-craft.png',
         'guide-chest-04-actual-loot.png', 'guide-chest-05-collected.png'}
captures = []
for row in probe.get('captures', []):
    name = row.get('file', '')
    path = current / name
    verified = bool(name) and Path(name).name == name and name.endswith('.png') and path.is_file()
    verified = verified and digest(path) == row.get('sha256') and path.stat().st_size == row.get('bytes')
    verified = verified and row.get('original_framebuffer_capture') is True and row.get('image_modified_after_capture') is False
    verified = verified and row.get('candidate_sha256') == pin.get('sha256') and row.get('production_commit') == pin.get('production_commit')
    verified = verified and row.get('harness_commit') == commit and row.get('actions_run') == run
    successful = verified and row.get('failure_evidence') is False and any(r.get('step') == row.get('scenario') and r.get('status') == 'passed' for r in results)
    captures.append({'path': 'packaged/' + name, 'original_verified': verified, 'successful': successful, **row})
check('five_original_current_captures', {r['file'] for r in captures} == names and len(captures) == 5 and all(r['successful'] for r in captures))
observations = probe.get('guide_chest', {}).get('observations', {})
recipe = observations.get('active-recipe', {})
guide = observations.get('alternate-guide', {})
check('compact_visible_recipe_excludes_only_the_disabled_rule', recipe.get('recipe_id') == target and recipe.get('selected_item') == target
      and recipe.get('disabled_catalog_recipe_absent') is True and 'iim_test:disabled_recipe' not in recipe.get('active_item_recipe_ids', [])
      and recipe.get('same_native_context') is True)
check('compact_visible_same_item_alternate_source', guide.get('selected_item') == target and guide.get('guide_query') == 'intersection'
      and guide.get('guide_visible') is True and guide.get('disabled_catalog_recipe_absent') is True and guide.get('same_native_context') is True
      and any(s.get('kind') == 'chest' and s.get('sourceId') == alternate for s in guide.get('visible_guide_sources', [])))
check('exact_previously_verified_compact_card_geometry', all(o.get('panel_bounds') == {'x': 41, 'y': 10, 'width': 252, 'height': 230}
      and o.get('gui_scale') == 3 and o.get('gui_width') == 334 and o.get('gui_height') == 250
      and o.get('iim_expanded') is True and o.get('iim_layout') == 'SEPARATE' for o in (recipe, guide)))
craft = observations.get('disabled-native-craft', {})
check('native_craft_result_agrees_with_server', craft.get('native_output') == 'minecraft:stone_button' and craft.get('native_output_count') == 1
      and craft.get('target_in_inventory') == 0 and craft.get('disabled_catalog_recipe_absent') is True)
actual = observations.get('actual-opened-chest', {})
collected = observations.get('ordinary-acquisition', {})
check('native_acquisition_agrees_with_server', actual.get('target_in_chest') == opened.get('emerald_blocks') and actual.get('target_in_inventory') == 0
      and collected.get('target_in_chest') == 0 and collected.get('target_in_inventory') == claimed.get('emerald_blocks_in_inventory')
      and actual.get('menu_id') == collected.get('menu_id') == opened.get('native_menu_id'))
commands = [r.get('command', []) for r in probe.get('input_log', [])]
check('ordinary_os_mouse_and_keyboard_input_recorded', any(c[-2:] == ['click', '3'] for c in commands)
      and any(c[-2:] == ['keydown', 'Shift_L'] for c in commands) and any(c[-2:] == ['click', '1'] for c in commands)
      and any(c[-1:] == ['Escape'] for c in commands) and probe.get('item_guide_click_regression'))
if reuse:
    original_steps = {s['name']: s.get('conclusion') for s in origin.get('job', {}).get('steps', [])}
    for step, name in (('inputs', 'Reuse exact inputs and the already green evidence'),
                       ('compile', 'Compile only the focused input probe'),
                       ('visual', 'Exercise only the selected input continuation')):
        check('hosted_original_' + step, original_steps.get(name) == 'success')
    check('original_failure_was_the_evidence_collector',
          original_steps.get('Consolidate current captures and unchanged earlier evidence') == 'failure')
else:
    for step in ('INPUTS', 'COMPILE', 'VISUAL'):
        check('hosted_' + step.lower(), os.environ.get('IIM_' + step + '_OUTCOME') == 'success')

passed = all(r['passed'] for r in checks) and not diagnostics
manifest = {'format': 1, 'batch_status': 'passed' if passed else 'failed_or_incomplete', 'verification_commit': commit,
    'actions_run': run, 'artifact_name': 'IIM-focus-evidence-' + collection_commit, 'candidate': pin,
    'evidence_collection_commit': collection_commit, 'evidence_collection_run': collection_run,
    'gameplay_reused_without_rerun': bool(reuse),
    'scope': focus.get('scope'), 'current_scenario_selection': 'guide-chest', 'validation_checks': checks,
    'current_original_captures': captures, 'collection_diagnostics': diagnostics,
    'reused_world': {'directory': prior_dir.name, 'actions_run': prior_run, 'candidate_sha256': prior.get('sha256'),
                     'same_exact_candidate': True, 'original_metadata_preserved': True, 'all_class_comparison': classes},
    'headless_checks_executed_this_run': False, 'recipe_fill_executed_this_run': False, 'protein_executed_this_run': False,
    'full_pack_verified': False, 'private_inputs_or_existing_player_data_used': False, 'third_party_jars_in_evidence': False,
    'fixture_scope': 'Unchanged synthetic resources plus a fresh seeded chest bound to an existing vanilla table; not a naturally generated structure or probability test'}
write(root / 'manifest.json', manifest)
write(candidate_dir / 'FOCUS_VERIFICATION.json', manifest | {'current_original_captures': [
    {'path': r['path'], 'scenario': r.get('scenario'), 'sha256': r.get('sha256')} for r in captures]})
(root / 'README.md').write_text(f"# IIM same-item Guide/chest acquisition\n\nStatus: {manifest['batch_status']}\n\nRun: {run}\n\n"
    f"Verification commit: {commit}\n\nEvidence collection run: {collection_run}\n\nEvidence collection commit: {collection_commit}\n\n"
    f"Exact candidate: {pin.get('filename')}\n\nSHA-256: {pin.get('sha256')}\n\n"
    "Current original rendered captures, native OS input and independent server results are in `packaged/`. "
    "The existing synthetic disabled recipe outputs emerald block; existing synthetic chest guard tables still output diamond. "
    "The same-item alternative uses the actual loaded vanilla Trial Chambers intersection chest table. "
    "Seed selection is bounded fixture setup; only normal native opening and collection count as acquisition evidence. "
    "The complete previously passing batch is preserved under its original identities in `reused-world-5659f319461a/`. "
    "If gameplay_reused_without_rerun is true, collection only rechecks the saved original artifacts: the original gameplay passed, "
    "then its collector stopped on a missing parenthesis. The corrected collector does not start Minecraft or replay any input. "
    "No headless suite, fill, Protein or broad UI/performance matrix ran here. No headless screenshot exists. "
    "This is not live-pack, naturally generated structure, probability, Storage-fill or viewer-removal clearance.\n")
print(json.dumps({'status': manifest['batch_status'], 'checks': checks, 'diagnostics': diagnostics}, indent=2))
if not passed:
    raise SystemExit(1)
