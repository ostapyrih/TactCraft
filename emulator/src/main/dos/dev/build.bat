@echo off
if "%1"=="" goto help
if not exist %1.asm goto missing
tinyasm -f bin %1.asm -o %1.com
if errorlevel 1 goto end
echo %1.com is ready. Type %1 to run it.
goto end
:missing
echo There is no %1.asm here.
goto end
:help
echo BUILD name    makes name.com from name.asm
:end
