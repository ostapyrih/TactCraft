; Pictures for a dot matrix printer that knows ESC/P: eight lines of dots at a time, in up to four inks.
; Define EP_WIDTH, the dots in a line, before. `ep_stuck` has to be there: it is called when the printer takes
; nothing. It answers with carry to give up, otherwise the character is sent again.
; Set ep_table to ep_inks for a colour ribbon or to ep_greys for a black one.

ep_ready:                   ; carry: this computer has no printer port
    push es
    push ax
    mov ax, 40h
    mov es, ax
    cmp word [es:8], 1
    pop ax
    pop es
    ret

ep_byte:                    ; AL. Carry when the user gives up. Keeps all but the flags
    push ax
    push dx
.again:
    push ax
    xor ah, ah
    xor dx, dx
    int 17h
    test ah, 29h            ; time out, error, no paper
    pop ax
    jz .done
    call ep_stuck
    jnc .again
.done:
    pop dx
    pop ax
    ret

ep_text:                    ; the text at SI, up to a zero
    lodsb
    test al, al
    jz .done
    call ep_byte
    jnc ep_text
.done:
    ret

ep_begin:                   ; lines of eight dots, no old settings
    mov si, ep_setup
    jmp ep_text

ep_clear:
    push ax
    push cx
    push di
    mov di, ep_strips
    mov cx, EP_WIDTH*4/2
    xor ax, ax
    rep stosw
    pop di
    pop cx
    pop ax
    ret

ep_dot:                     ; a dot of the colour AL in column DI. CL = its bit, 80h on top; CH = 1 in odd lines
    push ax
    push bx
    shl al, 1
    or al, ch
    shl al, 1
    mov ah, al
    mov bx, di
    and bl, 1
    or bl, ah
    xor bh, bh
    add bx, [ep_table]
    mov al, [bx]
    lea bx, [ep_strips+di]
    cmp al, 7
    jne .colours
    or [bx], cl
    jmp .done
.colours:
    add bx, EP_WIDTH
    shr al, 1
    jnc .colour_done
    or [bx], cl
.colour_done:
    test al, al
    jnz .colours
.done:
    pop bx
    pop ax
    ret

ep_send:                    ; the eight lines, and to the next ones. Carry when the user gives up
    push ax
    push bx
    push cx
    push si
    push di
    xor bx, bx              ; which ink
    mov si, ep_strips
.ink:
    push si
    mov di, si
    add di, EP_WIDTH-1
    mov cx, EP_WIDTH
    xor al, al
    std
    repe scasb              ; nothing is sent for the white at the end
    cld
    je .next
    inc cx
    mov [ep_count], cx
    mov al, [ep_ribbon+bx]
    mov [ep_colour], al
    push si
    mov si, ep_run
    mov cx, EP_RUN
    call .bytes
    pop si
    jc .stop
    mov cx, [ep_count]
    call .bytes
    jc .stop
    mov al, 13
    call ep_byte
    jc .stop
.next:
    pop si
    add si, EP_WIDTH
    inc bx
    cmp bl, 4
    jb .ink
    mov al, 10
    call ep_byte
    jmp .done
.stop:
    pop si
    stc
.done:
    pop di
    pop si
    pop cx
    pop bx
    pop ax
    ret
.bytes:
    lodsb
    call ep_byte
    jc .bytes_done
    loop .bytes
    clc
.bytes_done:
    ret

ep_setup    db 27, '@', 27, 'A', 8, 0
ep_run      db 27, 'r'
ep_colour   db 0
            db 27, '*', 5   ; 72 dots in an inch, so that circles are round
ep_count    dw 0
EP_RUN      equ $-ep_run
ep_ribbon   db 0, 1, 2, 4   ; black, magenta, cyan, yellow
ep_table    dw ep_inks

; For each of 16 colours what four neighbouring dots get: 1 magenta, 2 cyan, 4 yellow, or their sums. 7 is black.
ep_inks     db 7,7,7,7, 2,3,3,2, 6,6,6,6, 2,6,6,2, 5,5,5,5, 1,3,3,1, 5,7,7,5, 7,0,0,0
            db 7,0,0,7, 2,2,2,2, 6,4,4,6, 2,0,0,2, 5,5,5,0, 1,0,0,1, 4,4,4,4, 0,0,0,0
ep_greys    db 7,7,7,7, 7,7,7,0, 7,0,0,7, 7,0,0,7, 7,7,7,0, 7,0,0,7, 7,0,0,7, 7,0,0,0
            db 7,0,0,7, 7,0,0,7, 7,0,0,0, 7,0,0,0, 7,0,0,0, 7,0,0,0, 7,0,0,0, 0,0,0,0

section .bss
ep_strips   resb EP_WIDTH*4
section .text
