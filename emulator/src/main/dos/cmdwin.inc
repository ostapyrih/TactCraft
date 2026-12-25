; The window of PBX and MSC: a table, one line for typing, and below it the messages. Buttons only put together the
; commands that could be typed as well. Nothing here waits for an answer, because telephones do not wait either.

FIELD_ROW   equ 16
CLICK_ROW   equ 401h        ; and the next ones: a row in the table
CLICK_FORM  equ 501h        ; and the next ones: a button that needs `pressed`
ROW_COUNT   equ 24          ; in the table

typed:                      ; AX = key or click
    cmp ah, CLICK_ROW/256
    jb .key
    test al, al
    jz .key
    cmp ah, CLICK_FORM/256
    je pressed
    cmp ah, CLICK_ROW/256
    je row_clicked
    ret
.key:
    test al, al
    jnz .letter
    mov al, ah
    sub al, 3Bh             ; F2 and the next ones are the buttons, F1 is the last of them
    jz .help
    cmp al, 6
    jb pressed
    mov cx, -1
    cmp ah, 48h
    je .move
    neg cx
    cmp ah, 50h
    je .move
    mov cx, ROW_COUNT/2
    cmp ah, 4Dh
    je .move
    neg cx
    cmp ah, 4Bh
    jne .done
.move:
    add cx, [chosen]
    mov ax, cx
    sub al, [first]
    cmp al, ROW_COUNT
    jae .done
    mov [chosen], cx
    jmp no_form
.help:
    mov al, 6
    jmp pressed
.letter:
    mov di, [length]
    cmp al, 13
    je .enter
    cmp al, 27
    je .escape
    cmp al, 8
    je .back
    cmp al, ' '
    jb .done
    cmp di, 40
    jae .done
    mov [line+di], al
    inc word [length]
.done:
    ret
.back:
    test di, di
    jz .done
    dec word [length]
    ret
.escape:
    test di, di
    jnz no_form
    cmp word [form], 0
    jne no_form
    mov si, ask_exit
    call vk_confirm
    cmp al, 'Y'
    jne .done
    jmp exit
.enter:
    mov byte [line+di], 0
    mov si, line            ; behind what the button has begun
    mov di, [form_end]
    cmp word [form], 0
    jne .append
    mov di, form_line
.append:
    call settings_copy
    call no_form
run_form:                   ; does what is in form_line
    mov byte [talks], 1
    mov si, form_line
.show:                      ; so that one learns the commands
    lodsb
    test al, al
    jz .shown
    call put
    jmp .show
.shown:
    call newline
    mov si, form_line
    call command
    mov byte [talks], 0
    ret

no_form:
    mov word [length], 0
    mov word [form], 0
    ret

begin_form:                 ; SI = the command begins so. DI = behind it
    mov di, form_line
    call form_add
    mov word [length], 0
    ret

form_add:                   ; SI is added at DI
    push ax
.next:
    lodsb
    stosb
    test al, al
    jnz .next
    dec di
    pop ax
    ret

open_form:                  ; SI = what to type into the line
    mov [form], si
    mov [form_end], di
    ret

draw_field:
    mov dx, FIELD_ROW*256+2
    mov si, [form]
    test si, si
    jnz .label
    mov si, text_command
.label:
    mov al, VK_PAPER
    call vk_print
    inc dx
    mov bl, 78
    sub bl, dl
    mov bh, 1
    mov cx, VK_INK*256+' '
    call vk_fill
    mov di, [length]
    mov word [line+di], 0DBh
    mov si, line
    mov al, VK_INK
    call vk_print
    mov byte [line+di], 0
    ret

section .data
text_command db 'Command:', 0
form        dw 0            ; what the line is for, or 0: any command
form_end    dw 0
chosen      dw 0            ; row in the table
first       db 0            ; its first one
section .bss
form_line   resb 100
section .text
