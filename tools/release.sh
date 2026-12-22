#!/usr/bin/env bash
# bash tools/release.sh: after tools/checkall.sh, puts every release jar into release/<version>/ and checks each one
# with tools/check_jar.py. Upload those files to CurseForge and to the GitHub release.
set -e
cd "$(dirname "$0")/.."
V=$(grep -m1 '^mod.version' stonecutter.properties.toml | sed 's/.*"\(.*\)".*/\1/')
OUT=release/$V; mkdir -p "$OUT"
PY=${PY:-/e/Claude/shared-tools/python312/python.exe}
n=0
for d in versions/*; do
	j=$(ls "$d"/build/libs/*.jar 2>/dev/null | grep -vE 'sources|-dev|slim' | grep -F -- "-$V+" | head -1)
	[ -z "$j" ] && { echo "missing: $d"; continue; }
	cp "$j" "$OUT/"
	"$PY" -I tools/check_jar.py "$OUT/$(basename "$j")" > /dev/null || echo "check failed: $(basename "$j")"
	n=$((n+1))
done
echo "$n jars in $OUT"
