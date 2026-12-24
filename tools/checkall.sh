cd "$(dirname "$0")/.."
export JAVA_HOME=/e/Claude/shared-tools/jdk/jdk-25.0.5+8 GRADLE_USER_HOME=E:/Claude/Minecraft/.gradle-home TEMP=E:/Claude/Minecraft/_scratch TMP=E:/Claude/Minecraft/_scratch
MV=$(grep -m1 '^mod.version' stonecutter.properties.toml | sed 's/.*"\(.*\)".*/\1/')
N=$(/e/Claude/shared-tools/python312/python.exe -I -c "
import re
for l in open('settings.gradle.kts',encoding='utf-8'):
    m=re.match(r'\s*(match|legacy)\((.*?)\)\s*$',l.split('//')[0].rstrip())
    if m:
        a=re.findall(r'\"([^\"]+)\"',m[2])
        for x in a[1:]: print(a[0]+'-'+x,end=' ')
")
t=; for n in $N; do t="$t :$n:assemble :$n:compileGametestJava"; done
./gradlew $t --continue --console=plain > /e/Claude/Minecraft/_scratch/buildall.log 2>&1; grep -aE "error:|^BUILD|FAILED" /e/Claude/Minecraft/_scratch/buildall.log | head
for n in $N; do r=$(/e/Claude/shared-tools/python312/python.exe tools/check_mixins.py $n 2>&1 | grep -aE "^!!|problems"); j=$(ls versions/$n/build/libs/*.jar | grep -vE "sources|-dev|slim" | grep -F -- "-$MV+" | head -1); [ -z "$j" ] && { echo "$n: NO RELEASE JAR"; continue; }; c=$(/e/Claude/shared-tools/python312/python.exe -I tools/check_jar.py $j 2>&1 | tail -1); echo "$(echo "$r" | tail -1) | jar:$c"; echo "$r" | grep '!!' | cut -c1-220; done
