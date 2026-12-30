@echo off
rem CHAT waits for a call, CHAT 5 calls computer number 5, CHAT SHOP the one with that name.
if not "%MTCPCFG%"=="" goto ready
echo Start the network first, for example: NET 5
goto end
:ready
echo Alt+X ends the talk.
if "%1"=="" goto wait
%NETDIR%NETSET CHAT %1
goto end
:wait
echo Waiting for a call...
%NETDIR%NC -listen 2000 -echo -telnet_nl
:end
