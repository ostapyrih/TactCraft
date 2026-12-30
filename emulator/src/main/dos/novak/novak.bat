@echo off
rem NOVAK starts the network card and drive F:, then asks who you are. NOVAK IVAN says it at once.
rem NOVAK . PROGRAM asks and then starts the program: Vikna and Otaman use it.
set NVDIR=C:\NOVAKDOS\
if not exist %NVDIR%NVX.COM set NVDIR=
if not exist %NVDIR%NVX.COM goto where
rem NETCARD says 3 when the packet driver of the Network floppy is there already
%NVDIR%NETCARD
if errorlevel 3 goto loaded
if errorlevel 2 goto wide
if errorlevel 1 goto none
%NVDIR%NE1000 0x60 5 0x300 >NUL
goto loaded
:wide
%NVDIR%NE2000 0x60 5 0x300 >NUL
:loaded
%NVDIR%NVX
if "%1"=="." %NVDIR%LOGIN
if not "%1"=="." %NVDIR%LOGIN %1
goto end
:none
echo There is no network card in this computer.
goto end
:where
echo Go to the drive with the Novak floppy first, for example A:
:end
set NVDIR=
if not "%2"=="" %2
