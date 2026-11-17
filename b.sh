#!/bin/sh
# usage: ./b.sh <gradle tasks>  — runs build.cmd, prints only verdict lines
cd "$(dirname "$0")"
powershell.exe -NoProfile -Command "\$ErrorActionPreference='Continue'; cmd /c \".\build.cmd $* 2>&1\" | Out-File -Encoding utf8 .superpowers\build.log; exit \$LASTEXITCODE"
rc=$?
grep -aE "BUILD (SUCCESSFUL|FAILED)|^e: |error:|FAILED$|What went wrong|Could not (GET|resolve)|was not found|tests completed" -A2 .superpowers/build.log | grep -av "^--$" | cut -c1-300 | tail -${TAILN:-20}
echo "exit=$rc"
