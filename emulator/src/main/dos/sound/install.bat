@echo off
if not exist BLINCHYK.TUN goto where
if not exist C:\FREEDOS\COMMAND.COM goto nodos
copy /Y *.COM C:\FREEDOS
if errorlevel 1 goto failed
if not exist C:\SOUND\NUL md C:\SOUND
copy /Y *.TUN C:\SOUND
copy /Y *.WAV C:\SOUND
copy /Y *.TXT C:\SOUND
if errorlevel 1 goto failed
echo The player is installed. The tunes are in C:\SOUND. Type PLAY there.
goto end
:where
echo Go to the drive with the sound floppy first, for example A:
goto end
:nodos
echo There is no FreeDOS on disk C:. Install it first.
goto end
:failed
echo The files could not be copied. Is disk C: full?
:end
