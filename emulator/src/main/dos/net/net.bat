@echo off
rem NET 5 makes this computer number 5, with the address 192.168.1.5. NET AUTO asks a server for one.
rem NET alone does the same as last time. NET TEST looks where the network is broken. NET ? explains more.
set NETDIR=
if exist C:\NET\NE1000.COM set NETDIR=C:\NET\
if not exist %NETDIR%NE1000.COM goto where
rem The settings go to the hard disk, or else next to the programs
set MTCPCFG=%NETDIR%TCP.CFG
if "%NETDIR%"=="" if exist C:\FREEDOS\COMMAND.COM set MTCPCFG=C:\TCP.CFG
if "%1"=="" goto last
if "%1"=="TEST" goto test
if "%1"=="test" goto test
if "%1"=="TRACE" goto trace
if "%MTCPCFG%"=="TCP.CFG" echo Without a hard disk the settings stay on this floppy. Use a copy: DISKCOPY
if "%1"=="SET" goto set
%NETDIR%NETSET SET %1 %2 %3 %4 %5 %6 %7
if errorlevel 1 goto end
goto load
rem The shells use this one: it only remembers the number
:set
%NETDIR%NETSET SET %2 %3 %4 %5 %6 %7
goto end
:last
if exist %MTCPCFG% goto load
%NETDIR%NETSET SET AUTO
if errorlevel 1 goto end
goto load
:test
%NETDIR%NETSET TEST %2
goto end
:trace
%NETDIR%NETSET TRACE %2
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
rem Without a card a COM port may do: with a radio modem, or a cable to a computer with GATE
:none
%NETDIR%NETCOM
if errorlevel 1 goto end
goto loaded
:running
echo The network is running already.
:loaded
%NETDIR%NETSET START
if errorlevel 1 goto end
echo.
type %MTCPCFG%
:end
