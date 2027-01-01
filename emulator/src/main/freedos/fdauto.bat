@echo off
set PATH=A:\
echo.
echo FreeDOS setup for TactCraft computers
echo =====================================
echo.
vinfo /d C:
if errorlevel 15 goto partition
if errorlevel 5 goto format
:question
echo Hard disk C: is already formatted.
echo.
echo   Enter   install FreeDOS again. Your own files stay
echo   E       ERASE everything on it, then install FreeDOS
echo   Esc     stop
echo.
ask
if errorlevel 2 goto sure
if errorlevel 1 goto stopped
goto system
:sure
echo.
echo ALL FILES AND PROGRAMS on hard disk C: will be lost!
echo Press E again to erase them, or Enter to go back.
ask
if errorlevel 2 goto format
if errorlevel 1 goto stopped
echo.
goto question
:stopped
echo Stopped. Nothing was changed.
goto end

:partition
echo Step 1 of 3: hard disk C: has no partition for DOS. Creating one.
echo ALL DATA on the hard disk will be lost!
echo.
echo Press Ctrl+C to stop, or
pause
fdisk /auto 1
if errorlevel 1 goto failed
fdisk /mbr 1
fdisk /activate:1 1
echo.
echo The computer must restart now. Leave the floppy in the drive.
pause
fdapm warmboot
goto failed

:format
echo.
echo Step 2 of 3: formatting hard disk C:
format C: /V:FREEDOS /Q /U /Z:seriously
if errorlevel 1 goto failed

:system
echo.
echo Step 3 of 3: copying FreeDOS
sys A: C: /BOTH
if errorlevel 1 goto failed
if not exist C:\FREEDOS\NUL mkdir C:\FREEDOS
copy /Y A:\*.EXE C:\FREEDOS
copy /Y A:\*.COM C:\FREEDOS
if exist C:\FREEDOS\ASK.COM del C:\FREEDOS\ASK.COM
copy /Y A:\FDISK.INI C:\FREEDOS
copy /Y A:\FDCONFIG.HD C:\FDCONFIG.SYS
copy /Y A:\FDAUTO.HD C:\FDAUTO.BAT
rem The new FDAUTO.BAT starts no shell. Their INSTALL looks at these files.
if exist C:\FREEDOS\*.AUT del C:\FREEDOS\*.AUT
copy /Y A:\FDDONE.HD C:\FREEDOS\FDDONE.BAT
if not exist C:\FREEDOS\COMMAND.COM goto failed
rem From here on nothing may read the floppy: the user is about to take it out.
C:\FREEDOS\FDDONE.BAT

:failed
echo.
echo Setup did not finish. Check the hard disk and try again.
:end
