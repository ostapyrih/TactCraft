@echo off
rem INSTALL CARD, INSTALL LINK 1 or both, one after the other. A driver gets its line in FDCONFIG.SYS only once.
if not exist DRVLINK.SYS goto where
if not exist C:\FREEDOS\COMMAND.COM goto nodos
if "%1"=="CARD" goto card
if "%1"=="card" goto card
if "%1"=="LINK" goto link
if "%1"=="link" goto link
if "%1"=="BATTERY" goto battery
if "%1"=="battery" goto battery
echo INSTALL CARD      in a computer with a memory card reader
echo INSTALL LINK      for a portable floppy drive, or the drives of another computer, at COM1
echo INSTALL LINK 2    the same at COM2
echo INSTALL BATTERY   the BATTERY command, for a palmtop from before version 0.13
echo.
echo To lend the drives of this computer you need no driver. Type DRVLINK
copy /Y DRVLINK.COM C:\FREEDOS
goto end
:card
if exist C:\FREEDOS\CARDDRV.SYS goto newcard
echo DEVICE=C:\FREEDOS\CARDDRV.SYS>> C:\FDCONFIG.SYS
:newcard
copy /Y CARDDRV.SYS C:\FREEDOS
if errorlevel 1 goto failed
goto ready
:link
set COM=%2
if "%2"=="" set COM=1
if exist C:\FREEDOS\DRVLINK.SYS goto newlink
echo DEVICE=C:\FREEDOS\DRVLINK.SYS %COM% >> C:\FDCONFIG.SYS
:newlink
set COM=
copy /Y DRVLINK.SYS C:\FREEDOS
if errorlevel 1 goto failed
copy /Y DRVLINK.COM C:\FREEDOS
if errorlevel 1 goto failed
goto ready
:battery
copy /Y BATTERY.COM C:\FREEDOS
if errorlevel 1 goto failed
echo.
echo Ready. Type BATTERY
goto end
:ready
echo.
echo Ready. Restart the computer with Ctrl+Alt+Del. The drive gets the next free letter, for example D:
goto end
:where
echo Go to the drive with the Drives floppy first, for example A:
goto end
:nodos
echo There is no FreeDOS on disk C:. Install it first.
goto end
:failed
echo The files could not be copied. Is disk C: full?
:end
