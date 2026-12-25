; What makes NOTEPAD of EDIT: its text screen is a piece of memory, which goes into a window.

CLICK_TEXT  equ 400h

open_window:
    mov al, [vk_last_row]
    xor ah, ah
    dec ax
    dec ax
    mov [text_rows], ax
    mov bx, ax
    dec bx
    mov [rows_less_1], bx
    mov cx, 80
    mul cx
    mov [all_cells], ax
    add ax, 80
    shl ax, 1
    mov [bottom], ax
    add ax, 160
    mov [bottom_end], ax
    mov ax, picture+15
    mov cl, 4
    shr ax, cl
    mov bx, cs
    add ax, bx
    mov [screen], ax
    ret

show_window:
    push ax
    push bx
    push cx
    push dx
    push si
    push di
    push es
    mov es, [screen]        ; colours become styles
    mov di, 1
    mov cx, [bottom_end]
    shr cx, 1
.style:
    mov al, VK_PAPER
    cmp byte [es:di], TITLE
    jne .set
    mov al, VK_STATUS
.set:
    mov [es:di], al
    inc di
    inc di
    loop .style
    mov ax, [cursor]        ; the cursor is a cell in the other colour
    mov dl, al
    mov al, ah
    mov ah, 80
    mul ah
    xor dh, dh
    add ax, dx
    shl ax, 1
    mov di, ax
    mov byte [es:di+1], VK_INK
    push cs
    pop es
    call vk_desk
    mov di, title_text
    mov si, .notepad
    call vk_add
    mov si, name
    cmp byte [si], 0
    jne .named
    mov si, .untitled
.named:
    call vk_add
    cmp byte [changed], 0
    je .same
    mov si, .star
    call vk_add
.same:
    mov si, title_text
    xor dx, dx
    mov bh, [vk_last_row]
    inc bh
    mov bl, 80
    call vk_window
    push ds
    mov ds, [screen]
    mov si, 46*2            ; line and column, from the title of EDIT
    mov dx, 1*256+46
    mov bx, 1*256+34
    call vk_cells
    mov si, 160
    mov dx, 2*256+0
    mov ax, [cs:text_rows]
    mov bh, al
    inc bh
    mov bl, 80
    call vk_cells
    pop ds
    mov dx, 1*256+1
    mov di, .buttons
.button:
    mov cx, [di]
    jcxz .drawn
    lea si, [di+2]
    call vk_button
    mov di, si
.end:
    cmp byte [di], 0
    lea di, [di+1]
    jne .end
    jmp .button
.drawn:
    mov dx, 2*256+0
    mov ax, [text_rows]
    mov bh, al
    mov bl, 80
    mov cx, CLICK_TEXT
    call vk_zone
    pop es
    pop di
    pop si
    pop dx
    pop cx
    pop bx
    pop ax
    ret
.notepad    db 'Notepad - ', 0
.untitled   db '(untitled)', 0
.star       db ' *', 0
.buttons    dw 131h
            db ' New ', 0
            dw 118h
            db ' Open ', 0
            dw 13Ch
            db ' Save ', 0
            dw 13Fh
            db ' Save as ', 0
            dw 13Dh
            db ' Find ', 0
            dw 141h
            db ' Print ', 0
            dw 0

key_ready:                  ; zero flag when no key waits
    cmp byte [waiting], 0
    jne .done
    push cx
    push dx
    push bx
    xor cx, cx
    call vk_event
    call .take
    pop bx
    pop dx
    pop cx
    cmp byte [waiting], 0
.done:
    ret
.take:                      ; carry when nothing came
    jc .none
    cmp ax, CLICK_TEXT
    je .click
    test ah, ah
    jz .store
    mov ah, al              ; the way the BIOS does it
    xor al, al
.store:
    mov [next], ax
    mov byte [waiting], 1
.none:
    ret
.click:
    push si
    push di
    push dx
    xchg dl, dh
    xor dh, dh
    dec dx
    dec dx                  ; the row in the window
    mov di, [top]
.row:
    test dx, dx
    jz .line
    call line_end
    cmp di, [len]
    jae .line
    inc di
    dec dx
    jmp .row
.line:
    call line_start
    pop cx
    xor ch, ch
    add cx, [left_col]
    call at_column
    call move_to
    mov word [want], -1
    pop di
    pop si
    mov ax, 0FF00h          ; a key that does nothing: the text is drawn again
    jmp .store

next_key:                   ; AX, as from the BIOS
    cmp byte [waiting], 0
    jne .there
    call show_window
    push bx
    push cx
    push dx
.wait:
    call vk_wait
    call key_ready.take
    cmp byte [waiting], 0
    je .wait
    pop dx
    pop cx
    pop bx
.there:
    mov ax, [next]
    mov byte [waiting], 0
    ret

ask:                        ; as in EDIT, but in a small window
    push si
    inc si                  ; the texts begin with a blank
    call vk_ask
    pop si
    ret

confirm:
    push si
    inc si
    call vk_confirm
    pop si
    cmp al, 27
    je .done
    or al, 20h
.done:
    ret

drop_text:                  ; carry when the old text should stay
    cmp byte [changed], 0
    je .drop
    mov si, msg_save
    call confirm
    cmp al, 27
    stc
    je .done
    cmp al, 'n'
    je .drop
    call save
    jc .done
.drop:
    mov byte [changed], 0
    mov byte [name], 0
    xor ax, ax
    mov [len], ax
    mov [cur], ax
    mov [top], ax
    mov [line], ax
    mov [left_col], ax
    clc
.done:
    ret

new_text:
    jmp drop_text

open_text:
    mov byte [new_name], 0
    mov si, .question
    mov di, new_name
    call ask
    jc .done
    call drop_text
    jc .done
    push es
    push ds
    pop es
    mov si, new_name
    mov di, name
    mov cx, NAME_SIZE
    rep movsb
    pop es
    call load
    jnc .done
    push es
    push ds
    pop es
    call drop_text
    pop es
    mov word [note], .failed
.done:
    ret
.question   db ' Open which file?', 0
.failed     db ' Cannot read that file, or it is longer than 60 KB.', 0

