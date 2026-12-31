@echo off
if "%1"=="" goto how
asm65 %1
goto end
:how
echo BUILD MY makes MY.NES from MY.ASM and MY.TIL. Then TRY MY plays it.
:end
