@echo off
java -cp "%~dp0lib\*" org.icpc.tools.photoimporter.PhotoImporter %*
exit /b %errorlevel%
