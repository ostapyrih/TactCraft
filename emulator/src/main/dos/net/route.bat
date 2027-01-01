@echo off
rem ROUTE 1.1 2.1 joins network 1 and network 2 through the two cards of this computer.
rem ROUTE LOAD CITY.CFG takes up to 256 networks from a file. ROUTE alone does the same as last time.
rem ROUTE ? explains more.
set NETDIR=
if exist C:\NET\ROUTER.COM set NETDIR=C:\NET\
if "%1"=="?" goto only
if "%1"=="CHECK" goto only
if "%1"=="check" goto only
if "%1"=="WAY" goto only
if "%1"=="way" goto only
rem Looks for mistakes first, and remembers everything
%NETDIR%ROUTER KEEP %1 %2 %3 %4 %5 %6 %7 %8 %9
if errorlevel 2 goto protected
if errorlevel 1 goto end
set MTCPCFG=
call %NETDIR%RTCARD.BAT
if "%MTCPCFG%"=="" goto end
%NETDIR%NETCARD 340
if errorlevel 3 goto ready
if errorlevel 2 goto wide
if errorlevel 1 goto none
%NETDIR%NE1000 0x61 2 0x340
goto ready
:wide
%NETDIR%NE2000 0x61 9 0x340
goto ready
:none
echo A router needs two network cards, and there is no second one in this computer.
goto end
:protected
echo The networks cannot be kept here. Install the Network floppy on disk C:, or use a copy of it.
goto end
:only
%NETDIR%ROUTER %1 %2
goto end
:ready
%NETDIR%ROUTER
:end
