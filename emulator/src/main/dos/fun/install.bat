@echo off
if not exist NOTEPAD.COM goto where
if not exist C:\FREEDOS\COMMAND.COM goto nodos
copy /Y *.COM C:\FREEDOS
if errorlevel 1 goto failed
echo The Entertainment Pack is installed. Its icons are on the desktop of Vikna.
if not exist C:\FREEDOS\VIKNA.COM echo Vikna itself is still missing. It is on a floppy of its own.
goto end
:where
echo Go to the drive with the Entertainment Pack first, for example A:
goto end
:nodos
echo There is no FreeDOS on disk C:. Install it first.
goto end
:failed
echo The programs could not be copied. Is disk C: full?
:end
