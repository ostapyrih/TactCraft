@echo off
if not exist DATEBOOK.COM goto where
if not exist C:\FREEDOS\COMMAND.COM goto nodos
copy /Y DATEBOOK.COM C:\FREEDOS
if errorlevel 1 goto failed
copy /Y PHONES.COM C:\FREEDOS
if errorlevel 1 goto failed
battery > NUL
if errorlevel 255 goto pc
copy /Y VIKNA.COM C:\FREEDOS
if errorlevel 1 goto failed
copy /Y NOTEPAD.COM C:\FREEDOS
if errorlevel 1 goto failed
copy /Y CALC.COM C:\FREEDOS
copy /Y CLOCK.COM C:\FREEDOS
copy /Y BATTERY.COM C:\FREEDOS
if errorlevel 1 goto failed
if exist C:\FREEDOS\VIKNA.AUT goto done
echo vikna>>C:\FDAUTO.BAT
echo This file says that FDAUTO.BAT starts Vikna.>C:\FREEDOS\VIKNA.AUT
:done
echo.
echo Pocket Vikna is installed and will start together with the palmtop.
echo Type VIKNA to open it now.
goto end
:pc
echo.
echo This is no palmtop, so Pocket Vikna stays on the card. The date book and the
echo phone book are on the desktop of your Vikna now.
goto end
:where
echo Go to the drive with the card first, for example A:
goto end
:nodos
echo There is no FreeDOS on disk C:. Install it first.
goto end
:failed
echo The programs could not be copied. Is disk C: full?
:end
