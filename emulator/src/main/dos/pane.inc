; For our programs that run in DOS and, when they are built with WINDOW, in Vikna, too.
; Text that DOS would show goes into a pane that scrolls. The program has a routine `draw`, which draws its window.
; Include this between code and data.

%ifndef WINDOW

%macro LOOK 0               ; is there a key? Zero flag when not
    mov ah, 1
    int 16h
%endmacro
%macro TAKE 0               ; that key: AX
    xor ah, ah
    int 16h
%endmacro
%macro REST 0               ; until something happens
    hlt
%endmacro

%else

%macro LOOK 0               ; this waits a moment, too, and draws what is new
    call pane_look
%endmacro
%macro TAKE 0               ; for a click AL is not 0 and AH is 4 or more
    mov ax, [pane_key]
%endmacro
%macro REST 0
%endmacro

PANE_WIDTH  equ 78
PANE_MOST   equ 25          ; rows

pane_open:                  ; AL = its first row on the screen. It goes on to the frame of the window.
    mov [pane_top], al
    mov ah, [vk_last_row]
    sub ah, al
    mov [pane_rows], ah
    mov di, pane_cells
    mov cx, PANE_WIDTH*PANE_MOST
    mov ax, VK_PAPER*256+' '
    rep stosw
    mov word [pane_x], 0
    mov word [pane_y], 0
    mov byte [pane_new], 1
    ret

pane_look:
    push bx
    push cx
    push dx
    cmp byte [pane_new], 0
    je .same
    mov byte [pane_new], 0
    call pane_all
.same:
    mov cx, 1
    call vk_event
    jnc .key
    xor ax, ax              ; sets the zero flag
    jmp .done
.key:
    mov byte [pane_new], 1
    mov [pane_click], dx
    mov [pane_times], bh
    cmp ah, 1
    jne .store
    mov ah, al              ; as the BIOS does it
    xor al, al
.store:
    mov [pane_key], ax
    or cx, 1
.done:
    pop dx
    pop cx
    pop bx
    ret

pane_all:                   ; keeps all registers
    push ax
    push bx
    push cx
    push dx
    push si
    push di
    push bp
    push es
    push cs
    pop es
    call draw
    pop es
    pop bp
    pop di
    pop si
    pop dx
    pop cx
    pop bx
    pop ax
    ret

pane_draw:                  ; for `draw`
    call pane_place
    mov al, [pane_cursor]
    xor byte [pane_cells+di+1], al
    mov si, pane_cells
    mov dh, [pane_top]
    mov dl, 1
    mov bh, [pane_rows]
    mov bl, PANE_WIDTH
    call vk_cells
    xor byte [pane_cells+di+1], al
    ret

pane_place:                 ; DI = the cell of the cursor. Changes AX.
    mov ax, PANE_WIDTH
    mul byte [pane_y]
    add ax, [pane_x]
    cmp word [pane_x], PANE_WIDTH
    jb .in
    dec ax
.in:
    shl ax, 1
    mov di, ax
    ret

pane_put:                   ; AL = character, as the BIOS shows it. Keeps all registers.
    push ax
    push cx
    push di
    mov byte [pane_new], 1
    cmp al, 13
    je .start
    cmp al, 10
    je .down
    cmp al, 8
    je .back
    cmp al, 9
    je .tab
    cmp al, 7
    je .done
    cmp word [pane_x], PANE_WIDTH
    jb .fits
    call .new_line
    mov word [pane_x], 0
.fits:
    push ax
    call pane_place
    pop ax
    mov [pane_cells+di], al
    inc word [pane_x]
    jmp .done
.start:
    mov word [pane_x], 0
    jmp .done
.back:
    cmp word [pane_x], 0
    je .done
    dec word [pane_x]
    jmp .done
.tab:
    add word [pane_x], 8
    and word [pane_x], ~7
    jmp .done
.down:
    call .new_line
.done:
    pop di
    pop cx
    pop ax
    ret
.new_line:
    push ax
    mov al, [pane_y]
    inc ax
    cmp al, [pane_rows]
    jae .scroll
    mov [pane_y], al
    pop ax
    ret
.scroll:
    push si
    push es
    push cs
    pop es
    mov al, PANE_WIDTH
    mul byte [pane_y]
    mov cx, ax
    mov si, pane_cells+2*PANE_WIDTH
    mov di, pane_cells
    rep movsw
    mov cx, PANE_WIDTH
    mov ax, VK_PAPER*256+' '
    rep stosw
    pop es
    pop si
    pop ax
    ret

pane_frame:                 ; the window over the whole screen, SI = title
    push bx
    push dx
    call vk_desk
    xor dx, dx
    mov bh, [vk_last_row]
    inc bh
    mov bl, 80
    call vk_window
    pop dx
    pop bx
    ret

pane_buttons:               ; DI = list of keys and texts, a zero word at its end. DX = place
    push cx
    push si
.next:
    mov cx, [di]
    jcxz .done
    lea si, [di+2]
    call vk_button
    mov di, si
.end:
    cmp byte [di], 0
    lea di, [di+1]
    jne .end
    jmp .next
.done:
    pop si
    pop cx
    ret

pane_text:                  ; DX = text for DOS with a $ at its end. SI = the same for a small window
    push ax
    push cx
    push di
    mov si, dx
    mov di, pane_words
    xor cx, cx              ; letters in this line
.next:
    lodsb
    cmp al, '$'
    je .end
    test al, al
    je .end
    cmp al, 13
    je .next
    cmp al, 10
    je .line
    cmp al, ' '
    jne .plain
    jcxz .next
    cmp cx, 40
    jb .plain
.line:
    cmp di, pane_words
    je .next
    cmp byte [di-1], 10
    je .next
    mov al, 10
    xor cx, cx
    stosb
    jmp .next
.plain:
    inc cx
    stosb
    cmp di, pane_words+250
    jb .next
.end:
    cmp di, pane_words
    je .ended
    cmp byte [di-1], 10
    jne .ended
    dec di
.ended:
    mov byte [di], 0
    mov si, pane_words
    pop di
    pop cx
    pop ax
    ret

pane_fail:                  ; DX = why the program cannot run
    call vk_desk
    call pane_text
    call vk_message
    mov ax, 4C01h
    int 21h

ask_port:                   ; SI = question. Without a port in the command, but with several in the computer
    push es
    mov di, 81h
.blank:
    cmp byte [di], ' '
    jne .there
    inc di
    jmp .blank
.there:
    cmp byte [di], 13
    jne .done
    mov ax, 40h
    mov es, ax
    xor bx, bx
    xor ax, ax
.port:
    cmp word [es:bx], 0
    je .none
    inc ax
.none:
    inc bx
    inc bx
    cmp bx, 8
    jb .port
    push cs
    pop es
    cmp al, 2
    jb .done
    call vk_desk
    mov word [pane_words], '1'
    mov di, pane_words
    call vk_ask
    jnc .answer
    mov ax, 4C00h
    int 21h
.answer:
    mov si, pane_words
    mov di, 81h
.copy:
    lodsb
    test al, al
    jz .copied
    stosb
    cmp di, 88h
    jb .copy
.copied:
    mov al, 13
    stosb
.done:
    pop es
    mov si, 81h
    ret

pane_cursor db 0            ; 1 shows where the next letter goes

section .bss
pane_top    resb 1
pane_rows   resb 1
pane_new    resb 1          ; something has to be drawn
pane_x      resw 1
pane_y      resw 1
pane_key    resw 1
pane_click  resw 1
pane_times  resb 1
pane_words  resb 256
pane_cells  resw PANE_WIDTH*PANE_MOST
section .text

%endif
