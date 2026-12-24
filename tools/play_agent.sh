#!/usr/bin/env bash
# tools/play.sh's agent jar: bash tools/play_agent.sh <version-loader> (the agent classes are built by :1.20.1-forge:pmAgentJar)
cd "$(dirname "$0")/.."
A=/e/Claude/Minecraft/_scratch/prod/$1/agentl; O=$PWD; rm -rf $A/x; mkdir -p $A/x
# Fabric has its own ASM on the class path and stops on a second copy; elsewhere the agent brings one
case $1 in *-fabric) ;; *) (cd $A/x && unzip -qo "$(cygpath -w $(find /e/Claude/Minecraft/.gradle-home/caches/modules-2/files-2.1/org.ow2.asm/asm/9.9.1 -name 'asm-9.9.1.jar' | head -1))" -x 'META-INF/*') ;; esac
(cd $A/x && unzip -qo "$(cygpath -w $O/versions/1.20.1-forge/build/pmagent/pm-nodialogs.jar)" -x 'META-INF/*')
printf 'Premain-Class: com.itsthejimjam.photomode.testagent.NoDialogs\nCan-Redefine-Classes: true\n' > $A/manifest.txt
"/e/Claude/shared-tools/jdk/jdk-25.0.5+8/bin/jar" cfm "$(cygpath -w $A/agent.jar)" "$(cygpath -w $A/manifest.txt)" -C "$(cygpath -w $A/x)" .
