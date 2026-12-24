; TERM: talks to whatever is at a serial port. What you type goes out, what comes in is shown.
; Usage: TERM [port 1-4]    9600 baud, 8 data bits, no parity, 1 stop bit. Esc quits.
; Build with emulator/tools/build_dos.sh.

cpu 8086
org 100h

BUFFER_SIZE equ 4096        ; a power of two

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
    xor bh, bh
    shl bx, 1
    push ds
    mov ax, 40h
    mov ds, ax
    mov dx, [bx]
    pop ds
    test dx, dx
    jnz .found
    jmp missing
.found:
    mov [base], dx
    mov byte [irq], 4       ; COM1 and COM3
    test bl, 2
    jz .irq
    mov byte [irq], 3
.irq:
    mov dx, msg_hello
    call print

    ; Take over the interrupt
    mov al, [irq]
    add al, 8
    mov ah, 35h
    int 21h
    mov [old], bx
    mov [old+2], es
    mov dx, handler
    mov ah, 25h
    int 21h
    mov dx, [base]
    add dx, 3
    mov al, 80h
    out dx, al
    sub dx, 3
    mov al, 12              ; 9600 baud
    out dx, al
    inc dx
    xor al, al
    out dx, al
    inc dx
    inc dx
    mov al, 3
    out dx, al
    dec dx
    dec dx
    mov al, 1               ; interrupt for every character
    out dx, al
    add dx, 3
    mov al, 0Bh             ; on, ready, interrupts connected
    out dx, al
    inc dx
    in al, dx               ; drop what was waiting
    sub dx, 5
    in al, dx
    mov cl, [irq]
    mov ah, 1
    shl ah, cl
    not ah
    cli
    in al, 21h
    mov [mask], al
    and al, ah
    out 21h, al
    sti

main:
    mov si, [head]
    cmp si, [tail]
    je .keyboard
    mov dl, [buffer+si]
    inc si
    and si, BUFFER_SIZE-1
    mov [head], si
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
    cli
    mov al, [mask]
    out 21h, al
    sti
    mov dx, [base]
    inc dx
    xor al, al
    out dx, al
    add dx, 3
    out dx, al
    push ds
    mov al, [irq]
    add al, 8
    lds dx, [old]
    mov ah, 25h
    int 21h
    pop ds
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

send:                       ; DL = character, kept
    push dx
    mov ah, dl
    mov dx, [base]
    add dx, 5
.wait:
    in al, dx
    test al, 20h
    jz .wait
    sub dx, 5
    mov al, ah
    out dx, al
    pop dx
    ret

handler:
    push ax
    push bx
    push dx
    push ds
    push cs
    pop ds
.next:
    mov dx, [base]
    inc dx
    inc dx
    in al, dx
    test al, 1
    jnz .done
    dec dx
    dec dx
    in al, dx
    mov bx, [tail]
    mov [buffer+bx], al
    inc bx
    and bx, BUFFER_SIZE-1
    cmp bx, [head]
    je .next                ; full: the character is lost
    mov [tail], bx
    jmp .next
.done:
    mov al, 20h
    out 20h, al
    pop ds
    pop dx
    pop bx
    pop ax
    iret

msg_hello   db 'TERM: connected to COM'
msg_port    db '1, 9600 8N1. Esc quits.', 13, 10, '$'
msg_bye     db 13, 10, '$'
msg_missing db 'This computer has no such port.', 13, 10, '$'
msg_usage   db 'TERM [1-4]: type to whatever is at COM1 to COM4', 13, 10, '$'

head        dw 0
tail        dw 0

section .bss
base        resw 1
old         resw 2
irq         resb 1
mask        resb 1
buffer      resb BUFFER_SIZE
