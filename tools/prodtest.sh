#!/usr/bin/env bash
# Smoke test of the RELEASE jar in a real install: bash tools/prodtest.sh <version-loader>   (e.g. 1.20.1-forge)
# The game is installed by the loader's own installer into _scratch/prod/<version-loader> (by hand, once: see
# docs/porting-notes.md "Release-jar smoke test"); this script builds the release jar, puts only it (plus Fabric API on
# Fabric) into that install's mods folder, copies the dev test world of the same version, and starts the game with the
# launcher's own class path and names, an offline user, quick play into the world. The test agent (src/testagent, args
# "hide,drive") keeps every GLFW window hidden, unfocused and off-screen and drives the steps through photo mode's classes:
# title screen / world, photo mode open, focus distance, one photo. Same lock, window guard and quiet end as bgtest.sh.
# Pass = "[pmprod] photo saved", the focus distance right, "[pmprod] video saved" (a 2 s export) and no mixin errors. Report: _scratch/prod/<version-loader>/report.txt
cd "$(dirname "$0")/.."
V="$1"; [ -n "$V" ] || { echo "usage: prodtest.sh <version-loader>"; exit 2; }
export JAVA_HOME="/e/Claude/shared-tools/jdk/jdk-25.0.5+8" GRADLE_USER_HOME="E:/Claude/Minecraft/.gradle-home" \
       TEMP="E:/Claude/Minecraft/_scratch" TMP="E:/Claude/Minecraft/_scratch"
PY=/e/Claude/shared-tools/python312/python.exe
P=/e/Claude/Minecraft/_scratch/prod/$V; G=$P/game
[ -d $P/versions ] || { echo "not installed: $P (run the loader's installer there first)"; exit 2; }
J21="C:/Program Files/Eclipse Adoptium/jdk-21.0.12.8-hotspot"; case $V in 1.18*|1.19*|1.20.[1-4]-*) J21=E:/Claude/shared-tools/jdk/jdk-17.0.21.1+2 ;; 26.*) J21=E:/Claude/shared-tools/jdk/jdk-25.0.5+8 ;; esac   # 26.x needs Java 25
JAVA="${PM_JAVA:-$J21}/bin/java.exe"
# the version the installer made: the one that inherits from the plain game (Fabric / Forge / NeoForge)
VID=$(cd $P/versions && for d in */; do d=${d%/}; grep -q '"inheritsFrom"' "$d/$d.json" 2>/dev/null && echo "$d"; done | head -1)
[ -n "$VID" ] || { echo "no loader version in $P/versions"; exit 2; }
# the release jar and the agent (with ASM inside: the agent must not depend on what the game puts on the class path)
# the agent is built by the Forge 1.20.1 project (Java 17 bytecode; Fabric builds have no agent task of their own)
./gradlew -q ":$V:build" ":1.20.1-forge:pmAgentJar" 2>&1 | grep -E 'error|FAILED' | head -5
JAR=$(ls versions/$V/build/libs/*.jar | grep -vE 'sources|dev|slim' | grep -F -- "-$(grep -m1 '^mod.version' stonecutter.properties.toml | sed 's/.*"\(.*\)".*/\1/')+" | head -1)
[ -f "$JAR" ] || { echo "no release jar in versions/$V/build/libs"; exit 2; }
ASM=$(find $GRADLE_USER_HOME/caches/modules-2/files-2.1/org.ow2.asm/asm/9.9.1 -name 'asm-9.9.1.jar' | head -1)
rm -rf $P/agent; mkdir -p $P/agent/x
# Fabric puts its own ASM on the class path and stops on a second copy ("duplicate ASM classes"): the agent uses
# that one there; Forge / NeoForge keep ASM on the module path, so the agent brings its own
case $V in *-fabric) ASM_IN=false;; *) ASM_IN=true;; esac
(cd $P/agent/x && { $ASM_IN && unzip -qo "$(cygpath -w $ASM)" -x 'META-INF/*' || true; } && unzip -qo "$(cygpath -w $OLDPWD/versions/1.20.1-forge/build/pmagent/pm-nodialogs.jar)" -x 'META-INF/*')
printf 'Premain-Class: com.itsthejimjam.photomode.testagent.NoDialogs\nCan-Redefine-Classes: true\n' > $P/agent/manifest.txt
"$JAVA_HOME/bin/jar" cfm "$(cygpath -w $P/agent/agent.jar)" "$(cygpath -w $P/agent/manifest.txt)" -C "$(cygpath -w $P/agent/x)" .
# the game folder: only our jar (+ Fabric API), the test world, quiet settings, no early window
mkdir -p $G/mods $G/config $G/saves; rm -f $G/mods/*.jar; rm -rf $G/screenshots "$G/saves/pmprod"; cp "$JAR" $G/mods/
case $V in *-fabric) FAPI=$(grep -A3 "^\[fabric.\"${V%-fabric}\"\]" stonecutter.properties.toml | grep -oE 'deps.fabric_api = "[^"]+"' | cut -d'"' -f2)
  F=$(find $GRADLE_USER_HOME/caches/modules-2/files-2.1/net.fabricmc.fabric-api/fabric-api/$FAPI -name "fabric-api-$FAPI.jar" | head -1)
  [ -f "$F" ] || { echo "Fabric API $FAPI not in the Gradle cache"; exit 2; }; cp "$F" $G/mods/
  # 1.18.2's file in the cache is an empty shell without its modules (players' download has them inside): add the modules
  if [ $(stat -c %s "$F") -lt 100000 ]; then
    find $GRADLE_USER_HOME/caches/modules-2/files-2.1/net.fabricmc.fabric-api/fabric-api/$FAPI -name '*.pom' | head -1 | xargs cat | tr -d ' \n\r' | grep -oE '<dependency>.*' |
      grep -oE '<artifactId>[^<]+</artifactId><version>[^<]+' | sed -E 's/<artifactId>([^<]+)<.*<version>(.*)/\1 \2/' | while read a ver; do
        m=$(find $GRADLE_USER_HOME/caches/modules-2/files-2.1/net.fabricmc.fabric-api/$a/$ver -name "$a-$ver.jar" 2>/dev/null | head -1)
        [ -f "$m" ] && cp "$m" $G/mods/ || echo "Fabric API module not in the cache: $a $ver"; done
  fi ;; esac
W=${PM_WORLD:-versions/$V/build/run/clientGameTest/saves/New World}; cp -r "$W" "$G/saves/pmprod" || { echo "no dev test world for $V"; exit 2; }
rm -f "$G/saves/pmprod/session.lock"
printf 'earlyWindowControl = false\nversionCheck = false\n' > $G/config/fml.toml   # Forge / NeoForge: their own early window off
printf 'soundCategory_master:0.0\nonboardAccessibility:false\npauseOnLostFocus:false\nfullscreen:false\nnarrator:0\njoinedFirstServer:true\nskipMultiplayerWarning:true\ntutorialStep:none\n' > $G/options.txt
rm -f $P/fetched.txt $P/rc.txt
ASSETS=$(cygpath -m $GRADLE_USER_HOME/caches/neoformruntime/assets)
MAIN=$($PY tools/prodlaunch.py "$(cygpath -m $P)" "$VID" "$(cygpath -m $G)" "$ASSETS" "$JAVA" "$(cygpath -m $P/agent/agent.jar)" \
  "hide,drive" "$(cygpath -m $P/args.txt)" --quickPlaySingleplayer pmprod) || exit 2
[ -f $P/fetched.txt ] && { echo "files fetched for the launch:"; cat $P/fetched.txt; }
# one game at a time (shared lock) and the window guard, as bgtest.sh
. tools/gamelock.sh; lock_game
GUARD=/e/Claude/Minecraft/_scratch/guard_$$; touch $GUARD; rm -f $GUARD.txt
powershell -NoProfile -ExecutionPolicy Bypass -File tools/window_guard.ps1 "$(cygpath -w $GUARD)" "$(cygpath -w $GUARD.txt)" > /dev/null 2>&1 &
trap 'rm -f $GUARD; unlock_game' EXIT
sleep 3
LOG=$P/game.log
(cd $G && timeout ${PM_TIMEOUT:-420} $PY -I -c "import subprocess,sys; r=subprocess.call(sys.argv[2:]); open(sys.argv[1],'w').write(str(r))" "$(cygpath -m $P/rc.txt)" "$JAVA" "@$(cygpath -w $P/args.txt)" > "$LOG" 2>&1) &   # Python reads Windows' own exit code (bash showed 127)
GP=$!; QUIET=
while kill -0 $GP 2>/dev/null; do
  sleep 2
  if [ $(( $(date +%s) - $(stat -c %Y "$LOG") )) -gt ${PM_QUIET:-90} ]; then QUIET=1; echo "no word for ${PM_QUIET:-90} s: ended"; kill $GP; break; fi
done
wait $GP; rc=$(cat $P/rc.txt 2>/dev/null || echo 124);
 [ -n "$QUIET" ] && rc=124
[ -f $GUARD.txt ] && { cat $GUARD.txt; rm -f $GUARD.txt; rc=99; }
# a timeout kills the shell, not java: end only the java of this run (its command line names this install's args file)
powershell -NoProfile -c "Get-CimInstance Win32_Process -Filter \"Name='java.exe'\" | ? { \$_.CommandLine -like '*prod*$V*args.txt*' } | % { Stop-Process -Id \$_.ProcessId -Force }" 2>/dev/null
{
  echo "release jar: $(basename "$JAR") ($(stat -c %s "$JAR") bytes); loader version $VID; main $MAIN; exit=$rc"
  grep -aE '\[pmprod\]|\[pmtest-agent\]' "$LOG" | cut -c1-200
  echo "mixin problems:"; grep -aiE 'mixin.*(error|fail|exception)|InvalidInjection|MixinApplyError|InjectionError' "$LOG" | grep -ai photomode | cut -c1-240 | head -10
  echo "crash / exception lines:"; grep -aE '^(java|net|com)\.[A-Za-z.]*(Exception|Error)|Exception in thread|---- Minecraft Crash Report' "$LOG" | cut -c1-200 | head -10
  ls $G/screenshots 2>/dev/null | sed 's/^/photo file: /'
} > $P/report.txt
cat $P/report.txt
# (some test worlds have the player standing before the camera, 6.40 away: "player"; look at the photo)
# the focus distance: within 5 % of where the + mark's ray meets the test world's floor
FOK=$(grep -a 'focus distance: held' "$LOG" | head -1 | sed -E 's/.*held ([0-9.]+).*the floor along the ray ([0-9.]+).*/\1 \2/' | awk '{h=$1+0; f=$2+0; print (h>0 && f>0 && (h-f)/f<0.05 && (f-h)/f<0.05) ? "ok" : (h>6.3 && h<6.5) ? "player" : "off"}')   # the line's start differs by loader
echo "focus: $FOK"
grep -q '\[pmprod\] photo saved' "$LOG" && grep -q '\[pmprod\] video saved' "$LOG" && [ $rc = 0 ] && [ "$FOK" != off ] && [ -n "$FOK" ] && echo "PASS" || echo "FAIL"
