@echo off
if not exist WORKGRP.COM goto where
if not exist C:\FREEDOS\COMMAND.COM goto nodos
copy /Y WORKGRP.COM C:\FREEDOS
if errorlevel 1 goto failed
echo Workgroups is installed. Its icon is on the desktop of Vikna.
if not exist C:\FREEDOS\VIKNA.COM echo Vikna itself is still missing. It is on a floppy of its own.
goto end
:where
echo Go to the drive with the Workgroups floppy first, for example A:
goto end
:nodos
echo There is no FreeDOS on disk C:. Install it first.
goto end
:failed
echo The program could not be copied. Is disk C: full?
:end
