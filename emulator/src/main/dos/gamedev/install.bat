@echo off
if not exist ASM65.COM goto where
if not exist C:\FREEDOS\COMMAND.COM goto nodos
copy /Y *.COM C:\FREEDOS
if errorlevel 1 goto failed
if not exist C:\GAMES\NUL md C:\GAMES
copy /Y BUILD.BAT C:\GAMES
copy /Y SHARE.BAT C:\GAMES
copy /Y *.BAS C:\GAMES
copy /Y *.SNG C:\GAMES
copy /Y *.ASM C:\GAMES
copy /Y *.TIL C:\GAMES
copy /Y *.INC C:\GAMES
copy /Y *.NES C:\GAMES
copy /Y *.TXT C:\GAMES
if errorlevel 1 goto failed
cls
echo Installed. Type C: and take out this floppy. Then
echo   CD \GAMES   and   GAME
echo   How it works: EDIT README.TXT and EDIT GBASIC.TXT
goto end
:where
echo Go to the drive with the game kit first, for example A:
goto end
:nodos
echo There is no FreeDOS on disk C:. Install it first.
goto end
:failed
echo The files could not be copied. Is disk C: full?
:end
