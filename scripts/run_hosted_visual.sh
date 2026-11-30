#!/usr/bin/env bash
# This script is deliberately confined to a fresh hosted CI checkout.
set -euo pipefail
if [[ "${GITHUB_ACTIONS:-}" != "true" ]]; then
  echo 'The IIM visual fixture is authorized only on GitHub Actions.' >&2
  exit 2
fi
if [[ "${IIM_XVFB_ACTIVE:-}" != "1" ]]; then
  exec xvfb-run -a -s '-screen 0 1600x1000x24 +extension GLX' env IIM_XVFB_ACTIVE=1 bash "$0"
fi

mkdir -p run-visual-server run-visual-client build/evidence/visual
glxinfo -B > build/evidence/visual/renderer.txt
cat > run-visual-server/eula.txt <<'EOF'
eula=true
EOF
cat > run-visual-server/server.properties <<'EOF'
server-ip=127.0.0.1
server-port=25565
online-mode=false
enforce-secure-profile=false
max-players=1
level-name=iim_visual_world
level-type=minecraft:flat
level-seed=137
gamemode=creative
difficulty=peaceful
spawn-protection=0
view-distance=2
simulation-distance=2
enable-command-block=false
enable-rcon=false
motd=IIM isolated hosted visual fixture
EOF
cat > run-visual-client/options.txt <<'EOF'
version:3955
onboardAccessibility:false
fullscreen:false
guiScale:2
renderDistance:2
simulationDistance:2
maxFps:30
enableVsync:false
soundCategory_master:0.0
tutorialStep:none
showAutosaveIndicator:false
EOF

visual_server_pid=''
cleanup_visual_server() {
  if [[ -n "$visual_server_pid" ]]; then
    kill -TERM -- "-${visual_server_pid}" 2>/dev/null || true
    wait "$visual_server_pid" 2>/dev/null || true
  fi
}
trap cleanup_visual_server EXIT
# Keep the long-lived server task's project history separate from the client invocation.
setsid gradle --no-daemon --console=plain --project-cache-dir build/visual-server-gradle-cache runVisualServer \
  -PbuildId="${GITHUB_SHA:0:12}" > build/evidence/visual/server-console.log 2>&1 &
visual_server_pid=$!
visual_server_ready=false
for visual_wait_tick in $(seq 1 180); do
  if [[ -f run-visual-server/logs/latest.log ]] && grep -Fq 'Done (' run-visual-server/logs/latest.log; then
    visual_server_ready=true
    break
  fi
  if ! kill -0 "$visual_server_pid" 2>/dev/null; then
    tail -n 100 build/evidence/visual/server-console.log
    echo 'The isolated visual server exited before becoming ready.' >&2
    exit 1
  fi
  sleep 1
done
if [[ "$visual_server_ready" != true ]]; then
  tail -n 100 build/evidence/visual/server-console.log
  echo 'The isolated visual server did not become ready within 180 seconds.' >&2
  exit 1
fi

visual_candidate_jars=(build/libs/*.jar)
if [[ ${#visual_candidate_jars[@]} != 1 || ! -f "${visual_candidate_jars[0]}" ]]; then
  echo 'Expected one assembled production JAR for capture provenance.' >&2
  exit 1
fi
visual_candidate_jar="${visual_candidate_jars[0]}"
visual_candidate_hash="$(sha256sum "$visual_candidate_jar")"
visual_candidate_hash="${visual_candidate_hash%% *}"
timeout --signal=TERM --kill-after=15s 480s gradle --no-daemon --console=plain runVisualClient \
  -PbuildId="${GITHUB_SHA:0:12}" \
  -PtestCommit="$GITHUB_SHA" \
  -PtestRun="$GITHUB_SERVER_URL/$GITHUB_REPOSITORY/actions/runs/$GITHUB_RUN_ID" \
  -PtestJarName="${visual_candidate_jar##*/}" \
  -PtestJarSha256="$visual_candidate_hash" \
  | tee build/evidence/visual/client-console.log
grep -F 'IIM_VISUAL_CHECK_PASS:' build/evidence/visual/client-console.log
grep -F 'IIM_LIFECYCLE_CHECK_PASS:' build/evidence/visual/client-console.log
