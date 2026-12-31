@echo off
rem The programs go where DOS and Vikna find them. Settings that are there already stay.
if not exist COMM.COM goto where
if not exist C:\FREEDOS\COMMAND.COM goto nodos
set TO=C:\FREEDOS
copy /Y *.COM %TO%
if errorlevel 1 goto failed
echo.
echo Installed in %TO%. Type C: and take out this floppy. Then
echo   DOS:   type COMM
echo   Terminal on COM1: type REMOTE COM1, and both have the prompt
echo   Vikna: open the icon "Modem calls", which is VCOMM with windows
echo   Programs of an ender archive: REPO LIST, in Vikna the icon "GitHub"
goto end
:where
echo Go to the drive with the COMM floppy first, for example A:
goto end
:nodos
echo There is no FreeDOS on disk C:. Install it first.
goto end
:failed
echo The programs could not be copied. Is disk C: full?
:end
set TO=
