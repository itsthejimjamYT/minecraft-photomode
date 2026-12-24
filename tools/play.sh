#!/usr/bin/env bash
# The RELEASE jar played as a player plays it: bash tools/play.sh <version-loader> [iris]
# A real install (_scratch/prod/<version-loader>, made by the loader's own installer) in a game folder of its own
# (<install>/play, kept between runs: worlds, settings), window hidden, no sound. The game stays open and takes real
# mouse / keyboard input and gives pictures of its window through tools/play.py (the agent's LivePlay on 127.0.0.1).
# The installs are the Modrinth app's (E:/Minecraft/meta: only read); PM_LOADER = another loader version than the one named here.
# PM_JAR = another jar; PM_MODS = a folder of more mods; PM_SIZE = window size (1920x1080); PM_SLOT=2 = the second lock.
# Ends when the game ends ("python tools/play.py quit"), after PM_TIMEOUT (3600 s), or when it is silent for good.
cd "$(dirname "$0")/.."
V="$1"; IRIS="$2"; [ -n "$V" ] || { echo "usage: play.sh <version-loader> [iris]"; exit 2; }
export JAVA_HOME="/e/Claude/shared-tools/jdk/jdk-25.0.5+8" GRADLE_USER_HOME="E:/Claude/Minecraft/.gradle-home" \
       TEMP="E:/Claude/Minecraft/_scratch" TMP="E:/Claude/Minecraft/_scratch"
PY=/e/Claude/shared-tools/python312/python.exe
P=/e/Claude/Minecraft/_scratch/prod/$V; G=$P/play; PORT=2559${PM_SLOT:-1}
case $V in   # the loader versions the mod is built against
  26.4-fabric) L=0.20.1;; *-fabric) L=0.19.5;;
  1.18.2-forge) L=40.3.12;; 1.19.2-forge) L=43.5.2;; 1.20.1-forge) L=47.4.29;; 1.21.4-forge) L=54.1.22;; 1.21.8-forge) L=58.1.26;; 1.21.10-forge) L=60.1.18;;
  1.21.11-forge) L=61.2.5;; 26.1.2-forge) L=64.1.7;; 26.2-forge) L=65.1.9;; 26.3-forge) L=66.1.12;; 26.4-forge) L=67.0.6;;
  1.20.4-neoforge) L=20.4.253;; 1.20.6-neoforge) L=20.6.144;; 1.21.1-neoforge) L=21.1.268;; 1.21.4-neoforge) L=21.4.161;; 1.21.8-neoforge) L=21.8.57;;
  1.21.10-neoforge) L=21.10.64;; 1.21.11-neoforge) L=21.11.48;; 26.1.2-neoforge) L=26.1.2.130;; 26.2-neoforge) L=26.2.0.95;; 26.3-neoforge) L=26.3.0.119;;
  26.4-neoforge) L=26.4.0.34-beta;; *) echo "unknown version $V"; exit 2;; esac
VID=${V%-*}-${PM_LOADER:-$L}; mkdir -p $P
[ -f /e/Minecraft/meta/versions/$VID/$VID.jar ] || { echo "not installed by the Modrinth app: $VID"; exit 2; }
J="C:/Program Files/Eclipse Adoptium/jdk-21.0.12.8-hotspot"; case $V in 1.18*|1.19*|1.20.[1-4]-*) J=E:/Claude/shared-tools/jdk/jdk-17.0.21.1+2 ;; 26.*) J=E:/Claude/shared-tools/jdk/jdk-25.0.5+8 ;; esac
JAVA="${PM_JAVA:-$J}/bin/java.exe"
[ -n "$PM_JAR" ] && B= || B=":$V:build"
./gradlew -q $B ":1.20.1-forge:pmAgentJar" 2>&1 | grep -E 'error|FAILED' | head -5
JAR=${PM_JAR:-$(ls versions/$V/build/libs/*.jar | grep -vE 'sources|dev|slim' | grep -F -- "-$(grep -m1 '^mod.version' stonecutter.properties.toml | sed 's/.*"\(.*\)".*/\1/')+" | head -1)}
[ -f "$JAR" ] || { echo "no release jar"; exit 2; }
bash tools/play_agent.sh $V
mkdir -p $G/mods $G/config $G/shaderpacks; rm -f $G/mods/*.jar; cp "$JAR" $G/mods/
if [[ $V = *-fabric ]]; then
  FAPI=$(grep -A3 "^\[fabric.\"${V%-fabric}\"\]" stonecutter.properties.toml | grep -oE 'deps.fabric_api = "[^"]+"' | cut -d'"' -f2)
  F=$(find $GRADLE_USER_HOME/caches/modules-2/files-2.1/net.fabricmc.fabric-api/fabric-api/$FAPI -name "fabric-api-$FAPI.jar" | head -1)
  [ -f "$F" ] || { echo "Fabric API $FAPI not in the Gradle cache"; exit 2; }; cp "$F" $G/mods/
fi
if [ "$IRIS" = iris ]; then
  I=/e/Claude/Minecraft/_scratch/pm_iris; M=$I/$V/mods; [ $V = 26.2-fabric ] && M=$I/mods; [ -d $M ] || { echo "no shader mods for $V"; exit 2; }
  cp $M/*.jar $G/mods/; cp -n $I/shaderpacks/*.zip $G/shaderpacks/
  printf 'enableShaders=true\nshaderPack=%s\n' "${PM_PACK:-$(cd $I/shaderpacks; ls ComplementaryUnbound*.zip | head -1)}" | tee $G/config/iris.properties > $G/config/oculus.properties
fi
[ -d "$PM_MODS" ] && cp "$PM_MODS"/*.jar $G/mods/
printf 'earlyWindowControl = false\nversionCheck = false\n' > $G/config/fml.toml
[ -f $G/options.txt ] || printf 'soundCategory_master:0.0\nonboardAccessibility:false\npauseOnLostFocus:false\nfullscreen:false\nnarrator:0\njoinedFirstServer:true\nskipMultiplayerWarning:true\ntutorialStep:none\nrenderDistance:10\nguiScale:3\n' > $G/options.txt
S=${PM_SIZE:-1920x1080}
MAIN=$($PY tools/playlaunch.py "$VID" "$(cygpath -m $G)" "$JAVA" "$(cygpath -m $P/agentl/agent.jar)" "hide,live=$PORT" \
  "$(cygpath -m $P/argsl.txt)" --width ${S%x*} --height ${S#*x}) || exit 2
. tools/gamelock.sh; lock_game
GUARD=/e/Claude/Minecraft/_scratch/guard_$$; touch $GUARD; rm -f $GUARD.txt
powershell -NoProfile -ExecutionPolicy Bypass -File tools/window_guard.ps1 "$(cygpath -w $GUARD)" "$(cygpath -w $GUARD.txt)" > /dev/null 2>&1 &
trap 'rm -f $GUARD; unlock_game' EXIT
sleep 3; echo "starting $VID with $(basename "$JAR") $IRIS on port $PORT"
(cd $G && timeout ${PM_TIMEOUT:-3600} "$JAVA" "@$(cygpath -w $P/argsl.txt)" > $P/play.log 2>&1); rc=$?
powershell -NoProfile -c "Get-CimInstance Win32_Process -Filter \"Name='java.exe'\" | ? { \$_.CommandLine -like '*prod*$V*argsl.txt*' } | % { Stop-Process -Id \$_.ProcessId -Force }" 2>/dev/null
echo "game ended: $rc"; [ -f $GUARD.txt ] && cat $GUARD.txt
grep -aiE 'mixin.*(error|fail|exception)|InvalidInjection|InjectionError' $P/play.log | grep -ai photomode | cut -c1-240 | head
ls $G/crash-reports 2>/dev/null | tail -3
