; MOUSE: a driver for a mouse, with the usual services at INT 33h.
; Looks for a mouse at the round PS/2 port first, then for a Microsoft mouse at COM1 and COM2.
; Usage: MOUSE     It stays in memory. Best in FDAUTO.BAT.
;
; Its own cursor is for text screens only. Programs that draw pictures draw their own.
; Build with emulator/tools/build_dos.sh.

cpu 8086
org 100h

    jmp install

mark        db 'TCMOUSE1'
old_33      dd 0
port        dw 0            ; of the serial mouse, or 0
irq         db 0
count       db 0            ; bytes of a report that are there
report      db 0, 0, 0
hidden      db 1            ; the cursor shows when this is 0
drawn       db 0
busy        db 0
buttons     dw 0
x           dw 320
y           dw 100
min_x       dw 0
max_x       dw 639
min_y       dw 0
max_y       dw 199
moved_x     dw 0
moved_y     dw 0
half        dw 0            ; what is left of a step on a low screen
and_mask    dw 77FFh
xor_mask    dw 7700h
under       dw 0            ; the character under the cursor
under_at    dw 0
under_seg   dw 0
presses     times 6 dw 0    ; count, x, y for the left and the right button
releases    times 6 dw 0
handler     dd 0
handler_for dw 0

; ---- What the mouse says ----

serial_irq:
    push ax
    push bx
    push cx
    push dx
    push si
    push di
    push bp
    push ds
    push es
    push cs
    pop ds
    cld
    mov dx, [port]
    add dx, 5
.next:
    in al, dx
    test al, 1
    jz .empty
    sub dx, 5
    in al, dx
    add dx, 5
    push dx
    call serial_byte
    pop dx
    jmp .next
.empty:
    mov al, 20h
    out 20h, al
    pop es
    pop ds
    pop bp
    pop di
    pop si
    pop dx
    pop cx
    pop bx
    pop ax
    iret

serial_byte:                ; AL
    test al, 40h            ; the first of three
    jz .other
    mov byte [count], 0
.other:
    mov bl, [count]
    cmp bl, 3
    jae .done
    xor bh, bh
    mov [report+bx], al
    inc byte [count]
    cmp bl, 2
    jne .done
    mov al, [report]        ; 1 L R Y7 Y6 X7 X6
    mov ah, al
    mov cl, 6
    shl al, cl
    mov bl, [report+1]
    and bl, 3Fh
    or al, bl
    mov bl, ah
    cbw
    push ax                 ; to the right
    mov al, bl
    and al, 0Ch
    mov cl, 4
    shl al, cl
    mov ah, [report+2]
    and ah, 3Fh
    or al, ah
    cbw
    mov dx, ax              ; down
    xor ax, ax
    test bl, 20h
    jz .right
    or al, 1
.right:
    test bl, 10h
    jz .both
    or al, 2
.both:
    mov bx, ax
    pop ax
    jmp motion
.done:
    ret

ps2_handler:                ; the BIOS calls this with four words on the stack
    push bp
    mov bp, sp
    push ax
    push bx
    push cx
    push dx
    push si
    push di
    push ds
    push es
    push cs
    pop ds
    cld
    mov bx, [bp+12]         ; status
    mov ax, [bp+10]
    xor ah, ah
    test bl, 10h
    jz .x
    mov ah, 0FFh
.x:
    mov dx, [bp+8]
    xor dh, dh
    test bl, 20h
    jz .y
    mov dh, 0FFh
.y:
    neg dx
    and bx, 3
    push bp
    call motion
    pop bp
    pop es
    pop ds
    pop di
    pop si
    pop dx
    pop cx
    pop bx
    pop ax
    pop bp
    retf

motion:                     ; AX = right, DX = down, BX = buttons
    add [moved_x], ax
    add [moved_y], dx
    xor si, si              ; what has happened, for the handler of a program
    mov di, ax
    or di, dx
    jz .still
    or si, 1
.still:
    add ax, [x]
    cmp ax, [min_x]
    jge .x_low
    mov ax, [min_x]
.x_low:
    cmp ax, [max_x]
    jle .x_high
    mov ax, [max_x]
.x_high:
    push ax
    cmp word [max_y], 200   ; there a point is twice as high as wide
    jae .square
    add dx, [half]
    mov ax, dx
    and ax, 1
    mov [half], ax
    sar dx, 1
.square:
    add dx, [y]
    cmp dx, [min_y]
    jge .y_low
    mov dx, [min_y]
.y_low:
    cmp dx, [max_y]
    jle .y_high
    mov dx, [max_y]
.y_high:
    pop ax
    mov [x], ax
    mov [y], dx
    mov cx, bx
    xor cx, [buttons]
    mov [buttons], bx
    mov di, 0               ; the left button, then the right one
    mov ax, 1
.button:
    test cx, ax
    jz .same
    push di
    push si
    lea si, [presses+di]
    test bx, ax
    jnz .down
    lea si, [releases+di]
.down:
    inc word [si]
    mov di, [x]
    mov [si+2], di
    mov di, [y]
    mov [si+4], di
    pop si
    pop di
    push ax                 ; events: 2 and 4 for the left button, 8 and 16 for the right one
    mov ah, 2
    test di, di
    jz .left
    mov ah, 8
.left:
    test bl, al
    jnz .pressed
    shl ah, 1
.pressed:
    xchg al, ah
    xor ah, ah
    or si, ax
    pop ax
.same:
    add di, 6
    shl ax, 1
    cmp ax, 4
    jb .button
    test si, 1
    jz .shown
    cmp byte [busy], 0
    jne .shown
    call erase
    call draw
.shown:
    and si, [handler_for]
    jz .done
    mov ax, si
    mov bx, [buttons]
    mov cx, [x]
    mov dx, [y]
    mov si, [moved_x]
    mov di, [moved_y]
    call far [handler]
    push cs
    pop ds
.done:
    ret

; ---- The cursor on a text screen ----

draw:
    cmp byte [hidden], 0
    jne .done
    cmp byte [drawn], 0
    jne .done
    mov ax, 40h
    mov es, ax
    mov dx, 0B800h
    mov al, [es:49h]
    cmp al, 3
    jbe .text
    mov dx, 0B000h
    cmp al, 7
    jne .done
.text:
    mov ax, [y]
    mov cl, 3
    shr ax, cl
    push dx
    mul word [es:4Ah]
    pop dx
    mov di, [x]
    shr di, cl
    cmp word [es:4Ah], 40
    jne .wide
    shr di, 1
.wide:
    add di, ax
    shl di, 1
    add di, [es:4Eh]
    mov es, dx
    mov ax, [es:di]
    mov [under], ax
    mov [under_at], di
    mov [under_seg], es
    and ax, [and_mask]
    xor ax, [xor_mask]
    mov [es:di], ax
    mov byte [drawn], 1
.done:
    ret

erase:
    cmp byte [drawn], 0
    je draw.done
    mov byte [drawn], 0
    les di, [under_at]
    mov ax, [under]
    mov [es:di], ax
    ret

; ---- INT 33h ----

service:                    ; registers are at BP as they were pushed
    sti
    cld
    push es
    push ds
    push di
    push si
    push dx
    push cx
    push bx
    push ax
    push bp
    mov bp, sp
    push cs
    pop ds
    mov byte [busy], 1
    cmp ax, 24h
    ja .done
    mov bx, ax
    shl bx, 1
    call [functions+bx]
.done:
    mov byte [busy], 0
    pop bp
    pop ax
    pop bx
    pop cx
    pop dx
    pop si
    pop di
    pop ds
    pop es
    iret

R_AX        equ 2
R_BX        equ 4
R_CX        equ 6
R_DX        equ 8
R_SI        equ 10
R_DI        equ 12
R_ES        equ 16

functions   dw f_reset, f_show, f_hide, f_where, f_move, f_presses, f_releases, f_range_x, f_range_y, f_none
            dw f_text_cursor, f_motion, f_handler, f_none, f_none, f_none, f_none, f_none, f_none, f_none
            dw f_swap, f_none, f_none, f_none, f_none, f_none, f_none, f_none, f_none, f_none
            dw f_none, f_none, f_none, f_reset, f_none, f_none, f_version

f_reset:
    call f_hide
    mov byte [hidden], 1
    mov ax, 40h
    mov es, ax
    mov ax, 199             ; how high the screen is
    mov bl, [es:49h]
    cmp bl, 0Fh
    jb .high
    cmp bl, 13h
    jae .high
    mov ax, 349
    cmp bl, 11h
    jb .high
    mov ax, 479
.high:
    cli
    mov [max_y], ax
    shr ax, 1
    mov [y], ax
    mov word [max_x], 639
    mov word [x], 320
    xor ax, ax
    mov [min_x], ax
    mov [min_y], ax
    mov [moved_x], ax
    mov [moved_y], ax
    mov [handler_for], ax
    mov [half], ax
    push cs
    pop es
    mov di, presses
    mov cx, 12
    rep stosw
    mov word [and_mask], 77FFh
    mov word [xor_mask], 7700h
    sti
    mov word [bp+R_AX], 0FFFFh
    mov word [bp+R_BX], 2
f_none:
    ret

f_show:
    cmp byte [hidden], 0
    je .draw
    dec byte [hidden]
.draw:
    cli
    call draw
    sti
    ret

f_hide:
    inc byte [hidden]
    cli
    call erase
    sti
    ret

f_where:
    cli
    mov ax, [buttons]
    mov [bp+R_BX], ax
    mov ax, [x]
    mov [bp+R_CX], ax
    mov ax, [y]
    mov [bp+R_DX], ax
    sti
    ret

f_move:
    mov ax, [bp+R_CX]
    mov dx, [bp+R_DX]
f_put:                      ; AX, DX, kept inside the allowed area
    cmp ax, [min_x]
    jge .x_low
    mov ax, [min_x]
.x_low:
    cmp ax, [max_x]
    jle .x_high
    mov ax, [max_x]
.x_high:
    cmp dx, [min_y]
    jge .y_low
    mov dx, [min_y]
.y_low:
    cmp dx, [max_y]
    jle .y_high
    mov dx, [max_y]
.y_high:
    cli
    mov [x], ax
    mov [y], dx
    call erase
    call draw
    sti
    ret

f_presses:
    mov si, presses
    jmp f_count
f_releases:
    mov si, releases
f_count:
    cmp word [bp+R_BX], 0
    je .left
    add si, 6
.left:
    cli
    mov ax, [buttons]
    mov [bp+R_AX], ax
    xor ax, ax
    xchg ax, [si]
    mov [bp+R_BX], ax
    mov ax, [si+2]
    mov [bp+R_CX], ax
    mov ax, [si+4]
    mov [bp+R_DX], ax
    sti
    ret

f_range_x:
    mov di, min_x
    jmp f_range
f_range_y:
    mov di, min_y
f_range:
    mov ax, [bp+R_CX]
    mov dx, [bp+R_DX]
    cmp ax, dx
    jle .order
    xchg ax, dx
.order:
    mov [di], ax
    mov [di+2], dx
    mov ax, [x]
    mov dx, [y]
    jmp f_put

f_text_cursor:              ; only the one made by software
    cmp word [bp+R_BX], 0
    jne .done
    mov ax, [bp+R_CX]
    mov [and_mask], ax
    mov ax, [bp+R_DX]
    mov [xor_mask], ax
.done:
    ret

f_motion:
    cli
    xor ax, ax
    xchg ax, [moved_x]
    mov [bp+R_CX], ax
    xor ax, ax
    xchg ax, [moved_y]
    mov [bp+R_DX], ax
    sti
    ret

f_handler:
    cli
    mov ax, [bp+R_CX]
    mov [handler_for], ax
    mov ax, [bp+R_DX]
    mov [handler], ax
    mov ax, [bp+R_ES]
    mov [handler+2], ax
    sti
    ret

f_swap:                     ; the same, and returns the old one
    push word [handler_for]
    push word [handler]
    push word [handler+2]
    call f_handler
    pop word [bp+R_ES]
    pop word [bp+R_DX]
    pop word [bp+R_CX]
    ret

f_version:
    mov word [bp+R_BX], 0626h
    mov ax, 0400h           ; PS/2, or serial with its interrupt
    cmp word [port], 0
    je .set
    mov ah, 2
    mov al, [irq]
.set:
    mov [bp+R_CX], ax
    ret

resident_end:

; ---- Only while it is being installed ----

install:
    cld
    mov ax, 3533h
    int 21h
    mov [old_33], bx
    mov [old_33+2], es
    mov ax, es
    test ax, ax
    jz .new
    mov di, mark            ; the same program is at the same place
    mov si, mark
    mov cx, 4
    repe cmpsw
    mov dx, text_already
    je .leave
.new:
    push cs
    pop es
    call find_ps2
    mov dx, text_ps2
    jnc .found
    call find_serial
    mov dx, text_serial
    jnc .found
    mov dx, text_none
.leave:
    push cs
    pop ds
    mov ah, 9
    int 21h
    mov ax, 4C01h
    int 21h
.found:
    mov ah, 9
    int 21h
    mov dx, service
    mov ax, 2533h
    int 21h
    xor ax, ax
    int 33h
    mov es, [2Ch]           ; it needs no environment
    mov ah, 49h
    int 21h
    mov dx, (resident_end - $$ + 100h + 15) / 16
    mov ax, 3100h
    int 21h

find_ps2:                   ; carry when there is none
    mov ax, 0C205h
    mov bh, 3
    int 15h
    jc .none
    push cs
    pop es
    mov bx, ps2_handler
    mov ax, 0C207h
    int 15h
    jc .none
    mov ax, 0C200h
    mov bh, 1
    int 15h
    ret
.none:
    stc
    ret

find_serial:
    mov ax, 40h
    mov es, ax
    mov dx, [es:0]
    mov cx, 040Ch           ; its interrupt and vector
    call .try
    jnc .there
    mov dx, [es:2]
    mov cx, 030Bh
    call .try
.there:
    push cs
    pop es
    ret
.try:                       ; DX = port. Keeps CX and ES.
    test dx, dx
    jz .no
    push cx
    mov [port], dx
    inc dx
    xor al, al              ; no interrupts yet
    out dx, al
    add dx, 2
    mov al, 80h             ; 1200 baud, 7 bits
    out dx, al
    mov dx, [port]
    mov al, 96
    out dx, al
    inc dx
    xor al, al
    out dx, al
    inc dx
    inc dx
    mov al, 2
    out dx, al
    inc dx
    xor al, al              ; it is without power for a moment, and says M when that is back
    out dx, al
    mov cx, 3
    call wait_ticks
    mov dx, [port]
    in al, dx
    in al, dx
    add dx, 4
    mov al, 3
    out dx, al
    mov cx, 6
    call wait_ticks
    mov dx, [port]
    in al, dx
    pop cx
    and al, 7Fh
    cmp al, 'M'
    je .yes
    xor ax, ax
    mov [port], ax
.no:
    stc
    ret
.yes:
    mov [irq], ch
    push cx
    push dx
    mov al, cl
    mov ah, 25h
    mov dx, serial_irq
    int 21h
    pop dx
    pop cx
    add dx, 4
    mov al, 0Bh
    out dx, al
    sub dx, 3
    mov al, 1
    out dx, al
    mov cl, ch
    mov ah, 1
    shl ah, cl
    not ah
    cli
    in al, 21h
    and al, ah
    out 21h, al
    sti
    clc
    ret

wait_ticks:                 ; CX
    push es
    mov ax, 40h
    mov es, ax
.next:
    mov ax, [es:6Ch]
.same:
    cmp ax, [es:6Ch]
    je .same
    loop .next
    pop es
    ret

text_ps2    db 'MOUSE: found one at the PS/2 port.', 13, 10, '$'
text_serial db 'MOUSE: found one at a COM port.', 13, 10, '$'
text_none   db 'MOUSE: there is no mouse.', 13, 10, '$'
text_already db 'MOUSE is running already.', 13, 10, '$'
