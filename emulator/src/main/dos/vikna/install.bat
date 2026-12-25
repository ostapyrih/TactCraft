@echo off
if not exist VIKNA.COM goto where
if not exist C:\FREEDOS\COMMAND.COM goto nodos
copy /Y VIKNA.COM C:\FREEDOS
if errorlevel 1 goto failed
copy /Y MOUSE.COM C:\FREEDOS
if errorlevel 1 goto failed
if "%1"=="auto" goto auto
if "%1"=="AUTO" goto auto
goto done
:auto
if exist C:\FREEDOS\VIKNA.AUT goto done
echo mouse>>C:\FDAUTO.BAT
echo vikna>>C:\FDAUTO.BAT
echo This file says that FDAUTO.BAT starts Vikna.>C:\FREEDOS\VIKNA.AUT
echo Vikna will start together with the computer.
:done
echo Vikna is installed. Type VIKNA to open it, and MOUSE before it for a mouse.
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
