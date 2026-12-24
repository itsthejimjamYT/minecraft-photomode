#!/usr/bin/env bash
# bash tools/suite.sh <version-loader> [iris] <X ...>: test parts one after another ("full" = the main run, TAKE = PM_TAKE=1, TILT = the tilt-shift lens ...).
# Results in versions/<version-loader>/build/suite[_iris][_vulkan with PM_GFX=vulkan]/: sum.txt, r_X.txt (the test's lines), l_X.log, p_X/ (pictures).
cd "$(dirname "$0")/.."
V=$1; shift; IRIS=; [ "$1" = iris ] && { IRIS=iris; shift; }
O=versions/$V/build/suite${IRIS:+_iris}${PM_GFX:+_$PM_GFX}; mkdir -p "$O"; P=versions/$V/build/run/clientGameTest/pmtest
for x in "$@"; do
  T=240; [ $x = full ] && T=450; [ $x = TILT ] && T=480; [ $x = STUTTER ] && T=600
  for try in 1 2; do
    rm -f "$O/l_$x.log"
    [ -d "$P" ] && find "$P" -maxdepth 1 -type f -delete
    # 1.18.2 only: vsync in the hidden test window waits ~80 ms a frame (12..13 fps on Fabric and Forge, 2026-12-18;
    # 1.19.2 and later are not held by it). The game saves vsync on again, so it is set off before every part.
    case $V in 1.18*) Q=versions/$V/build/run/clientGameTest/options.txt; mkdir -p "$(dirname "$Q")"
      if [ -f "$Q" ]; then sed -i 's/^enableVsync:true/enableVsync:false/' "$Q"; else printf 'enableVsync:false\nmaxFps:120\n' > "$Q"; fi;; esac
    ( [ $x = full ] || export PM_$x=1; PM_MC=$V PM_LOG="$PWD/$O/l_$x.log" PM_TIMEOUT=$T bash tools/bgtest.sh $IRIS ${IRIS:+"$PM_PACK"} ) > "$O/o_$x.txt" 2>&1
    grep -q 'exit=124' "$O/o_$x.txt" || break   # a hang when the world closes is Fabric's test framework: once more
  done
  grep -a '\[pmtest\]' "$O/l_$x.log" | sed 's/.*pmtest\] //' > "$O/r_$x.txt"
  rm -rf "$O/p_$x"; mkdir -p "$O/p_$x"; cp "$P"/*.* "$O/p_$x/" 2>/dev/null
  line="$x: $(grep -o 'exit=.*' "$O/o_$x.txt" | head -1) lines $(wc -l < "$O/r_$x.txt") pictures $(ls "$O/p_$x" | wc -l) $(grep -aE 'Caused by|AssertionError' "$O/l_$x.log" | grep -v Realms | head -2 | cut -c1-200)"
  # exit 0 only says nothing crashed: the numbers that must be right on every version (26.2's)
  R="$O/r_$x.txt"; bad=
  [ $x = FOCUS ] && { grep -q 'gold clicked: 4.17' "$R" && grep -q 'wall clicked: 25.80' "$R" || bad="$bad focus distances"; grep -q 'menu export: open true' "$R" || bad="$bad menu export"; }
  [ $x = TILT ] && { grep -q 'ALL MEASUREMENTS PASS' "$R" || bad="$bad tilt measurements"; }
  [ $x = TILT ] && [ -z "$IRIS" ] && { grep -q "tiles_plain_tiled: .*2x2 tiles" "$R" || bad="$bad tiled photo came out as one frame"; }
  [ $x = TYPE ] && { grep -q 'ALL TYPING PASSES' "$R" || bad="$bad typing"; }
  [ $x = EDGE ] && { grep -q 'ALL EDGES PASS' "$R" || bad="$bad light not even out to the edges"; }
  # (not under a shader pack: the row is hidden there)
  [ $x = AFFECT ] && [ -z "$IRIS" ] && { a=$(/e/Claude/toolchain/py-venv/Scripts/python.exe tools/check_affect.py "$O/p_$x" 2>&1 | tail -1); echo "$a" >> "$R"; line="$line ($a)"; case $a in *PASSES*) ;; *) bad="$bad LIGHTS row";; esac; }
  [ $x = GLOW ] && { grep -q 'STILL RUNNING' "$R" || bad="$bad the game went down with a glowing mob"; }
  [ $x = RELOAD ] && { grep -q 'ALL RELOADS PASS' "$R" || bad="$bad resource reload"; }
  [ $x = LEAVE ] && { grep -q 'ALL LEAVES PASS' "$R" || bad="$bad leaving a server"; }
  [ $x = REPLAY ] && grep -q 'file null' "$R" && bad="$bad no video file"
  case $x in HUNT*) grep -qE 'HUNT DONE|FUZZ DONE' "$R" || bad="$bad did not finish"; f=$(grep -cE 'FAIL|: BAD' "$R"); [ "$f" = 0 ] || bad="$bad $f checks failed";; esac
  # (our own test client ends with exit=0 also after a crash)
  grep -qaE 'Minecraft Crash Report|Unhandled game exception|Client tests failed|fatal error has been detected' "$O/l_$x.log" && bad="$bad the game crashed"
  grep -q "CAN'T APPLY" "$R" && bad="$bad something can't apply"
  line="$line${bad:+ WRONG:$bad}"
  touch "$O/sum.txt"; grep -v "^$x:" "$O/sum.txt" > "$O/sum.new"; echo "$line" >> "$O/sum.new"; mv "$O/sum.new" "$O/sum.txt"
  # exit=99: a window showed on the desktop (the guard closed it): nothing more runs until that is fixed
  if grep -q 'exit=99' "$O/o_$x.txt"; then
    echo "$x: exit=99, a window showed: the parts after it are not run"
    cat "$O/sum.txt"; exit 99
  fi
done
cat "$O/sum.txt"
