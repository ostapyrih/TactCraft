; The window of COMM

CLICK_NAME  equ 401h        ; and the next ones: a line of the telephone book

draw:
    mov si, title_no_call
    cmp byte [silent], 0
    jne .title
    mov si, title_call
.title:
    call pane_frame
    mov di, buttons
    mov dx, 1*256+2
    call pane_buttons
    jmp pane_draw

print:                      ; DX = text up to a $
    push ax
    push si
    mov si, dx
.next:
    lodsb
    cmp al, '$'
    je .done
    call pane_put
    jmp .next
.done:
    pop si
    pop ax
    ret

show:
    jmp pane_put

ask:                        ; as below, but in a small window. What is in `line` with a zero in front of it is offered.
    cmp byte [offered], 0
    jne .offered
    mov byte [line], 0
.offered:
    mov byte [offered], 0
    call pane_all
    call pane_text
    mov di, line
    call vk_ask
    mov byte [last_key], 13
    jnc .done
    mov byte [line], 0
    mov byte [last_key], 27
.done:
    mov byte [pane_new], 1
    ret

here:                       ; offers the current directory
    mov ah, 19h
    int 21h
    add al, 'A'
    mov [line], al
    mov word [line+1], ':\'
    mov si, book            ; it can be longer than what fits there
    xor dl, dl
    mov ah, 47h
    int 21h
    mov di, line+3
    mov cx, 47
.copy:
    lodsb
    stosb
    test al, al
    loopnz .copy
    mov byte [di], 0
    mov byte [offered], 1
    ret

choose:                     ; the telephone book as a list, from `dial`
    mov byte [chosen], 0
.draw:
    call vk_desk
    mov dx, 1*256+22
    mov bh, 22
    mov bl, 38
    mov si, title_book
    call vk_window
    mov dx, 3*256+24
    mov si, book
    xor cx, cx
.entry:
    cmp byte [si], ' '
    jbe .skip
    cmp cl, 16
    jae .listed
    push si
    mov al, VK_PAPER
    cmp cl, [chosen]
    jne .plain
    mov al, VK_INK
.plain:
    call .word
    push dx
    call vk_print
    pop dx
    pop si
    push si
.name:                      ; then its number
    lodsb
    cmp al, ' '
    ja .name
.blank:
    cmp byte [si], ' '
    jne .number
    inc si
    jmp .blank
.number:
    call .word
    push dx
    mov dl, 43
    mov al, VK_PAPER
    call vk_print
    pop dx
    pop si
    push cx
    add cx, CLICK_NAME
    mov bx, 1*256+34
    call vk_zone
    pop cx
    inc cx
    inc dh
.skip:                      ; the next line
    lodsb
    test al, al
    jz .end
    cmp al, 10
    jne .skip
    jmp .entry
.end:
.listed:
    mov [entries], cl
    mov dx, 20*256+24
    mov di, buttons_book
    call pane_buttons
    call vk_wait
    mov byte [pane_new], 1
    cmp ax, 27
    je .done
    cmp ax, 13
    je .take
    cmp ax, 'n'
    je .ask
    mov cl, [chosen]
    cmp ax, 148h
    je .up
    cmp ax, 150h
    je .down
    cmp ah, CLICK_NAME/256
    jne .again
    dec ax
    mov [chosen], al
    cmp bh, 2
    jae .take
.again:
    jmp .draw
.up:
    dec cl
    jmp .move
.down:
    inc cl
.move:
    cmp cl, [entries]
    jae .draw
    mov [chosen], cl
    jmp .draw
.done:
    ret
.ask:
    jmp dial.ask_window
.take:                      ; its number
    mov cl, [chosen]
    cmp cl, [entries]
    jae .done
    mov si, book
.find:
    cmp byte [si], ' '
    jbe .find_next
    dec cl
    js .found
.find_next:
    lodsb
    test al, al
    jz .done
    cmp al, 10
    jne .find_next
    jmp .find
.found:
    lodsb
    cmp al, ' '
    ja .found
.blanks:
    cmp byte [si], ' '
    jne .copy
    inc si
    jmp .blanks
.copy:
    call .word
    mov di, line
    call settings_copy
    cmp byte [line], 0
    je .done
    jmp dial.chosen
.word:                      ; SI = word. Copies it with a zero, SI = that. Keeps the rest.
    push ax
    push cx
    push di
    mov di, word_copy
    mov cx, 18
.letter:
    lodsb
    cmp al, ' '
    jbe .word_done
    stosb
    loop .letter
.word_done:
    mov byte [di], 0
    mov si, word_copy
    pop di
    pop cx
    pop ax
    ret

silent      db 0FFh
offered     db 0
title_call  db 'Hayloft COMM - connected', 0
title_no_call db 'Hayloft COMM - no call', 0
title_book  db 'Telephone book', 0
ask_modem   db 'At which COM port is the modem? 1 to 4.', 0
buttons     dw 120h
            db ' Dial ', 0
            dw 123h
            db ' Hang up ', 0
            dw 11Eh
            db ' Add number ', 0
            dw 11Fh
            db ' Send file ', 0
            dw 113h
            db ' Receive file ', 0
            dw 12Dh
            db ' Exit ', 0
            dw 0
buttons_book dw 13
            db ' Dial (Enter) ', 0
            dw 'n'
            db ' Another (N) ', 0
            dw 27
            db ' Esc ', 0
            dw 0
msg_arrived db 13, 10, 'The file has arrived.', 13, 10, '$'
msg_not_arrived db 13, 10, 'The file did not get through.', 13, 10, '$'

section .bss
chosen      resb 1
entries     resb 1
word_copy   resb 20
section .text
