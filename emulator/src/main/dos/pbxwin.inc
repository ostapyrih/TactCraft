; The window of PBX

draw:
    mov si, title
    call pane_frame
    mov di, buttons
    cmp byte [lines], PER
    jne .two
    mov di, buttons_one
.two:
    mov dx, 1*256+2
    call pane_buttons
    mov dx, 3*256+2
    mov si, text_heads
    mov al, VK_BLUE
    call vk_print
    mov dx, 3*256+41
    call vk_print
    mov bl, [first]
    xor bh, bh
    mov cx, PER
    mov dx, 4*256+2
.line:
    push cx
    push dx
    call draw_line
    pop dx
    pop cx
    inc dh
    cmp dh, 4+PER/2
    jb .same_column
    mov dx, 4*256+41
.same_column:
    inc bx
    loop .line
    call draw_field
    mov dx, (FIELD_ROW+1)*256
    jmp pane_draw

draw_line:                  ; BX, at DX. Its words come together in `row`
    push bx
    mov di, row
    mov cx, 37
    mov al, ' '
    rep stosb
    mov byte [row+37], 0
    mov di, row+1
    mov al, bl
    inc al
    call vk_two
    mov di, row+5
    mov si, numbers
    call .add_number
    mov di, row+14
    mov al, [state+bx]
    cbw
    mov si, ax
    shl si, 1
    mov si, [states+si]
    call .add
    cmp byte [state+bx], IDLE
    je .idle
    cmp byte [state+bx], DIALLING
    je .idle
    cmp byte [state+bx], DEAD
    je .idle
    push bx                 ; with whom
    mov di, row+22
    mov si, distant
    cmp byte [state+bx], MOBILE
    jae .number
    mov bl, [peer+bx]
    mov si, numbers
.number:
    call .add_number
    pop bx
    jmp .added
.idle:
    cmp byte [barred+bx], 0
    je .not_barred
    mov si, text_barred
    mov di, row+22
    call .add
.not_barred:
    mov di, row+29
    mov si, forwards
    call entry_si
    cmp byte [si], 0
    je .added
    mov byte [row+28], 1Ah  ; an arrow
    call .add
.added:
    mov si, bx
    mov al, [state+bx]
    mov bx, colours
    xlat
    cmp si, [chosen]
    jne .plain
    mov al, VK_INK
.plain:
    mov cx, si
    mov si, row
    push dx
    call vk_print
    pop dx
    xor ch, ch
    add cx, CLICK_ROW
    mov bx, 1*256+37
    call vk_zone
    pop bx
    ret
.add_number:
    call entry_si
.add:                       ; SI to DI, without its zero
    lodsb
    test al, al
    jz .done
    stosb
    jmp .add
.done:
    ret

entry_si:                   ; SI = table, BX = line. SI = its number
    xchg si, di
    call entry
    xchg si, di
    ret

row_clicked:                ; AL
    dec al
    xor ah, ah
    mov [chosen], ax
    call no_form
    cmp byte [pane_times], 2
    jae form_number
    ret

pressed:                    ; AL = which button
    cbw
    mov si, ax
    shl si, 1
    jmp [.table-2+si]
.table      dw form_number, form_forward, press_bar, press_save, press_other, press_help

form_number:
    mov si, .num
    call begin_form
    mov ax, [chosen]
    inc ax
    call vk_two
    mov al, ' '
    stosb
    mov si, .label
    jmp open_form
.num        db 'NUM ', 0
.label      db 'Its new number (a dash takes it away):', 0

no_number:
    mov si, text_no_number
    jmp vk_message

form_forward:
    mov bx, [chosen]
    call number_of
    cmp byte [di], 0
    je no_number
    mov si, .fwd
    call begin_form
    call .number
    mov al, ' '
    stosb
    mov si, .label
    jmp open_form
.number:
    push di
    call number_of
    mov si, di
    pop di
    jmp form_add
.fwd        db 'FWD ', 0
.label      db 'Its calls go to (a dash: no longer):', 0

press_bar:
    mov bx, [chosen]
    call number_of
    cmp byte [di], 0
    je no_number
    mov si, .bar
    cmp byte [barred+bx], 0
    je .set
    mov si, .unbar
.set:
    call begin_form
    call form_forward.number
    call no_form
    jmp run_form
.bar        db 'BAR ', 0
.unbar      db 'UNBAR ', 0

press_save:
    mov si, .save
.run:
    call begin_form
    call no_form
    jmp run_form
.save       db 'SAVE', 0
press_help:
    mov si, .help
    jmp press_save.run
.help       db 'HELP', 0

press_other:                ; the other exchange
    xor byte [first], PER
    mov al, [first]
    xor ah, ah
    mov [chosen], ax
    jmp no_form

section .data
title       db 'Dzvin PBX', 0
ask_ports   db 'At which COM port is the exchange?', 10, '1 to 4, or 12 for two of them.', 0
ask_exit    db 'Leave PBX? Nobody can call then.', 0
buttons_one dw CLICK_FORM
            db ' Number F2 ', 0
            dw CLICK_FORM+1
            db ' Forward F3 ', 0
            dw CLICK_FORM+2
            db ' Bar F4 ', 0
            dw CLICK_FORM+3
            db ' Save F5 ', 0
            dw CLICK_FORM+5
            db ' Help F1 ', 0
            dw 27
            db ' Exit ', 0
            dw 0
buttons     dw CLICK_FORM
            db ' Number F2 ', 0
            dw CLICK_FORM+1
            db ' Forward F3 ', 0
            dw CLICK_FORM+2
            db ' Bar F4 ', 0
            dw CLICK_FORM+3
            db ' Save F5 ', 0
            dw CLICK_FORM+4
            db ' Other one F6 ', 0
            dw CLICK_FORM+5
            db ' Help F1 ', 0
            dw 27
            db ' Exit ', 0
            dw 0
text_heads  db ' Line Number   Now     With, or to', 0
text_barred db 'barred', 0
text_no_number db 'This line has no number yet.', 0
; idle, dialling, calling, rung, talking, dead, mobile, rung by a mobile
colours     db VK_PAPER, VK_BLUE, VK_BLUE, VK_BLUE, VK_GREEN, VK_RED, VK_GREEN, VK_BLUE
section .bss
row         resb 40
section .text
