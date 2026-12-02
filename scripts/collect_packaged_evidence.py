"""Preserve hosted evidence; only this candidate's complete current run can pass."""
from pathlib import Path, PurePosixPath
import hashlib
import json
import os
import re
import shutil

if os.environ.get('GITHUB_ACTIONS') != 'true':
    raise SystemExit('Evidence collection belongs to the authorized hosted workflow.')

root = Path('build/evidence')
current = root / 'packaged'
current.mkdir(parents=True, exist_ok=True)
commit = os.environ['GITHUB_SHA']
run = f"{os.environ['GITHUB_SERVER_URL']}/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{os.environ['GITHUB_RUN_ID']}"
group_scope = os.environ.get('IIM_PACKAGED_GROUPS', 'all')
required_groups = ('storage-normal', 'storage-compact', 'native-fill', 'item-guide', 'vitamin')
server_flags = {'storage-normal': 'storage', 'storage-compact': 'storage', 'native-fill': 'fill',
                'item-guide': 'sources', 'vitamin': 'brew'}
diagnostics = []
checks = []
# Only copy reports and original images from designated evidence folders, never
# runtime directories, worlds, dependency JARs, ZIPs or Gradle binary results.
evidence_suffixes = {'.json', '.png', '.log', '.txt', '.md', '.xml', '.html', '.css', '.js'}


def read_json(path, required=False):
    try:
        value = json.loads(path.read_text(encoding='utf-8'))
        if not isinstance(value, dict):
            raise ValueError('expected a JSON object')
        return value
    except (OSError, ValueError) as error:
        if required or path.exists():
            diagnostics.append({'path': str(path), 'error': str(error)})
        return {}


def write_json(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=2) + '\n', encoding='utf-8')


def object_value(value):
    return value if isinstance(value, dict) else {}


def list_value(value):
    return value if isinstance(value, list) else []


def objects(value):
    return [row for row in list_value(value) if isinstance(row, dict)]


def sha256(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def is_hash(value, length=64):
    return isinstance(value, str) and re.fullmatch(r'[0-9a-fA-F]{' + str(length) + r'}', value) is not None


def hash_matches(left, right):
    return is_hash(left) and is_hash(right) and left.lower() == right.lower()


def check(name, passed, detail):
    checks.append({'check': name, 'passed': bool(passed), 'detail': detail})
    return bool(passed)


def copy_evidence(source, destination):
    copied = 0
    if not source.is_dir() or source.is_symlink():
        return copied
    for path in sorted(source.rglob('*')):
        relative = path.relative_to(source)
        if (not path.is_file() or path.is_symlink() or path.suffix.lower() not in evidence_suffixes
                or any(part in {'world', 'worlds', 'mods', 'playerdata', 'region', 'entities', 'poi', 'binary'}
                       for part in relative.parts)
                or not path.resolve().is_relative_to(source.resolve())):
            continue
        target = destination / relative
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(path, target)
        copied += 1
    return copied


def copy_report(source, destination):
    if source.is_file() and not source.is_symlink():
        destination.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(source, destination)


def capture_index(directory, probe, role, expected_identity=None):
    """Keep original bytes, classify from probe metadata, verify each recorded hash."""
    metadata = {}
    problems = []
    for record in objects(probe.get('captures')):
        filename = record.get('file')
        if (not isinstance(filename, str) or not filename.endswith('.png') or '\\' in filename
                or PurePosixPath(filename).is_absolute() or '..' in PurePosixPath(filename).parts):
            problems.append('Capture metadata contains an invalid file path.')
            continue
        metadata.setdefault(filename, []).append(record)
    result_rows = objects(probe.get('scenario_results'))
    images = []
    observed = set()
    for path in sorted(directory.rglob('*.png')):
        if path.is_symlink() or not path.resolve().is_relative_to(directory.resolve()):
            problems.append(f'Excluded a capture outside its evidence directory: {path.name}')
            continue
        relative = path.relative_to(directory).as_posix()
        observed.add(relative)
        matches = metadata.get(relative, [])
        record = matches[0] if len(matches) == 1 else {}
        digest, size = sha256(path), path.stat().st_size
        hash_verified = bool(record) and hash_matches(record.get('sha256'), digest)
        bytes_verified = bool(record) and type(record.get('bytes')) is int and record['bytes'] == size
        scenario_rows = [row for row in result_rows if row.get('step') == record.get('scenario')]
        scenario_failed = any(row.get('status') in ('failed', 'not_executed') for row in scenario_rows)
        if record.get('failure_evidence') is True or scenario_failed:
            classification = 'failure_evidence'
        elif record.get('failure_evidence') is False and all(row.get('status') == 'passed' for row in scenario_rows):
            classification = 'successful_capture'
        else:
            classification = 'unclassified_capture'
        identity_verified = expected_identity is None or (
            record.get('production_commit') == expected_identity.get('production_commit')
            and record.get('candidate_jar') == expected_identity.get('filename')
            and hash_matches(record.get('candidate_sha256'), expected_identity.get('sha256'))
            and record.get('harness_commit') == commit and record.get('actions_run') == run)
        original_verified = record.get('original_framebuffer_capture') is True and record.get('image_modified_after_capture') is False
        verified_success = (classification == 'successful_capture' and hash_verified and bytes_verified
                            and identity_verified and original_verified)
        if not hash_verified or not bytes_verified:
            problems.append(f'{relative}: missing, duplicate or mismatched capture hash/byte metadata.')
        if expected_identity is not None and (not identity_verified or not original_verified or not scenario_rows):
            problems.append(f'{relative}: current capture lacks matching candidate/run/original/scenario evidence.')
            verified_success = False
        images.append({
            'path': path.relative_to(root).as_posix(), 'sha256': digest, 'bytes': size,
            'evidence_role': role, 'classification': classification,
            'hash_matches_probe_metadata': hash_verified, 'bytes_match_probe_metadata': bytes_verified,
            'identity_matches_current_candidate': identity_verified if expected_identity is not None else None,
            'verified_successful_capture': verified_success,
            'counts_toward_current_candidate': role == 'current_packaged' and verified_success,
            'scenario': record.get('scenario'), 'scenario_results': scenario_rows,
            'failure_evidence': record.get('failure_evidence'),
            'actions_run': record.get('actions_run', probe.get('actions_run')),
            'verification_commit': record.get('harness_commit', probe.get('harness_commit')),
            'production_commit': record.get('production_commit', probe.get('production_commit')),
            'candidate_sha256': record.get('candidate_sha256', probe.get('candidate_sha256')),
            'probe_metadata': record,
        })
    for filename in sorted(set(metadata) - observed):
        problems.append(f'{filename}: capture named by the probe is missing.')
    for filename, rows in metadata.items():
        if len(rows) != 1:
            problems.append(f'{filename}: duplicate capture metadata.')
    return images, problems


candidate_path = Path('packaged-verification/candidate.json')
candidate = read_json(candidate_path, required=True)
pin_fields = ('production_commit', 'filename', 'sha256', 'bytes', 'build_run_id', 'build_run_url',
              'jar_artifact', 'evidence_artifact')
candidate_name = candidate.get('filename')
safe_candidate_name = (isinstance(candidate_name, str) and Path(candidate_name).name == candidate_name
                       and '\\' not in candidate_name and candidate_name.endswith('.jar'))
pin_valid = check('candidate_pin', all(field in candidate for field in pin_fields)
                  and is_hash(candidate.get('production_commit'), 40) and is_hash(candidate.get('sha256'))
                  and safe_candidate_name and type(candidate.get('bytes')) is int and candidate['bytes'] > 0
                  and str(candidate.get('build_run_id', '')).isdigit()
                  and str(candidate.get('build_run_url', '')).endswith('/actions/runs/' + str(candidate.get('build_run_id'))),
                  'Read production identity and original build provenance from candidate.json; no fallback pin.')
copy_report(candidate_path, current / 'candidate-pin.json')
candidate_dir = Path('packaged-verification/inputs/candidate')
candidate_file = candidate_dir / candidate_name if safe_candidate_name else None
actual_candidate = {}
if candidate_file is not None and candidate_file.is_file() and not candidate_file.is_symlink():
    actual_candidate = {'filename': candidate_file.name, 'sha256': sha256(candidate_file), 'bytes': candidate_file.stat().st_size}
check('candidate_artifact_bytes', bool(actual_candidate)
      and hash_matches(actual_candidate.get('sha256'), candidate.get('sha256'))
      and actual_candidate.get('bytes') == candidate.get('bytes'), 'Hash and size of the actual downloaded candidate JAR.')
for filename, expected in (('COMMIT.txt', candidate.get('production_commit')), ('ACTIONS_RUN.txt', candidate.get('build_run_url'))):
    path = candidate_dir / filename
    observed = path.read_text(encoding='utf-8').strip() if path.is_file() else None
    check('candidate_artifact_' + filename, observed == expected and observed is not None, str(path))
for side in ('client', 'server'):
    copy_report(Path(f'packaged-verification/run-{side}/logs/latest.log'), current / f'{side}-latest.log')

# Source-build evidence stays separate from actual Storage/EMI integration.
source_input = Path('build/reused-original')
source_manifest = read_json(source_input / 'manifest.json', required=True)
production = candidate.get('production_commit', '')
source_directory = root / ('source-build-' + (production[:12] if is_hash(production, 40) else 'unknown'))
headless_count = copy_evidence(source_input / 'headless', source_directory / 'headless')
baseline_count = copy_evidence(source_input / 'visual', source_directory / 'baseline-visual')
copy_report(source_input / 'manifest.json', source_directory / 'original-manifest.json')
copy_report(source_input / 'README.md', source_directory / 'original-readme.md')
source_jar = next((row for row in objects(source_manifest.get('jars')) if row.get('name') == candidate_name), {})
check('source_build_identity', source_manifest.get('commit') == production
      and source_manifest.get('actions_run') == candidate.get('build_run_url')
      and source_manifest.get('artifact_name') == candidate.get('evidence_artifact')
      and hash_matches(source_jar.get('sha256'), candidate.get('sha256'))
      and source_jar.get('bytes') == candidate.get('bytes') and headless_count > 0,
      'The source-build manifest must identify this candidate and its actual headless evidence.')
baseline_metadata = {row.get('path'): row for row in objects(source_manifest.get('original_captures'))}
baseline_captures = []
for path in sorted((source_directory / 'baseline-visual').rglob('*.png')):
    original_path = 'visual/' + path.relative_to(source_directory / 'baseline-visual').as_posix()
    metadata = baseline_metadata.get(original_path, {})
    digest, size = sha256(path), path.stat().st_size
    baseline_captures.append({'path': path.relative_to(root).as_posix(), 'sha256': digest, 'bytes': size,
                             'evidence_role': 'source_build_baseline_visual', 'counts_toward_current_candidate': False,
                             'hash_matches_source_manifest': hash_matches(metadata.get('sha256'), digest),
                             'bytes_match_source_manifest': metadata.get('bytes') == size,
                             'source_metadata': metadata, 'actions_run': source_manifest.get('actions_run')})
gametest_passes = None
gametest_log = source_directory / 'headless/gametest-console.log'
if gametest_log.is_file():
    matches = re.findall(r'All (\d+) required tests passed', gametest_log.read_text(encoding='utf-8', errors='replace'))
    if matches:
        gametest_passes = int(matches[-1])
source_summary = {
    'directory': source_directory.relative_to(root).as_posix(), 'production_commit': source_manifest.get('commit'),
    'actions_run': source_manifest.get('actions_run'), 'artifact_name': source_manifest.get('artifact_name'),
    'outcomes': source_manifest.get('outcomes', {}), 'junit': source_manifest.get('junit'),
    'gametest_manifest': source_manifest.get('gametest'), 'required_gametests_passed_from_console': gametest_passes,
    'gametest_count_source': 'headless/gametest-console.log: All N required tests passed' if gametest_passes is not None else None,
    'headless_report_files': headless_count, 'headless_screenshots': [], 'rerun_by_collector': False,
    'baseline_visual_report_files': baseline_count, 'baseline_original_captures': baseline_captures,
    'counts_toward_current_packaged_groups': False,
    'scope': 'Source-build headless results and separate baseline visual demo; baseline images do not prove actual Storage compatibility.',
}

histories = []
for input_name, historical_commit, historical_run in (
    ('reused-packaged-original', '26d95ad1b013b9b77899e49c96c78f9f9ef4dbeb', '46809789741'),
    ('reused-input-failure', '87427d2fa6c9e7e329ddb38240365c609e0a88e9', '46811019464'),
):
    source = Path('build') / input_name
    destination = root / ('historical-packaged-' + historical_commit[:12])
    copied = copy_evidence(source / 'packaged', destination)
    copy_report(source / 'manifest.json', destination / 'original-collection-manifest.json')
    copy_report(source / 'README.md', destination / 'original-readme.md')
    historical_probe = read_json(destination / 'packaged-manifest.json', required=True)
    historical_server = read_json(destination / 'server-fixture.json', required=True)
    images, problems = capture_index(destination, historical_probe, 'historical_packaged')
    expected_run = f"{os.environ['GITHUB_SERVER_URL']}/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{historical_run}"
    historical_identity = historical_probe.get('harness_commit') == historical_commit and historical_probe.get('actions_run') == expected_run
    check('historical_evidence_' + historical_run, copied > 0 and historical_identity,
          'Preserve the original run identity. Its own failures or unclassified images never count as current coverage.')
    histories.append({
        'directory': destination.relative_to(root).as_posix(), 'verification_commit': historical_probe.get('harness_commit'),
        'actions_run': historical_probe.get('actions_run'), 'production_commit': historical_probe.get('production_commit'),
        'candidate_sha256': historical_probe.get('candidate_sha256'), 'probe_status': historical_probe.get('status', 'missing'),
        'scenario_selection': historical_probe.get('scenario_selection'), 'scenario_results': historical_probe.get('scenario_results', []),
        'failures': historical_probe.get('failures', []), 'server_status': historical_server.get('status', {}),
        'server_overall_failed': historical_server.get('overall_failed'), 'server_failures': historical_server.get('failures', []),
        'server_failure': historical_server.get('failure'), 'original_captures': images,
        'capture_integrity_problems': problems, 'counts_toward_current_candidate': False,
        'scope': 'Unchanged historical evidence, including partial results and failures; not proof for the repinned candidate.',
    })

probe = read_json(current / 'packaged-manifest.json', required=True)
server = read_json(current / 'server-fixture.json', required=True)
dependencies = read_json(current / 'dependency-manifest.json', required=True)
captures, capture_problems = capture_index(current, probe, 'current_packaged', candidate)
successful_captures = [row for row in captures if row['counts_toward_current_candidate']]
check('current_scope_all', group_scope == 'all' and probe.get('scenario_selection') == 'all'
      and server.get('required_scope') == 'all', 'Guide-only or inherited coverage cannot complete this candidate.')
check('current_probe_identity', probe.get('production_commit') == production and probe.get('harness_commit') == commit
      and probe.get('actions_run') == run and probe.get('candidate_jar') == candidate_name
      and hash_matches(probe.get('candidate_sha256'), candidate.get('sha256')),
      'The probe must identify the current candidate, verification commit and run.')
check('current_probe_complete', probe.get('status') == 'passed' and probe.get('failures') == []
      and probe.get('pending_scenarios') == [] and probe.get('expected_successful_captures') == 13,
      'The current probe must finish without failed or pending scenarios and require thirteen captures.')
check('current_capture_integrity', not capture_problems and len(successful_captures) == 13 and len(captures) == 13,
      {'required_successful_captures': 13, 'verified_successful_captures': len(successful_captures),
       'all_captures': len(captures), 'problems': capture_problems})

runtime_identities = {}
for side in ('client', 'server'):
    identity = read_json(current / f'runtime-identity-{side}.json', required=True)
    runtime_identities[side] = identity
    runtime_path = Path(str(identity.get('iim_jar', '')))
    code_source = str(identity.get('class_code_source', ''))
    check('runtime_identity_' + side, identity.get('side') == side
          and hash_matches(identity.get('sha256'), candidate.get('sha256'))
          and identity.get('production_commit') == production and identity.get('harness_commit') == commit
          and identity.get('actions_run') == run and identity.get('required_scope') == 'all'
          and identity.get('iim_source_output_loaded') is False
          and runtime_path.name == candidate_name and runtime_path.parent.name == 'mods'
          and isinstance(candidate_name, str) and candidate_name in code_source and '/build/classes/' not in code_source,
          'Common probe verifies the actually loaded owning JAR and IIM class origin on this side.')
runtime = object_value(probe.get('runtime'))
loaded_files = object_value(runtime.get('verified_mod_files'))
iim_runtime = object_value(loaded_files.get('iim'))
check('client_probe_runtime_identity', hash_matches(iim_runtime.get('sha256'), candidate.get('sha256'))
      and iim_runtime.get('bytes') == candidate.get('bytes')
      and Path(str(iim_runtime.get('path', ''))).name == candidate_name
      and runtime.get('iim_original_jar_loaded') is True and runtime.get('iim_class_resource_count') == 1
      and probe.get('unchanged_production_jar_verified') is True,
      'Independent rendered probe verifies the same packaged IIM JAR and a single IIM class resource.')
dependency_candidate = object_value(dependencies.get('candidate'))
check('dependency_manifest_candidate', dependencies.get('production_commit') == production
      and all(dependency_candidate.get(field) == candidate.get(field) for field in pin_fields),
      'The assembly manifest must record every candidate pin field from the actual input preparation.')
for mod_id in ('anyastorage', 'emi', 'jei', 'cobblemon'):
    pins = [row for row in objects(dependencies.get('dependencies'))
            if any(mod.get('mod_id') == mod_id for mod in objects(row.get('mods')))]
    pin = pins[0] if len(pins) == 1 else {}
    loaded = object_value(loaded_files.get(mod_id))
    check('runtime_dependency_' + mod_id, bool(pin)
          and hash_matches(pin.get('verified_sha256'), pin.get('sha256'))
          and hash_matches(loaded.get('sha256'), pin.get('verified_sha256'))
          and loaded.get('bytes') == pin.get('verified_bytes') == pin.get('bytes'),
          'The actual rendered fixture JAR must match its verified public dependency manifest.')

server_status = object_value(server.get('status'))
check('current_server_identity', server.get('production_commit') == production and server.get('harness_commit') == commit
      and server.get('actions_run') == run and hash_matches(server.get('iim_jar_sha256'), candidate.get('sha256')),
      'The authoritative fixture report must identify this candidate and current run.')
check('current_server_complete', server_status.get('stage') == 'finished' and server_status.get('finished') is True
      and server_status.get('failed') is False and server.get('overall_failed') is False and server.get('failures') == []
      and sorted(list_value(server.get('required_checks'))) == ['brew', 'fill', 'sources', 'storage'],
      'All current server assertions must finish without an aggregate failure.')
scenario_rows = objects(probe.get('scenario_results'))
coverage = []
for group in required_groups:
    rows = [row for row in scenario_rows if row.get('group') == group]
    flag = server_flags[group]
    passed = (bool(rows) and all(row.get('status') == 'passed' for row in rows)
              and group in list_value(probe.get('current_run_groups'))
              and server_status.get(flag) is True and object_value(server.get('tested_flags')).get(flag) is True
              and object_value(server.get('check_outcomes')).get(flag) == 'passed')
    check('current_group_' + group, passed, 'Fresh client scenario results plus the matching current server flag.')
    coverage.append({'group': group, 'passed': passed, 'reused': False,
                     'actions_run': probe.get('actions_run'), 'verification_commit': probe.get('harness_commit'),
                     'candidate_sha256': probe.get('candidate_sha256'), 'scenario_count': len(rows),
                     'server_flag': flag, 'scenario_results': rows})
outcomes = {key: os.environ.get(f'IIM_{key.upper()}_OUTCOME', 'unknown') for key in ('inputs', 'compile', 'visual')}
check('hosted_step_outcomes', all(value == 'success' for value in outcomes.values()), outcomes)
batch_passed = pin_valid and all(row['passed'] for row in checks)
manifest = {
    'format': 2, 'verification_commit': commit, 'actions_run': run,
    'artifact_name': f'IIM-packaged-evidence-{commit}', 'candidate_pin': candidate,
    'production_commit': production, 'production_jar': candidate_name,
    'production_jar_sha256': candidate.get('sha256'), 'production_jar_bytes': candidate.get('bytes'),
    'actual_downloaded_candidate': actual_candidate, 'original_build_run': candidate.get('build_run_url'),
    'scope': 'Current exact packaged candidate in the pinned real Storage/EMI/JEI/Cobblemon rendered fixture.',
    'full_unyielding_pack': False, 'step_outcomes': outcomes,
    'current_rendered_scope': group_scope, 'batch_status': 'passed' if batch_passed else 'incomplete_or_failed',
    'batch_coverage': coverage, 'validation_checks': checks, 'collection_diagnostics': diagnostics,
    'original_captures': captures, 'successful_current_original_captures': len(successful_captures),
    'runtime_identities': runtime_identities, 'source_build_evidence': source_summary,
    'historical_packaged_runs': histories, 'historical_evidence_counts_toward_current_candidate': False,
    'private_inputs_or_existing_player_data_used': False, 'third_party_dependency_jars_in_artifact': False,
}
write_json(root / 'manifest.json', manifest)
if candidate_dir.is_dir():
    write_json(candidate_dir / 'PACKAGED_VERIFICATION.json', {
        'candidate_pin': candidate, 'actual_downloaded_candidate': actual_candidate,
        'production_commit': production, 'production_jar': candidate_name,
        'production_jar_sha256': candidate.get('sha256'), 'production_jar_bytes': candidate.get('bytes'),
        'original_build_run': candidate.get('build_run_url'), 'original_build_run_id': candidate.get('build_run_id'),
        'original_jar_artifact': candidate.get('jar_artifact'), 'original_build_evidence_artifact': candidate.get('evidence_artifact'),
        'verification_commit': commit, 'verification_run': run, 'step_outcomes': outcomes,
        'batch_status': manifest['batch_status'], 'current_rendered_scope': group_scope,
        'batch_coverage': coverage, 'validation_checks': checks,
        'evidence_artifact': manifest['artifact_name'], 'historical_evidence_counts_toward_current_candidate': False,
        'note': 'COMMIT.txt and ACTIONS_RUN.txt identify the unchanged JAR build; this sidecar identifies its separate current packaged verification.',
    })
historical_lines = '\n'.join(
    f"- `{row['directory']}/`: {row.get('actions_run') or 'missing run identity'}; original probe status "
    f"`{row['probe_status']}`. Recorded failures: `{json.dumps(row['failures'], ensure_ascii=False)}`."
    for row in histories)
(root / 'README.md').write_text(f'''# IIM exact packaged-candidate evidence

Production commit: `{production}`

Candidate JAR: `{candidate_name}`

Candidate SHA-256: `{candidate.get('sha256')}`

Original build: {candidate.get('build_run_url')}

Current verification commit: `{commit}`

Current verification run: {run}

## Current candidate result

Batch result: **{manifest['batch_status']}**. Requested scope: **{group_scope}**.
Hosted step outcomes: `{json.dumps(outcomes)}`.

`packaged/` contains the current original framebuffer captures, native input log,
probe report, dependency assembly manifest and independent client/server runtime identities.
There are {len(successful_captures)} verified successful current captures out of thirteen required.
Only this run can satisfy the five groups: Storage normal, Storage compact, native crafting
fill, Item Guide, and actual Protein brewing. Success also requires all server flags, the
pinned candidate's actual JAR bytes, matching runtime hashes and a completed current probe.
A guide-only run, historical pass or image without matching capture metadata cannot supply
missing current coverage. `manifest.json` lists every validation and any failed condition.
All PNGs are original and unedited; failure captures remain explicitly classified.

## Source-build evidence, kept separate

`{source_summary['directory']}/headless/` preserves the original build's reports and logs.
JUnit counts come directly from its preserved manifest: `{json.dumps(source_summary['junit'])}`.
The required GameTest pass count parsed from its actual completion log is `{gametest_passes}`;
`None` means no matching completion was recorded. These headless checks have no screenshots.
`{source_summary['directory']}/baseline-visual/` preserves that build's separate baseline
Minecraft demo, with source-manifest hash checks. It does not show actual Storage and is
not counted toward the current packaged integration groups. No test is launched by collection.

## Historical runs, preserved without counting as current passes

{historical_lines}

Both directories preserve original PNG bytes, probe reports, logs, collection manifests and
failure reasons. Capture hashes are checked against their own probe metadata; an image
missing such metadata remains unclassified. A successful historical image can coexist
with a failed historical run; neither changes the new candidate's status.
`historical_packaged_runs` retains each original production hash, verification commit and
action run. Missing or inconsistent identities are reported as incomplete evidence.

This is a disposable public dependency fixture, not the complete Unyielding pack or a live/
Windows TEST installation. No existing world or private player data is used. Third-party
dependency JARs and runtime worlds are excluded from this evidence artifact. The separate
candidate artifact keeps its original build sidecars and adds `PACKAGED_VERIFICATION.json`
to identify this verification without relabeling the JAR's build provenance.
''', encoding='utf-8')
print(f'IIM_PACKAGED_EVIDENCE_COLLECTED: {len(successful_captures)}/13 verified current captures; {manifest["batch_status"]}; {run}')
if outcomes['visual'] == 'success' and not batch_passed:
    raise SystemExit('Rendered step returned success but current-candidate identity, coverage or preserved evidence is incomplete. See manifest.json validation_checks.')
