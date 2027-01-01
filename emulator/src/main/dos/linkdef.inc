; Numbers of link.inc

PIECE       equ 300
HEADER      equ 16          ; AX.25
TYPE        equ HEADER
LINK        equ HEADER+1
SENDER      equ HEADER+2
SERIAL      equ HEADER+3
INDEX       equ HEADER+4
DATA        equ HEADER+5
FRAME_SIZE  equ DATA+PIECE+2
LONGEST     equ 1514
FEND        equ 0C0h
FESC        equ 0DBh
TFEND       equ 0DCh
TFESC       equ 0DDh

