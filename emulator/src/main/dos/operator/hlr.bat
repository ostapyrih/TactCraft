@echo off
rem The subscriber register at a serial port, COM2 unless you say otherwise: HLR 1
if "%1"=="" goto second
term %1
goto end
:second
term 2
:end
