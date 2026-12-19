@echo off
set GRADLE_VERSION=8.11.1
if "%GRADLE_USER_HOME%"=="" set GRADLE_USER_HOME=%USERPROFILE%\.gradle
set DIST_DIR=%GRADLE_USER_HOME%\athletelab-gradle\gradle-%GRADLE_VERSION%
if not exist "%DIST_DIR%\bin\gradle.bat" (
  if not exist "%GRADLE_USER_HOME%\athletelab-gradle" mkdir "%GRADLE_USER_HOME%\athletelab-gradle"
  powershell -NoProfile -ExecutionPolicy Bypass -Command "$u='https://services.gradle.org/distributions/gradle-%GRADLE_VERSION%-bin.zip'; $z='%GRADLE_USER_HOME%\athletelab-gradle\gradle-%GRADLE_VERSION%-bin.zip'; Invoke-WebRequest $u -OutFile $z; Expand-Archive -Force $z '%GRADLE_USER_HOME%\athletelab-gradle'"
)
call "%DIST_DIR%\bin\gradle.bat" %*
