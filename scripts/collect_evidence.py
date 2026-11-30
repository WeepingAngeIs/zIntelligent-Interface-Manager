"""Collect existing hosted outputs without launching or repeating a test."""
from pathlib import Path
import hashlib
import json
import os
import shutil
import xml.etree.ElementTree as ET

if os.environ.get("GITHUB_ACTIONS") != "true":
    raise SystemExit("Evidence collection belongs to the authorized hosted workflow.")

root = Path("build/evidence")
headless = root / "headless"
headless.mkdir(parents=True, exist_ok=True)
for source, destination in (
    (Path("build/reports/tests"), headless / "junit-html"),
    (Path("build/test-results"), headless / "junit-xml"),
):
    if source.exists():
        shutil.copytree(source, destination, dirs_exist_ok=True)
for source, destination in (
    (Path("build/gametest-console.log"), headless / "gametest-console.log"),
    (Path("run-gametest/logs/latest.log"), headless / "gametest-latest.log"),
    (Path("run-visual-client/logs/latest.log"), root / "visual/client-latest.log"),
    (Path("run-visual-server/logs/latest.log"), root / "visual/server-latest.log"),
):
    if source.exists():
        destination.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(source, destination)
for source in Path("run-gametest").glob("*.xml"):
    shutil.copy2(source, headless / source.name)

sha = os.environ["GITHUB_SHA"]
run = f'{os.environ["GITHUB_SERVER_URL"]}/{os.environ["GITHUB_REPOSITORY"]}/actions/runs/{os.environ["GITHUB_RUN_ID"]}'
jars = []
for jar in sorted(Path("build/libs").glob("*.jar")):
    jars.append({"name": jar.name, "sha256": hashlib.sha256(jar.read_bytes()).hexdigest(), "bytes": jar.stat().st_size})
captures = [{"path": str(path.relative_to(root)), "sha256": hashlib.sha256(path.read_bytes()).hexdigest(),
             "bytes": path.stat().st_size} for path in sorted((root / "visual").rglob("*.png"))]
counts = {"tests": 0, "failures": 0, "errors": 0, "skipped": 0}
for result in Path("build/test-results/test").glob("TEST-*.xml"):
    suite = ET.parse(result).getroot()
    for key in counts:
        counts[key] += int(suite.attrib.get(key, 0))
outcomes = {key: os.environ.get(f"IIM_{key.upper()}_OUTCOME", "unknown")
            for key in ("compile", "headless", "visual", "packaging")}
manifest = {"commit": sha, "actions_run": run, "artifact_name": f"IIM-evidence-{sha}",
            "scope": "Headless Cobblemon integration fixture plus separate real Minecraft visual demo; not a full-pack client run.",
            "outcomes": outcomes, "junit": counts, "jars": jars, "original_captures": captures,
            "headless_screenshots": [],
            "not_verified": ["Full Cobblemon Unyielding client", "Actual Anya Storage/Storage Plus screens",
                             "Full-pack startup/rejoin/search performance", "Live/TEST server behavior"]}
(root / "manifest.json").write_text(json.dumps(manifest, indent=2) + "\n")
(root / "README.md").write_text(f"""# IIM consolidated test evidence

- Tested commit: `{sha}`
- Actions run: {run}
- Named artifact: `IIM-evidence-{sha}`
- Step outcomes: {json.dumps(outcomes)}

## Headless tests — no screenshots

`headless/` contains existing JUnit results and the real Minecraft GameTest server logs from this run.
The Cobblemon vitamin brew, inventory filling, loaded-source checks and original Pasture restriction
are headless checks. There is no screenshot of these headless tests. Their pass/fail result must be
read from the results and logs, not inferred from the separate visual captures.

## Separate actual Minecraft visual demo

`visual/` contains original framebuffer PNG captures, the scenario manifest produced by the
test-only client harness, renderer details, client lifecycle assertions, and client/server logs. These captures are produced
by a real Minecraft 1.21.1 client with NeoForge and IIM, using software OpenGL on the same free
hosted runner. It connects only to a temporary loopback server created for this workflow.

The visual fixture does not include the full Unyielding pack, Cobblemon or Storage Plus. Its
custom menu is explicitly a synthetic test fixture, not a Storage Plus screen. These captures
do not prove the headless vitamin test or full-pack visual compatibility. The separate
`lifecycle-evidence.json` records actual baseline datapack reload, resource reload and reconnect
assertions; these are log/result checks, without additional screenshots. The tested production
code is built from the commit above; the emitted JAR identity and each original PNG hash are
recorded in `manifest.json`. Images are not cropped, composited, redrawn or fabricated.

No existing world or player data is used. The isolated demo player is `IIMVisualDemo`; only
generated fixture state is captured. No live/TEST installation, paid runner, merge or release
is part of this workflow. Do not interpret a partial capture set from a failed run as a pass.
""")
print(f"IIM_EVIDENCE_COLLECTED: {len(captures)} original captures; {counts['tests']} JUnit tests; {run}")
