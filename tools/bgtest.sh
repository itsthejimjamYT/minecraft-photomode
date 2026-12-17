#!/usr/bin/env bash
# Background test run: off-screen, unfocused, silent dev client (see CLAUDE.md "Testing").
# Pictures and report.txt land in versions/<version>/build/run/clientGameTest/pmtest; log in _scratch.
cd "$(dirname "$0")/.."
export JAVA_HOME="/e/Claude/shared-tools/jdk/jdk-25.0.5+8" GRADLE_USER_HOME="E:/Claude/Minecraft/.gradle-home" \
       TEMP="E:/Claude/Minecraft/_scratch" TMP="E:/Claude/Minecraft/_scratch"
# "bash tools/bgtest.sh iris [pack.zip]" = the same run with Iris + Sodium and a shader pack (files from _scratch/pm_iris);
# without "iris" they are taken out of the run folder again.
LOG="${PM_LOG:-/e/Claude/Minecraft/_scratch/pm_gametest.log}"   # each work copy of the repo gives its own
# One game at a time on this PC, whichever work copy starts it: the others wait here.
LOCK=/e/Claude/Minecraft/_scratch/game.lock
until mkdir $LOCK 2>/dev/null; do
  [ -n "$(find $LOCK -maxdepth 0 -mmin +12 2>/dev/null)" ] && rmdir $LOCK 2>/dev/null   # left by a run that was killed
  sleep 5
done
GUARD=/e/Claude/Minecraft/_scratch/guard_$$; touch $GUARD; rm -f $GUARD.txt
powershell -NoProfile -ExecutionPolicy Bypass -File tools/window_guard.ps1 "$(cygpath -w $GUARD)" "$(cygpath -w $GUARD.txt)" > /dev/null 2>&1 &
trap 'rm -f $GUARD; rmdir $LOCK 2>/dev/null' EXIT
sleep 3   # the guard must be up before the game
V="${PM_MC:-26.2-fabric}"   # PM_MC=26.1.2-fabric: that version (stonecutter.properties.toml)
RUN=versions/$V/build/run/clientGameTest; SRC=/e/Claude/Minecraft/_scratch/pm_iris; [ "$V" = 26.2-fabric ] || SRC="$SRC/$V"; SRC=${PM_IRISDIR:-$SRC}
mkdir -p $RUN/mods $RUN/shaderpacks $RUN/config
rm -f $RUN/mods/iris-*.jar $RUN/mods/sodium-*.jar $RUN/mods/oculus-*.jar $RUN/mods/embeddium-*.jar; rm -rf $RUN/mods_srg
# Forge before 1.20.2 (ModDevGradle legacyforge): Oculus + Embeddium have SRG names; build.forge-legacy.gradle.kts remaps
# the jars in mods_srg onto the test run's classpath. Oculus reads config/oculus.properties.
MODS=$RUN/mods; grep -q "legacy(\"${V%-forge}\", \"forge\")" settings.gradle.kts && MODS=$RUN/mods_srg
if [ "$1" = iris ]; then
  PACK="${2:-ComplementaryUnbound_r5.9.3.zip}"
  mkdir -p $MODS; cp $SRC/mods/*.jar $MODS/; cp "/e/Claude/Minecraft/_scratch/pm_iris/shaderpacks/$PACK" $RUN/shaderpacks/
  printf 'enableShaders=true\nshaderPack=%s\ndisableUpdateMessage=true\n' "$PACK" > $RUN/config/iris.properties
  cp $RUN/config/iris.properties $RUN/config/oculus.properties
  echo "with Iris, pack $PACK"
fi
# PM_EMF=1: also Entity Model Features + Entity Texture Features + Not Enough Animations with the Fresh Animations
# packs (files from _scratch/pm_emf: copies of what James's profile runs), to test posing against them.
EMF=/e/Claude/Minecraft/_scratch/pm_emf
rm -f $RUN/mods/entity_*.jar $RUN/mods/notenoughanimations-*.jar
if [ -n "$PM_EMF" ]; then
  mkdir -p $RUN/resourcepacks
  cp $EMF/mods/*.jar $RUN/mods/; cp $EMF/resourcepacks/*.zip $RUN/resourcepacks/
  [ -f $RUN/options.txt ] || echo 'resourcePacks:[]' > $RUN/options.txt
  sed -i 's|^resourcePacks:.*|resourcePacks:["vanilla","fabric","file/FreshAnimations_v1.10.5.zip","file/FA+Player-v1.1.zip"]|' $RUN/options.txt
  echo "with Entity Model Features + Fresh Animations"
else
  [ -f $RUN/options.txt ] && sed -i 's|^resourcePacks:.*|resourcePacks:[]|' $RUN/options.txt
fi
# Which renderer the game uses (26.2 and later can choose; 26.4 takes Vulkan by itself): PM_GFX=vulkan or opengl (default).
case $V in 1.*|26.1*) ;; *)
  # a settings file without a version number counts as an old one, and the game then resets this choice
  [ -f $RUN/options.txt ] || { W=$(unzip -p $GRADLE_USER_HOME/caches/fabric-loom/${V%-*}/minecraft-merged.jar version.json | grep -oE '"world_version": *[0-9]+' | grep -oE '[0-9]+$')
    printf 'version:%s\npreferredGraphicsBackend:"default"\n' "$W" > $RUN/options.txt; }
  grep -q '^preferredGraphicsBackend:' $RUN/options.txt || echo 'preferredGraphicsBackend:"default"' >> $RUN/options.txt
  sed -i "s|^preferredGraphicsBackend:.*|preferredGraphicsBackend:\"${PM_GFX:-opengl}\"|" $RUN/options.txt
  # (Vulkan waits for the screen, and a hidden window gets there only a few times a second)
  grep -q '^enableVsync:' $RUN/options.txt || echo 'enableVsync:true' >> $RUN/options.txt
  VS=true; [ "$PM_GFX" = vulkan ] && VS=false
  sed -i "s|^enableVsync:.*|enableVsync:$VS|" $RUN/options.txt ;;
esac
# A game that hangs (mostly while its world closes) says nothing more: ended after 75 quiet seconds (PM_QUIET), so the
# others don't wait for the whole time limit. exit=124 either way.
timeout ${PM_TIMEOUT:-420} ./gradlew ":$V:runClientGameTest" --console=plain > "$LOG" 2>&1 &
GP=$!; QUIET=
while kill -0 $GP 2>/dev/null; do
  sleep 2
  if grep -qa '\[pmtest\]' "$LOG" 2>/dev/null && [ $(( $(date +%s) - $(stat -c %Y "$LOG") )) -gt ${PM_QUIET:-75} ]; then
    QUIET=1; echo "no word for ${PM_QUIET:-75} s: ended"; kill $GP; break
  fi
done
wait $GP; rc=$?; [ -n "$QUIET" ] && rc=124; [ -f $GUARD.txt ] && { cat $GUARD.txt; rm -f $GUARD.txt; rc=99; }; echo "exit=$rc"; [ $rc = 124 ] && echo "TIMED OUT: check for a hung java.exe (the test client) and end it"
grep -E "\[pmtest\]|\[Photomode\]|BUILD|ERROR" "$LOG" | cut -c1-260 | tail -60
