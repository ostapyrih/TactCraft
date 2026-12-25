; The part of a block device driver for DOS that does not depend on the hardware. Define UNITS and include it first.
; The hardware side has these routines, all with DS = CS:
;     setup   prints what it found. ES:DI = its line of FDCONFIG.SYS, from the name of the file on.
;             AL = number of drives, 0 when the driver is of no use
;     check   AL = 1 same medium, 0FFh another one, 0 unknown. Carry: AL = error
;     move    [count] sectors from [sector] on between drive [unit] and [buffer]; [writing] is 0 or 1.
;             Carry: AL = error. [count] = what was left then

cpu 8086
org 0

ERR_PROTECTED equ 0
ERR_UNIT      equ 1
ERR_NOT_READY equ 2
ERR_COMMAND   equ 3
ERR_DATA      equ 4
ERR_MEDIUM    equ 7
ERR_SECTOR    equ 8

    dd -1
    dw 0802h                ; removable media, 32-bit sector numbers
    dw strategy, interrupt
    db UNITS
    times 7 db 0

request     dd 0
unit        db 0
writing     db 0
sector      dd 0
count       dw 0
buffer      dd 0
bpbs        times UNITS dw bpb_space
label_text  db 'NO NAME    ', 0

strategy:
    mov [cs:request], bx
    mov [cs:request+2], es
    retf

interrupt:
    pushf
    push ax
    push bx
    push cx
    push dx
    push si
    push di
    push bp
    push ds
    push es
    cld
    push cs
    pop ds
    les bx, [request]
    mov al, [es:bx+1]
    mov [unit], al
    mov al, [es:bx+2]
    cmp al, 0
    je .init
    cmp al, 1
    je .check
    cmp al, 2
    je .bpb
    mov byte [writing], 0
    cmp al, 4
    je .move
    mov byte [writing], 1
    cmp al, 8
    je .move
    cmp al, 9
    je .move
    cmp al, 13              ; open, close; 15: is it removable? Yes
    je .done
    cmp al, 14
    je .done
    cmp al, 15
    je .done
    mov al, ERR_COMMAND
.fail:
    les bx, [request]
    mov ah, 81h
    mov [es:bx+3], ax
    jmp .leave
.done:
    les bx, [request]
    mov word [es:bx+3], 0100h
.leave:
    pop es
    pop ds
    pop bp
    pop di
    pop si
    pop dx
    pop cx
    pop bx
    pop ax
    popf
    retf

.init:
    les di, [es:bx+18]
    call setup
    les bx, [request]
    mov [es:bx+13], al
    mov word [es:bx+14], end_of_driver
    test al, al
    jnz .stays
    mov word [es:bx+14], 0  ; DOS takes all of the memory back
.stays:
    mov [es:bx+16], cs
    mov word [es:bx+18], bpbs
    mov [es:bx+20], cs
    jmp .done

.check:
    call check
    jc .fail
    les bx, [request]
    mov [es:bx+14], al
    mov word [es:bx+15], label_text
    mov [es:bx+17], cs
    jmp .done

.bpb:                       ; from the boot sector
    mov word [buffer], boot
    mov [buffer+2], cs
    mov word [sector], 0
    mov word [sector+2], 0
    mov word [count], 1
    mov byte [writing], 0
    call move
    jc .fail
    mov al, ERR_MEDIUM
    cmp word [boot+510], 0AA55h
    jne .fail
    cmp word [boot+11], 512
    jne .fail
    push cs
    pop es
    mov bl, [unit]          ; one for each drive
    xor bh, bh
    shl bx, 1
    push bx
    mov ax, 13
    mul bx
    add ax, bpb_space
    mov di, ax
    pop bx
    mov [bpbs+bx], di
    mov dx, di
    mov si, boot+11
    mov cx, 25
    rep movsb
    les bx, [request]
    mov [es:bx+18], dx
    mov [es:bx+20], cs
    jmp .done

.move:
    mov ax, [es:bx+14]
    mov [buffer], ax
    mov ax, [es:bx+16]
    mov [buffer+2], ax
    mov ax, [es:bx+18]
    mov [count], ax
    mov ax, [es:bx+20]
    xor dx, dx
    cmp ax, -1
    jne .short
    mov ax, [es:bx+26]
    mov dx, [es:bx+28]
.short:
    mov [sector], ax
    mov [sector+2], dx
    call move
    jnc .to_done
    les bx, [request]
    mov dx, [count]
    sub [es:bx+18], dx
    jmp .fail
.to_done:
    jmp .done

; ES:DI = the line. DL = the first number after the name of the file, or DEFAULT in DL when there is none.
find_number:
    mov cx, 120
.name:
    mov al, [es:di]
    cmp al, ' '
    jb .done
    inc di
    cmp al, ' '
    loopne .name
.digit:
    mov al, [es:di]
    inc di
    cmp al, ' '
    jb .done
    sub al, '0'
    cmp al, 9
    ja .digit
    mov dl, al
.done:
    ret

; What an unread medium looks like: DOS wants to know it at the start. It asks again before the first use.
bpb_space:
    dw 512
    db 2
    dw 1
    db 2
    dw 112, 1440
    db 0F9h
    dw 3, 9, 2
    dd 0, 0
    db 0
    times 26*UNITS-26 db 0
boot        times 512 db 0
