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
rem The NE1000 is for 8-bit slots and the NE2000 for 16-bit ones
%NETDIR%NETCARD
if errorlevel 3 goto running
if errorlevel 2 goto wide
if errorlevel 1 goto none
%NETDIR%NE1000 0x60 5 0x300
goto loaded
:wide
%NETDIR%NE2000 0x60 5 0x300
goto loaded
:none
echo There is no network card in this computer.
goto end
:running
echo The network is running already.
:loaded
echo.
type %MTCPCFG%
:end
