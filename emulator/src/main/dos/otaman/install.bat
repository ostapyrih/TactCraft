@echo off
if not exist OC.COM goto where
if not exist C:\FREEDOS\COMMAND.COM goto nodos
copy /Y OC.COM C:\FREEDOS
if errorlevel 1 goto failed
if "%1"=="auto" goto auto
if "%1"=="AUTO" goto auto
goto done
:auto
if exist C:\FREEDOS\OC.AUT goto done
echo oc>>C:\FDAUTO.BAT
echo This file says that FDAUTO.BAT starts Otaman.>C:\FREEDOS\OC.AUT
echo Otaman will start together with the computer.
:done
echo Otaman is installed. Type OC to open it.
if not exist C:\FREEDOS\EDIT.COM echo F4 needs EDIT.COM from the Office or Programming floppy.
goto end
:where
echo Go to the drive with the Otaman floppy first, for example A:
goto end
:nodos
echo There is no FreeDOS on disk C:. Install it first.
goto end
:failed
echo Otaman could not be copied. Is disk C: full?
:end
