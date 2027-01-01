@echo off
rem INSTALL MANUAL leaves FDAUTO.BAT as it is
if not exist VIKNA.COM goto where
if not exist C:\FREEDOS\COMMAND.COM goto nodos
copy /Y VIKNA.COM C:\FREEDOS
if errorlevel 1 goto failed
copy /Y MOUSE.COM C:\FREEDOS
if errorlevel 1 goto failed
if "%1"=="manual" goto done
if "%1"=="MANUAL" goto done
if exist C:\FREEDOS\VIKNA.AUT goto done
echo mouse>>C:\FDAUTO.BAT
echo vikna>>C:\FDAUTO.BAT
echo This file says that FDAUTO.BAT starts Vikna.>C:\FREEDOS\VIKNA.AUT
echo Vikna is installed and will start together with the computer.
echo To open it now type MOUSE, if there is one, and then VIKNA.
goto edit
:done
echo Vikna is installed. Type VIKNA to open it, and MOUSE before it for a mouse.
:edit
if not exist C:\FREEDOS\EDIT.COM echo To open texts it needs EDIT.COM from the Office or Programming floppy.
goto end
:where
echo Go to the drive with the Vikna floppy first, for example A:
goto end
:nodos
echo There is no FreeDOS on disk C:. Install it first.
goto end
:failed
echo Vikna could not be copied. Is disk C: full?
:end
