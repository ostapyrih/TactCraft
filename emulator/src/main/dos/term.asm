; TERM: talks to whatever is at a serial port. What you type goes out, what comes in is shown.
; Usage: TERM [port 1-4]    9600 baud, 8 data bits, no parity, 1 stop bit. Esc quits.
; Build with emulator/tools/build_dos.sh.

cpu 8086
org 100h

start:
    cld
    mov si, 81h
.argument:
    lodsb
    cmp al, ' '
    je .argument
    cmp al, 13
    je .first
    sub al, '1'
    cmp al, 4
    jb .port
    jmp usage
.first:
    xor al, al
.port:
    mov bl, al
    add al, '1'
    mov [msg_port], al
    call find_port
    jnc .found
    jmp missing
.found:
    call open_port          ; first, or what comes in at once would be lost
    mov dx, msg_hello
    call print

main:
    call receive
    jc .keyboard
    mov dl, al
    call show
    jmp main
.keyboard:
    mov ah, 1
    int 16h
    jnz .key
    hlt                     ; until something happens
    jmp main
.key:
    xor ah, ah
    int 16h
    cmp al, 27
    je quit
    test al, al
    jz main
    mov dl, al
    call send
    call show
    cmp dl, 13
    jne main
    mov dl, 10
    call send
    call show
    jmp main

quit:
    call close_port
    mov dx, msg_bye
    call print
    mov ax, 4C00h
    int 21h

usage:
    mov dx, msg_usage
    jmp fail
missing:
    mov dx, msg_missing
fail:
    call print
    mov ax, 4C01h
    int 21h

print:
    mov ah, 9
    int 21h
    ret

show:                       ; DL = character, kept
    mov al, dl
    mov ah, 0Eh
    mov bx, 7
    int 10h
    cmp dl, 8               ; rub out what was there
    jne .done
    mov ax, 0E20h
    int 10h
    mov ax, 0E08h
    int 10h
.done:
    ret

%include "serial.inc"

msg_hello   db 'TERM: connected to COM'
msg_port    db '1, 9600 8N1. Esc quits.', 13, 10, '$'
msg_bye     db 13, 10, '$'
msg_missing db 'This computer has no such port.', 13, 10, '$'
msg_usage   db 'TERM [1-4]: type to whatever is at COM1 to COM4', 13, 10, '$'
