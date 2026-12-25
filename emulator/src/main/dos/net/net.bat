@echo off
rem NET 5 makes this computer number 5, with the address 192.168.1.5. NET alone takes the last number again.
set NETDIR=
if exist C:\NET\NE1000.COM set NETDIR=C:\NET\
if not exist %NETDIR%NE1000.COM goto where
rem The settings go to the hard disk, or else next to the programs
set MTCPCFG=%NETDIR%TCP.CFG
if "%NETDIR%"=="" if exist C:\FREEDOS\COMMAND.COM set MTCPCFG=C:\TCP.CFG
if "%1"=="" goto last
if "%MTCPCFG%"=="TCP.CFG" echo Without a hard disk the settings stay on this floppy, so use a copy of it: DISKCOPY
echo PACKETINT 0x60>%MTCPCFG%
echo IPADDR 192.168.1.%1>>%MTCPCFG%
echo NETMASK 255.255.255.0>>%MTCPCFG%
echo MTU 576>>%MTCPCFG%
if "%NETDIR%"=="" echo FTPSRV_PASSWORD_FILE FTPALL.TXT>>%MTCPCFG%
if not "%NETDIR%"=="" echo FTPSRV_PASSWORD_FILE C:\NET\FTPSHARE.TXT>>%MTCPCFG%
goto load
:last
if exist %MTCPCFG% goto load
echo Give this computer a number from 1 to 254 that no other one has, for example: NET 5
goto end
:where
echo Go to the drive with the Network floppy first, for example B:
goto end
:load
%NETDIR%NE1000 0x60 5 0x300
if errorlevel 1 echo Is there a network card in this computer, or is the network already running?
echo.
type %MTCPCFG%
:end
