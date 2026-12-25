@echo off
rem CHAT waits for a call, CHAT 5 calls computer number 5.
if not "%MTCPCFG%"=="" goto ready
echo Start the network first, for example: NET 5
goto end
:ready
echo Alt+X ends the talk.
if "%1"=="" goto wait
%NETDIR%NC -target 192.168.1.%1 2000 -echo -telnet_nl
goto end
:wait
echo Waiting for a call...
%NETDIR%NC -listen 2000 -echo -telnet_nl
:end
