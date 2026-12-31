@echo off
if not exist TINYASM.EXE goto where
if not exist C:\FREEDOS\COMMAND.COM goto nodos
copy /Y *.COM C:\FREEDOS
if errorlevel 1 goto failed
copy /Y *.EXE C:\FREEDOS
if errorlevel 1 goto failed
copy /Y BUILD.BAT C:\FREEDOS
if not exist C:\BASIC\NUL md C:\BASIC
copy /Y *.BAS C:\BASIC
copy /Y BASIC.TXT C:\BASIC
if not exist C:\ASM\NUL md C:\ASM
copy /Y *.ASM C:\ASM
copy /Y *.INC C:\ASM
copy /Y *.TXT C:\ASM
if errorlevel 1 goto failed
cls
echo Installed. Type C: and take out this floppy. Then
echo   BASIC, the easy way:   CD \BASIC   and   BASIC SNAKE
echo   Assembler:             CD \ASM     and   BUILD HELLO
echo   How it works:          EDIT BASIC.TXT and EDIT README.TXT
goto end
:where
echo Go to the drive with the programming floppy first, for example A:
goto end
:nodos
echo There is no FreeDOS on disk C:. Install it first.
goto end
:failed
echo The files could not be copied. Is disk C: full?
:end
