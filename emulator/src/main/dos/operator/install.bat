@echo off
rem The programs go where DOS and Vikna find them. Settings that are there already stay.
if not exist MSC.COM goto where
if not exist C:\FREEDOS\COMMAND.COM goto nodos
set TO=C:\FREEDOS
if exist C:\MSC\MSC.COM set TO=C:\MSC
copy /Y *.COM %TO%
if errorlevel 1 goto failed
copy /Y HLR.BAT %TO%
echo.
echo Installed in %TO%. Type C: and take out this floppy. Then
echo   DOS:   type MSC
echo   Vikna: open the icon "Mobile net", which is VMSC with windows
echo HLR opens the register of subscribers.
goto end
:where
echo Go to the drive with the Operator floppy first, for example A:
goto end
:nodos
echo There is no FreeDOS on disk C:. Install it first.
goto end
:failed
echo The programs could not be copied. Is disk C: full?
:end
set TO=
