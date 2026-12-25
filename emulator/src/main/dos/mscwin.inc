; The window of MSC

SHOWN       equ 12

draw:
    mov si, title
    call pane_frame
    mov di, buttons
    mov dx, 1*256+2
    call pane_buttons
    mov al, VK_BLUE
    mov dx, 3*256+2
    mov si, text_calls
    call vk_print
    mov dx, 3*256+38
    mov si, text_forwards
    call vk_print
    mov bx, calls
    mov cx, 100
    mov dx, 4*256+2
.call:
    cmp byte [bx+CALL_.used], 0
    je .next
    push dx
    mov al, VK_GREEN
    mov si, [bx+CALL_.since]
    or si, [bx+CALL_.since+2]
    jnz .colour
    mov al, VK_BLUE
.colour:
    lea si, [bx+CALL_.from]
    call vk_print
    mov dl, 13
    mov si, text_arrow
    call vk_print
    lea si, [bx+CALL_.to]
    call vk_print
    mov dl, 28
    mov si, text_talks
    cmp al, VK_GREEN
    je .state
    mov si, text_rings
.state:
    call vk_print
    pop dx
    inc dh
    cmp dh, 4+SHOWN
    jae .calls_done
.next:
    add bx, CALL__size
    loop .call
    cmp dh, 4
    ja .calls_done
    mov si, text_none
    mov al, VK_PAPER
    call vk_print
.calls_done:
    mov bx, forwards
    xor cx, cx
    mov dx, 4*256+38
.forward:
    push dx
    cmp byte [bx], '0'
    jb .free
    cmp byte [bx], '9'
    ja .free
    mov al, VK_PAPER
    cmp cx, [chosen]
    jne .plain
    mov al, VK_INK
.plain:
    mov si, bx
    call vk_print
    mov si, text_arrow
    call vk_print
    lea si, [bx+NUMBER]
    call vk_print
    pop dx
    push dx
    push bx
    push cx
    mov bx, 1*256+19
    add cx, CLICK_ROW
    call vk_zone
    pop cx
    pop bx
.free:
    pop dx
    add bx, 2*NUMBER
    inc dh
    cmp dh, 4+SHOWN
    jb .same_column
    mov dx, 4*256+59
.same_column:
    inc cx
    cmp cx, FORWARDS
    jb .forward
    call draw_field
    jmp pane_draw

row_clicked:                ; AL
    dec al
    xor ah, ah
    mov [chosen], ax
    jmp no_form

pressed:                    ; AL = which button
    cbw
    mov si, ax
    shl si, 1
    jmp [.table-2+si]
.table      dw form_find, form_forward, press_stop, press_status, press_save, press_help

form_find:
    mov si, .find
    call begin_form
    mov si, .label
    jmp open_form
.find       db 'FIND ', 0
.label      db 'Look for which number:', 0

form_forward:
    mov si, .fwd
    call begin_form
    mov si, .label
    jmp open_form
.fwd        db 'FWD ', 0
.label      db 'From which number to which (5001 5002):', 0

press_stop:
    mov ax, [chosen]
    mov bl, 2*NUMBER
    mul bl
    add ax, forwards
    mov bx, ax
    cmp byte [bx], '0'
    jb .none
    cmp byte [bx], '9'
    ja .none
    mov si, form_forward.fwd
    call begin_form
    mov si, bx
    call form_add
    mov si, .dash
    call form_add
    call no_form
    jmp run_form
.none:
    mov si, text_choose
    jmp vk_message
.dash       db ' -', 0

press_status:
    mov si, .status
    jmp press_save.run
.status     db 'STATUS', 0
press_help:
    mov si, .help
    jmp press_save.run
.help       db 'HELP', 0
press_save:
    mov si, .save
.run:
    call begin_form
    call no_form
    jmp run_form
.save       db 'SAVE', 0

section .data
title       db 'Sota MSC', 0
ask_ports   db 'At which COM port is the switching centre?', 10, '1 to 4.', 0
ask_exit    db 'Leave MSC? Nobody can call then.', 0
buttons     dw CLICK_FORM
            db ' Find F2 ', 0
            dw CLICK_FORM+1
            db ' Forward F3 ', 0
            dw CLICK_FORM+2
            db ' No longer F4 ', 0
            dw CLICK_FORM+3
            db ' Status F5 ', 0
            dw CLICK_FORM+4
            db ' Save F6 ', 0
            dw CLICK_FORM+5
            db ' Help F1 ', 0
            dw 27
            db ' Exit ', 0
            dw 0
text_calls  db 'Calls', 0
text_forwards db 'Forwarded', 0
text_none   db 'none now', 0
text_arrow  db ' ', 1Ah, ' ', 0
text_talks  db 'talk', 0
text_rings  db 'ringing', 0
text_choose db 'Click a forwarded number first.', 0
section .text
