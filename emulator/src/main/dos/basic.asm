; BASIC for all computers of the mod, from the XT on.
;   BASIC              lines work at once, HELP shows how
;   BASIC GAME         runs GAME.BAS; words behind it are COMMAND$
;   BASIC /C GAME      makes GAME.COM, which needs no BASIC
; A program is translated line by line into a small code for a machine with a stack, which the first half of this file
; runs (basrun.inc). The second half is the translator (bascomp.inc). GAME.COM is the first half and the code of the game.
; Numbers are whole, 32 bits with a sign. Texts have up to 255 letters.
; Build with emulator/tools/build_dos.sh.

cpu 8086
org 100h

CODE_SIZE   equ 32768       ; most code of a program
TEXT_SIZE   equ 32768       ; all texts
SOURCE_SIZE equ 40960       ; longest program as it is written
TEMPS       equ 4096        ; of these for texts in formulas
SLOTS       equ 6144        ; variables, four bytes for a number
FILES       equ 5           ; one more than there are
FILE_BUFFER equ 128

start:
    jmp begin
packed      dw 0            ; size of the code behind the runner, 0 in BASIC itself

%include "basrun.inc"
%include "serial2.inc"
runtime_end:
%include "bascomp.inc"
section .bss
            resb 1024
stack_top:
