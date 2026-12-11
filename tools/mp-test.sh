#!/usr/bin/env bash
# P11 two-client test (Windows, Git Bash): a dedicated server (run-mp/) and two scripted clients (DevA, DevB).
# Results: run-mp-a/autocapture/results.txt and run-mp-b/autocapture/results.txt, screenshots in run-mp-*/screenshots.
# Needs run-mp/eula.txt (accepted by the project owner). Usage, from the project root:  bash tools/mp-test.sh
# With latency (P12): LATENCY_MS=120 bash tools/mp-test.sh  (clients join through tools/mp/latency_proxy.py on 25566)
set -u
cd "$(dirname "$0")/.."
LATENCY_MS=${LATENCY_MS:-0}
PORT_ARG=""; [ "$LATENCY_MS" -gt 0 ] && PORT_ARG="-PieMpPort=25566"
./gradlew --console=plain -q build createMpServerLaunchScript createMpClientALaunchScript createMpClientBLaunchScript $PORT_ARG || exit 1
mkdir -p run-mp
if ! grep -q "^eula=true" run-mp/eula.txt 2>/dev/null; then
  echo "run-mp/eula.txt must contain eula=true: accepting the Minecraft EULA is the project owner's decision"; exit 1
fi
cp tools/mp/server.properties tools/mp/ops.json run-mp/
rm -rf run-mp/world run-mp-a/autocapture run-mp-b/autocapture run-mp-a/screenshots run-mp-b/screenshots
mkdir -p run-mp-a run-mp-b
# Fresh clients would stop at the first-launch accessibility and multiplayer-warning screens instead of joining.
for d in run-mp-a run-mp-b; do
  printf 'onboardAccessibility:false
skipMultiplayerWarning:true
joinedFirstServer:true
pauseOnLostFocus:false
renderDistance:6
narrator:0
tutorialStep:none
soundCategory_master:0.0
' > "$d/options.txt"
done

launch() { local f; f=$(cygpath -w "$PWD/build/moddev/$1.cmd"); cmd.exe //c "$f" > "$2" 2>&1 & echo $!; }
winpid() { cat "/proc/$1/winpid" 2>/dev/null; }
killtree() { local w; w=$(winpid "$1"); [ -n "$w" ] && taskkill //F //T //PID "$w" > /dev/null 2>&1; }

SPID=$(launch runMpServer run-mp/test-server.log)
for i in $(seq 1 240); do grep -q "Done (" run-mp/test-server.log 2>/dev/null && break; sleep 1; done
if ! grep -q "Done (" run-mp/test-server.log; then echo "server did not start"; killtree "$SPID"; exit 1; fi

PPID_PROXY=""
if [ "$LATENCY_MS" -gt 0 ]; then
  python tools/mp/latency_proxy.py 25566 25565 "$LATENCY_MS" > run-mp/latency-proxy.log 2>&1 &
  PPID_PROXY=$!
  sleep 2
fi

APID=$(launch runMpClientA run-mp-a/test-client.log)
sleep 25
BPID=$(launch runMpClientB run-mp-b/test-client.log)
# Both clients quit by themselves when their script ends (or after 3 minutes without the other one).
for i in $(seq 1 600); do
  kill -0 "$APID" 2>/dev/null || kill -0 "$BPID" 2>/dev/null || break
  sleep 1
done
killtree "$APID"; killtree "$BPID"; killtree "$SPID"
[ -n "$PPID_PROXY" ] && kill "$PPID_PROXY" 2>/dev/null
echo "latency: ${LATENCY_MS} ms round trip"
echo "A:"; cat run-mp-a/autocapture/results.txt 2>/dev/null || echo "(no results)"
echo "B:"; cat run-mp-b/autocapture/results.txt 2>/dev/null || echo "(no results)"
