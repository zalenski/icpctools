@echo off
java -cp "%~dp0lib\*" org.icpc.tools.photoimporter.PhotoWebServer %*
exit /b %errorlevel%
