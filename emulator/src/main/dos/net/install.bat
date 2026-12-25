@echo off
if not exist NE1000.COM goto where
if not exist C:\FREEDOS\COMMAND.COM goto nodos
if not exist C:\NET\NUL md C:\NET
copy /Y *.* C:\NET
if errorlevel 1 goto failed
copy /Y NET.BAT C:\FREEDOS
copy /Y SHARE.BAT C:\FREEDOS
copy /Y CHAT.BAT C:\FREEDOS
for %%f in (PING.EXE FTP.EXE GATE.COM PKTTOOL.EXE) do copy /Y %%f C:\FREEDOS
echo.
echo Ready. Take out this floppy, go to C: and type NET with a number, for example NET 5
goto end
:where
echo Go to the drive with the Network floppy first, for example A:
goto end
:nodos
echo There is no FreeDOS on disk C:. Install it first.
goto end
:failed
echo The files could not be copied. Is disk C: full?
:end
