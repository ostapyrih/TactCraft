@echo off
if not exist SERVER.COM goto where
if not exist C:\FREEDOS\COMMAND.COM goto nodos
if not exist C:\NOVAK\NUL md C:\NOVAK
copy /Y SERVER.COM C:\NOVAK
if errorlevel 1 goto failed
copy /Y README.TXT C:\NOVAK
if not exist C:\NOVAK\SYS\NUL md C:\NOVAK\SYS
if not exist C:\NOVAK\SYS\WEB\NUL md C:\NOVAK\SYS\WEB
for %%f in (INDEX.HTM GUEST.HTM GUEST.FRM) do if not exist C:\NOVAK\SYS\WEB\%%f copy %%f C:\NOVAK\SYS\WEB
echo @C:\NOVAK\SERVER> C:\FREEDOS\SERVER.BAT
echo.
echo Ready. Take out this floppy and type SERVER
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
