#!/usr/bin/env bash
# bash tools/suite.sh <version-loader> [iris] <X ...>: test parts one after another ("full" = the main run, TAKE = PM_TAKE=1, TILT = the tilt-shift lens ...).
# Results in versions/<version-loader>/build/suite[_iris][_vulkan with PM_GFX=vulkan]/: sum.txt, r_X.txt (the test's lines), l_X.log, p_X/ (pictures).
cd "$(dirname "$0")/.."
V=$1; shift; IRIS=; [ "$1" = iris ] && { IRIS=iris; shift; }
O=versions/$V/build/suite${IRIS:+_iris}${PM_GFX:+_$PM_GFX}; mkdir -p "$O"; P=versions/$V/build/run/clientGameTest/pmtest
for x in "$@"; do
  T=240; [ $x = full ] && T=450; [ $x = TILT ] && T=480
  for try in 1 2; do
    rm -f "$O/l_$x.log"
    [ -d "$P" ] && find "$P" -maxdepth 1 -type f -delete
    ( [ $x = full ] || export PM_$x=1; PM_MC=$V PM_LOG="$PWD/$O/l_$x.log" PM_TIMEOUT=$T bash tools/bgtest.sh $IRIS ${IRIS:+"$PM_PACK"} ) > "$O/o_$x.txt" 2>&1
    grep -q 'exit=124' "$O/o_$x.txt" || break   # a hang when the world closes is Fabric's test framework: once more
  done
  grep -a '\[pmtest\]' "$O/l_$x.log" | sed 's/.*pmtest\] //' > "$O/r_$x.txt"
  rm -rf "$O/p_$x"; mkdir -p "$O/p_$x"; cp "$P"/*.* "$O/p_$x/" 2>/dev/null
  line="$x: $(grep -o 'exit=.*' "$O/o_$x.txt" | head -1) lines $(wc -l < "$O/r_$x.txt") pictures $(ls "$O/p_$x" | wc -l) $(grep -aE 'Caused by|AssertionError' "$O/l_$x.log" | grep -v Realms | head -2 | cut -c1-200)"
  touch "$O/sum.txt"; grep -v "^$x:" "$O/sum.txt" > "$O/sum.new"; echo "$line" >> "$O/sum.new"; mv "$O/sum.new" "$O/sum.txt"
done
cat "$O/sum.txt"
