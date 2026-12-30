@echo off
if not exist NVX.COM goto where
if not exist C:\FREEDOS\COMMAND.COM goto nodos
if exist C:\NOVAKDOS\NVX.COM goto files
md C:\NOVAKDOS
echo LASTDRIVE=H>> C:\FDCONFIG.SYS
:files
copy /Y *.* C:\NOVAKDOS
if errorlevel 1 goto failed
copy /Y NOVAK.BAT C:\FREEDOS
for %%f in (LOGIN LOGOUT SETPASS WHOAMI SLIST USERLIST CAPTURE QUEUE MAIL TALK VMAIL VTALK) do copy /Y %%f.COM C:\FREEDOS
echo.
echo Ready. Take out this floppy and restart with Ctrl+Alt+Del. Then type NOVAK
goto end
:where
echo Go to the drive with the Novak floppy first, for example A:
goto end
:nodos
echo There is no FreeDOS on disk C:. Install it first.
goto end
:failed
echo The files could not be copied. Is disk C: full?
:end
