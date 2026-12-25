@echo off
rem The programs go where DOS and Vikna find them. Settings that are there already stay.
if not exist PBX.COM goto where
if not exist C:\FREEDOS\COMMAND.COM goto nodos
set TO=C:\FREEDOS
copy /Y *.COM %TO%
if errorlevel 1 goto failed
echo.
echo Installed in %TO%. Type C: and take out this floppy. Then
echo   DOS:   type PBX
echo   Vikna: open the icon "Exchange", which is VPBX with windows
goto end
:where
echo Go to the drive with the PBX floppy first, for example A:
goto end
:nodos
echo There is no FreeDOS on disk C:. Install it first.
goto end
:failed
echo The programs could not be copied. Is disk C: full?
:end
set TO=
