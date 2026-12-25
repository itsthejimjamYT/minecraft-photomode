#!/usr/bin/env bash
# One version played from the title screen to the end by tools/tour.py: bash tools/tourrun.sh <version-loader> [iris]
# (the release jar in a real install, hidden; PM_SLOT, PM_JAR, PM_MODS as for play.sh; PM_PARTS = only these parts)
# Results: _scratch/tour/<version>[_iris]/{tour.txt, *.jpg}; the last line of tour.txt is the count of failures.
cd "$(dirname "$0")/.."
V=$1; I=$2; PY=/e/Claude/shared-tools/python312/python.exe; PORT=2559${PM_SLOT:-1}
O=E:/Claude/Minecraft/_scratch/tour/$V${I:+_$I}; mkdir -p "$O"; rm -f "$O"/*.jpg "$O"/tour.txt
case $V in 1.18*|1.19.2*) export PM_OLD_CREATE=1;; esac
PM_TIMEOUT=${PM_TIMEOUT:-1500} bash tools/play.sh $V $I > "$O/play.txt" 2>&1 & P=$!
until grep -q "^starting" "$O/play.txt"; do kill -0 $P 2>/dev/null || { cat "$O/play.txt"; exit 1; }; sleep 2; done
$PY - $PORT <<'PYEOF' || { echo "never answered"; kill $P; exit 1; }
import socket, sys, time
for _ in range(240):
    try:
        socket.create_connection(('127.0.0.1', int(sys.argv[1])), 2).close(); sys.exit(0)
    except OSError:
        time.sleep(1)
sys.exit(1)
PYEOF
$PY tools/tour.py -p $PORT "$O" ${PM_PARTS:-world strip time weather editor lights fly photo keys masks studio scene record replay export menus} > "$O/tour.txt" 2>&1
timeout 20 $PY tools/play.py -p $PORT quit; wait $P
echo "== $V $I: $(grep -c ^PASS "$O/tour.txt") pass, $(grep -c ^FAIL "$O/tour.txt") fail; $(grep '^game ended' "$O/play.txt")"; grep ^FAIL "$O/tour.txt"; sed -n '/^game ended/,$p' "$O/play.txt" | tail -n +2
grep -aE "ERROR|Exception" /e/Claude/Minecraft/_scratch/prod/$V/play.log | grep -ai "photomode" | sort | uniq -c | head -5
