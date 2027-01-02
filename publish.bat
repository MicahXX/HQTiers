@echo off
rem publish                        test run, builds everything and uploads nothing
rem publish upload                 uploads to CurseForge and Modrinth
rem publish upload modrinth        only one site
rem publish upload modrinth 26.3   only one version, "both" instead of a site works too
rem
rem The tokens go into .gradle\gradle.properties in your user folder:
rem curseforge_token=...
rem modrinth_token=...
setlocal EnableExtensions EnableDelayedExpansion
cd /d "%~dp0"

set "task=publishMods"
if /i "%~2"=="curseforge" set "task=publishCurseforge"
if /i "%~2"=="modrinth" set "task=publishModrinth"
if not "%~1"=="" if /i not "%~1"=="upload" goto usage
if not "%~2"=="" if /i not "%~2"=="both" if "%task%"=="publishMods" goto usage

rem every version has its own branch and folder
set "folders="
for /f "tokens=1,*" %%a in ('git worktree list --porcelain') do (
    if "%%a"=="worktree" set "folder=%%b"
    if "%%a"=="branch" (
        set "branch=%%b"
        set "branch=!branch:refs/heads/=!"
        echo !branch!| findstr /r "^[0-9]" >nul && set "newest=!folder!"
        echo !branch!| findstr /r "^[0-9]" >nul && if "%~3"=="" (set folders=!folders! "!folder!") else if "!branch!"=="%~3" set folders=!folders! "!folder!"
    )
)
if not defined folders (echo There is no folder for version %~3 & exit /b 1)

rem everything has to build before the first upload
for %%f in (%folders%) do call :run %%f || exit /b 1

if "%~1"=="" (
    echo.
    echo Everything built, nothing was uploaded. Run "publish upload" to upload it.
    exit /b 0
)

set "props=%USERPROFILE%\.gradle\gradle.properties"
if not "%task%"=="publishModrinth" findstr /r /b /c:"curseforge_token=." "%props%" >nul 2>&1 || (echo curseforge_token is missing in %props% & exit /b 1)
if not "%task%"=="publishCurseforge" findstr /r /b /c:"modrinth_token=." "%props%" >nul 2>&1 || (echo modrinth_token is missing in %props% & exit /b 1)
set "what=HQTiers"
if not "%~3"=="" set "what=HQTiers %~3"

echo.
type CHANGELOG.md
echo.
if not "%task%"=="publishCurseforge" curl -sfo nul https://api.modrinth.com/v2/project/scl || echo WARNING: SCL is not approved on Modrinth yet, HQTiers will not start for players who cannot get it. Use "publish upload curseforge" for now.
set "answer="
set /p "answer=Upload %what%? Only the newest Fabric file gets this changelog. Type yes: "
if /i not "!answer!"=="yes" (echo Nothing was uploaded. & exit /b 1)

for %%f in (%folders%) do call :run %%f -Pupload || (echo The upload stopped at %%f. All files listed as Uploaded are already online, add the missing ones by hand. & exit /b 1)
echo.
echo Done, everything is uploaded.
exit /b 0

:run
echo.
echo === %~1
pushd "%~1"
set "result=0"
set "changelog="
if "%~1"=="%newest%" set changelog="-Pchangelog_file=%~dp0CHANGELOG.md"
if not "%task%"=="publishModrinth" call .\gradlew.bat --console=plain -q :neoforge:publishCurseforge :fabric:publishCurseforge %changelog% %2 || set "result=1"
if "%result%"=="0" if not "%task%"=="publishCurseforge" call .\gradlew.bat --console=plain -q :neoforge:publishModrinth :fabric:publishModrinth %changelog% %2 || set "result=1"
popd
exit /b %result%

:usage
echo Use: publish, publish upload, publish upload modrinth or publish upload modrinth 26.3
exit /b 1
