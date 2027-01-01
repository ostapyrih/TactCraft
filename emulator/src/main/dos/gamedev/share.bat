@echo off
if "%1"=="" goto how
if not exist %1\NUL md %1
copy /Y %1.* %1
cd %1
if exist REPO.DAT goto again
repo login
if errorlevel 1 goto back
repo new %1 game
if errorlevel 1 goto back
:again
repo commit "%1"
:back
cd ..
goto end
:how
echo SHARE MY puts MY.* on GitHub, where ender archives show it to everyone.
:end
