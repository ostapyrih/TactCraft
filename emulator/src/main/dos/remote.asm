; REMOTE: a terminal on a COM port shares the prompt of DOS. What programs write through DOS or the BIOS
; goes to its screen too, and its keys arrive as if somebody typed them here. Stays in memory.
;
; nasm -f bin -o REMOTE.COM remote.asm

    cpu 8086
    org 100h

BAUD_9600   equ 12
ESC         equ 27
PATIENCE    equ 3               ; ticks after which an ESC was just a key

    jmp start

; ---- Resident part ----

port        dw 3F8h
old_video   dd 0
old_timer   dd 0
state       db 0                ; 0 nothing, 1 after ESC, 2 inside a sequence
number      db 0
patience    db 0
signature   db 'TCREMOTE'

video:
    sti
    cmp ah, 0Eh
    je .letter
    cmp ah, 2
    je .move
    test ah, ah
    je .clear
    cmp ax, 0600h
    je .clear
.old:
    jmp far [cs:old_video]
.letter:
    call send
    jmp .old
.clear:
    push si
    mov si, clear_code
    call send_text
    pop si
    jmp .old
.move:
    push ds
    push ax
    xor ax, ax
    mov ds, ax
    cmp dx, [450h]
    pop ax
    pop ds
    je .old                     ; it is there already
    push ax
    push si
    mov si, begin_code
    call send_text
    mov al, dh
    call send_number
    mov al, ';'
    call send
    mov al, dl
    call send_number
    mov al, 'H'
    call send
    pop si
    pop ax
    jmp .old

clear_code  db ESC, '[2J', ESC, '[H', 0
begin_code  db ESC, '[', 0

; Sends the text at CS:SI. Changes SI.
send_text:
    push ax
.next:
    cs lodsb
    test al, al
    jz .done
    call send
    jmp .next
.done:
    pop ax
    ret

; Sends AL + 1 in decimal, up to 99. Changes AX.
send_number:
    inc al
    aam
    add ax, '00'
    push ax
    mov al, ah
    call send
    pop ax

; Sends AL when somebody is there. Keeps everything.
send:
    push ax
    push cx
    push dx
    mov ah, al
    mov dx, [cs:port]
    add dx, 6
    in al, dx
    test al, 20h                ; is the terminal on?
    jz .done
    dec dx
    xor cx, cx
.wait:
    in al, dx
    test al, 20h
    loopz .wait
    jz .done
    sub dx, 5
    mov al, ah
    out dx, al
.done:
    pop dx
    pop cx
    pop ax
    ret

timer:
    cmp byte [cs:state], 0
    je .old
    dec byte [cs:patience]
    jnz .old
    mov byte [cs:state], 0
    push ax
    mov ax, 011Bh
    call put
    pop ax
.old:
    jmp far [cs:old_timer]

serial:
    push ax
    push bx
    push dx
    push ds
    push cs
    pop ds
.next:
    mov dx, [port]
    add dx, 5
    in al, dx
    test al, 1
    jz .done
    sub dx, 5
    in al, dx
    call take
    jmp .next
.done:
    mov al, 20h
    out 20h, al
    pop ds
    pop dx
    pop bx
    pop ax
    iret

; A character in AL from the terminal. DS = CS.
take:
    cmp byte [state], 1
    je .second
    ja .inside
    cmp al, ESC
    je .escape
    cmp al, 127
    mov bx, 5300h
    je .key
    cmp al, 13
    mov bx, 1C0Dh
    je .key
    cmp al, 8
    mov bx, 0E08h
    je .key
    cmp al, 9
    mov bx, 0F09h
    je .key
    cmp al, 3
    mov bx, 2E03h
    je .key
    xor bx, bx
    mov bl, al
.key:
    mov ax, bx
    jmp put
.escape:
    mov byte [state], 1
    mov byte [number], 0
    mov byte [patience], PATIENCE
    ret
.second:
    mov byte [state], 2
    cmp al, '['
    je .return
    cmp al, 'O'
    je .return
    mov byte [state], 0
    push ax
    mov ax, 011Bh
    call put
    pop ax
    jmp take
.inside:
    cmp al, '9'
    ja .end
    sub al, '0'
    jb .return
    mov ah, [number]
    shl ah, 1
    add al, ah
    shl ah, 1
    shl ah, 1
    add al, ah                  ; ten times the old one
    mov [number], al
.return:
    ret
.end:
    mov byte [state], 0
    mov ah, [number]
    mov bx, letters
    cmp al, '~'
    jne .find
    mov al, ah
    mov bx, numbers
.find:
    cmp byte [bx], 0
    je .return
    cmp al, [bx]
    je .found
    inc bx
    inc bx
    jmp .find
.found:
    mov ah, [bx+1]
    xor al, al

; Puts the key AX into the buffer of the BIOS, unless that is full. Changes AX.
put:
    push bx
    push si
    push ds
    pushf
    cli
    xor bx, bx
    mov ds, bx
    mov bx, [41Ch]
    lea si, [bx+2]
    cmp si, 3Eh
    jb .inside
    mov si, 1Eh
.inside:
    cmp si, [41Ah]
    je .full
    mov [400h+bx], ax
    mov [41Ch], si
.full:
    popf
    pop ds
    pop si
    pop bx
    ret

; What the sequences end with, and the scan code.
letters     db 'A', 48h, 'B', 50h, 'C', 4Dh, 'D', 4Bh, 'H', 47h, 'F', 4Fh, 'P', 3Bh, 'Q', 3Ch, 'R', 3Dh, 'S', 3Eh, 0
numbers     db 2, 52h, 3, 53h, 5, 49h, 6, 51h, 15, 3Fh, 17, 40h, 18, 41h, 19, 42h, 20, 43h, 21, 44h, 0

resident_end:

; ---- Installation ----

start:
    mov si, 81h
    mov bl, '1'
.scan:
    lodsb
    cmp al, 13
    je .number
    cmp al, '1'
    jb .scan
    cmp al, '4'
    ja .scan
    mov bl, al
    jmp .scan
.number:
    mov [msg_port], bl
    sub bl, '1'
    mov [irq], bl
    xor bh, bh
    shl bx, 1
    push ds
    xor ax, ax
    mov ds, ax
    mov ax, [400h+bx]
    pop ds
    test ax, ax
    mov dx, msg_no_port
    jz .fail
    mov [port], ax

    push es
    mov ax, 3510h
    int 21h
    mov [old_video], bx
    mov [old_video+2], es
    mov di, signature
    mov si, signature
    mov cx, 8
    repe cmpsb                  ; is the owner of the vector this program?
    pop es
    mov dx, msg_twice
    je .fail
    push es
    mov ax, 351Ch
    int 21h
    mov [old_timer], bx
    mov [old_timer+2], es
    pop es

    mov dx, [port]
    add dx, 3
    mov al, 80h
    out dx, al
    sub dx, 3
    mov al, BAUD_9600
    out dx, al
    inc dx
    xor al, al
    out dx, al
    inc dx
    out dx, al                  ; no FIFO
    inc dx
    mov al, 3
    out dx, al                  ; 8N1
    inc dx
    mov al, 0Bh
    out dx, al                  ; here, ready, and interrupts may leave the card
    sub dx, 4
    in al, dx                   ; forget what was there

    mov ax, 250Ch               ; COM1 and COM3 have IRQ 4, the others IRQ 3
    mov cl, 0EFh
    test byte [irq], 1
    jz .vector
    dec ax
    mov cl, 0F7h
.vector:
    mov dx, serial
    int 21h
    cli
    in al, 21h
    and al, cl
    out 21h, al
    sti
    mov dx, [port]
    inc dx
    mov al, 1
    out dx, al                  ; tell about characters
    mov dx, timer
    mov ax, 251Ch
    int 21h
    mov dx, video
    mov ax, 2510h
    int 21h

    mov ax, [2Ch]               ; the environment is of no use any more
    mov es, ax
    mov ah, 49h
    int 21h
    mov dx, msg_on
    mov ah, 9
    int 21h
    mov dx, (resident_end - $$ + 100h + 15) / 16
    mov ax, 3100h
    int 21h
.fail:
    mov ah, 9
    int 21h
    mov ax, 4C01h
    int 21h

irq         db 0
msg_on      db 'A terminal on COM'
msg_port    db '1 shares this prompt now: 9600 baud, 8N1.', 13, 10
            db 'It stays so until the computer restarts.', 13, 10, '$'
msg_no_port db 'This computer has no such COM port. Usage: REMOTE COM1', 13, 10, '$'
msg_twice   db 'REMOTE is on already.', 13, 10, '$'
