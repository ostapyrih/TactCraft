@echo off
rem ROUTE 1.1 2.1 joins network 1 and network 2 through the two cards of this computer.
rem ROUTE alone does the same as last time. ROUTE ? explains more.
if "%1"=="?" goto help
set MTCPCFG=
call NET %1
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
:help
if exist C:\NET\ROUTER.COM C:\NET\ROUTER ?
if not exist C:\NET\ROUTER.COM ROUTER ?
goto end
:ready
%NETDIR%ROUTER %1 %2 %3 %4 %5 %6 %7 %8 %9
:end
