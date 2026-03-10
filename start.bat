@echo off
set "JAVA_TOOL_OPTIONS=-Djdk.net.unixdomain.tmpdir=C:\tmp"
call gradlew.bat run
pause
