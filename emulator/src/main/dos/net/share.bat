@echo off
rem Lets the other computers take files from here and leave some.
if not "%MTCPCFG%"=="" goto ready
echo Start the network first, for example: NET 5
goto end
:ready
if not "%NETDIR%"=="" if not exist C:\SHARE\NUL md C:\SHARE
%NETDIR%FTPSRV
:end
