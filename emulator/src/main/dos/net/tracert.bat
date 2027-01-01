@echo off
rem TRACERT 10.3.7.5 shows every router on the way to that computer.
call NET TRACE %1
