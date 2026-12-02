#!/usr/bin/env bash
set -euo pipefail
if [[ "${GITHUB_ACTIONS:-}" != "true" ]]; then
  echo 'The packaged IIM fixture is authorized only on GitHub Actions.' >&2
  exit 2
fi
if [[ "${IIM_PACKAGED_XVFB:-}" != "1" ]]; then
  exec xvfb-run -a -s '-screen 0 1600x1000x24 +extension GLX' env IIM_PACKAGED_XVFB=1 bash "$0"
fi

mkdir -p packaged-verification/run-server packaged-verification/run-client build/evidence/packaged
glxinfo -B > build/evidence/packaged/renderer.txt
cat > packaged-verification/run-server/eula.txt <<'EOF'
eula=true
EOF
cat > packaged-verification/run-server/server.properties <<'EOF'
server-ip=127.0.0.1
server-port=25565
online-mode=false
enforce-secure-profile=false
max-players=1
level-name=iim_packaged_disposable
level-type=minecraft:flat
level-seed=137
gamemode=creative
difficulty=peaceful
spawn-protection=0
view-distance=2
simulation-distance=2
enable-command-block=false
enable-rcon=false
motd=IIM isolated packaged verification
EOF
cat > packaged-verification/run-client/options.txt <<'EOF'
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

packaged_server_pid=''
cleanup_packaged_server() {
  if [[ -n "$packaged_server_pid" ]]; then
    kill -TERM -- "-${packaged_server_pid}" 2>/dev/null || true
    wait "$packaged_server_pid" 2>/dev/null || true
  fi
}
trap cleanup_packaged_server EXIT
packaged_run="$GITHUB_SERVER_URL/$GITHUB_REPOSITORY/actions/runs/$GITHUB_RUN_ID"
setsid gradle --no-daemon --console=plain -p packaged-verification \
  --project-cache-dir ../build/packaged-server-gradle-cache runPackagedServer \
  -PtestCommit="$GITHUB_SHA" -PtestRun="$packaged_run" -PpackagedGroups="${IIM_PACKAGED_GROUPS:-all}" \
  > build/evidence/packaged/server-console.log 2>&1 &
packaged_server_pid=$!
packaged_server_ready=false
for packaged_wait_tick in $(seq 1 360); do
  if [[ -f packaged-verification/run-server/logs/latest.log ]] && grep -Fq 'Done (' packaged-verification/run-server/logs/latest.log; then
    packaged_server_ready=true
    break
  fi
  if ! kill -0 "$packaged_server_pid" 2>/dev/null; then
    tail -n 100 build/evidence/packaged/server-console.log
    echo 'Packaged fixture server exited before readiness.' >&2
    exit 1
  fi
  sleep 1
done
if [[ "$packaged_server_ready" != true ]]; then
  tail -n 100 build/evidence/packaged/server-console.log
  echo 'Packaged fixture server did not become ready within 360 seconds.' >&2
  exit 1
fi

timeout --signal=TERM --kill-after=20s 1000s gradle --no-daemon --console=plain \
  -p packaged-verification runPackagedClient \
  -PtestCommit="$GITHUB_SHA" -PtestRun="$packaged_run" -PpackagedGroups="${IIM_PACKAGED_GROUPS:-all}" \
  | tee build/evidence/packaged/client-console.log
grep -F 'IIM_PACKAGED_VISUAL_PASS:' build/evidence/packaged/client-console.log
