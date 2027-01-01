@echo off
if not exist NE1000.COM goto where
if not exist C:\FREEDOS\COMMAND.COM goto nodos
if not exist C:\NET\NUL md C:\NET
copy /Y *.* C:\NET
if errorlevel 1 goto failed
copy /Y NET.BAT C:\FREEDOS
copy /Y SHARE.BAT C:\FREEDOS
copy /Y CHAT.BAT C:\FREEDOS
copy /Y ROUTE.BAT C:\FREEDOS
copy /Y TRACERT.BAT C:\FREEDOS
for %%f in (PING.EXE FTP.EXE GATE.COM NETCOM.COM MOZAIKA.COM VMOZAIKA.COM WEBSRV.COM) do copy /Y %%f C:\FREEDOS
if not exist C:\WEB\NUL md C:\WEB
if not exist C:\WEB\INDEX.HTM copy INDEX.HTM C:\WEB
echo.
echo Ready. Take out this floppy, go to C: and type NET with a number, for example NET 5
echo or NET AUTO when a server gives out the addresses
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
