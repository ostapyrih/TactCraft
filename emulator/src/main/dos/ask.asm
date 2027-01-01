; ASK: waits for the answer to a question of the FreeDOS setup. ERRORLEVEL is 0 for Enter, 1 for Esc, 2 for E.
; Keys from before the question do not count, so that nobody erases a disk by holding one.
; Build with emulator/tools/build_dos.sh.

cpu 8086
org 100h

    mov ah, 9
    mov dx, text
    int 21h
.old:
    mov ah, 1
    int 16h
    jz .wait
    xor ah, ah
    int 16h
    jmp .old
.wait:
    xor ah, ah
    int 16h
    mov bx, 'E'*256+2       ; what is shown, and the answer
    and al, 0DFh
    cmp al, 'E'
    je .done
    mov bx, '-'*256+1
    cmp al, 27&0DFh
    je .done
    mov bx, '+'*256
    cmp al, 13
    jne .wait
.done:
    mov dl, bh
    mov ah, 2
    int 21h
    mov dx, line
    mov ah, 9
    int 21h
    mov al, bl
    mov ah, 4Ch
    int 21h

text        db 'Your choice: $'
line        db 13, 10, '$'
