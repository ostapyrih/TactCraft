@echo off
rem The programs go where DOS and Vikna find them. Settings that are there already stay.
if not exist BBS.COM goto where
if not exist C:\FREEDOS\COMMAND.COM goto nodos
set TO=C:\FREEDOS
if exist C:\BBS\BBS.COM set TO=C:\BBS
copy /Y *.COM %TO%
if errorlevel 1 goto failed
if not exist %TO%\BBS.TXT copy BBS.TXT %TO%
echo.
echo Installed in %TO%. Type C: and take out this floppy. Then
echo   DOS:   type BBS
echo   Vikna: open the icon "BBS", which is VBBS with windows
echo Your greeting is %TO%\BBS.TXT, files for callers go to %TO%\FILES
goto end
:where
echo Go to the drive with the BBS floppy first, for example A:
goto end
:nodos
echo There is no FreeDOS on disk C:. Install it first.
goto end
:failed
echo The programs could not be copied. Is disk C: full?
:end
set TO=
