; What Vikna does for programs with windows of their own. They call interrupt 63h, see VIKNA.INC for how.
; Such a program begins with a jump and the word VIKNA. While it runs, the screen, the mouse and the letters stay ours.

GUEST_INT   equ 63h

is_guest:                   ; DX = path. Carry when it is an ordinary program. Keeps DX.
    push dx
    mov ax, 3D00h
    int 21h
    jc .done
    mov bx, ax
    mov word [guest_text+3], 0
    mov dx, guest_text
    mov cx, 8
    mov ah, 3Fh
    int 21h
    mov ah, 3Eh
    int 21h
    mov si, guest_text+3
    mov di, api_name
    mov cx, 5
    repe cmpsb
    je .done                ; without carry
    stc
.done:
    pop dx
    ret

run_window:                 ; Runs what is in `line` if it has windows. Otherwise carry, and it is for the shell.
    mov si, line
    mov di, run_name
    xor bl, bl              ; 1 a dot, 2 a folder
.letter:
    lodsb
    cmp al, ' '
    jbe .end
    mov ah, 1
    cmp al, '.'
    je .mark
    mov ah, 2
    cmp al, '\'
    je .mark
    cmp al, ':'
    jne .store
.mark:
    or bl, ah
.store:
    stosb
    cmp di, run_name+RUN_NAME-5
    jb .letter
    stc
    ret
.end:
    dec si
    mov [run_rest], si
    test bl, 1
    jnz .named
    mov ax, '.C'
    stosw
    mov ax, 'OM'
    stosw
.named:
    mov byte [di], 0
    mov si, run_name        ; as DOS does: here first, then in PATH
    mov di, program
    call add_text
    mov byte [di], 0
    mov dx, program
    push bx
    call is_guest
    pop bx
    jnc .run
    test bl, 2
    stc
    jnz .done
    mov si, run_name
    mov di, program
    call find_program
    jc .done
    mov dx, program
    call is_guest
    jc .done
.run:
    mov si, [run_rest]
    mov di, tail+1
    call add_text
    mov byte [wait_after], 0
    mov byte [di], 13
    mov ax, di
    sub ax, tail+1
    mov [tail], al
    mov dx, program
    call run
    call look_again
    clc
.done:
    ret

begin_guest:                ; DX = path. Carry when it is an ordinary program. Keeps DX.
    mov byte [guest], 0
    mov byte [painter+3], 0
    push dx
    call is_guest
    jc .done
    mov byte [guest], 1
    mov word [button], 0
    push es
    mov ax, 3500h+GUEST_INT
    int 21h
    mov [guest_vector], bx
    mov [guest_vector+2], es
    pop es
    mov dx, api
    mov ax, 2500h+GUEST_INT
    int 21h
    clc
.done:
    pop dx
    ret

end_guest:                  ; painter+3 = 0FFh when the screen can stay
    mov byte [painter+3], 0
    cmp byte [guest], 0
    je .done
    cmp byte [guest], 2     ; it had closed the screen
    mov byte [guest], 0
    mov word [button], 0
    je .vector
    mov byte [painter+3], 0FFh
.vector:
    push ds
    lds dx, [guest_vector]
    mov ax, 2500h+GUEST_INT
    int 21h
    pop ds
.done:
    ret

open_picture:               ; BX = file
    mov si, name_paint
    push bx
    mov di, program
    call find_program
    pop bx
    mov si, error_paint
    jc .complain
    mov di, tail+1
    mov al, ' '
    stosb
    mov si, bx
    call add_text
    mov byte [wait_after], 0
    jmp run_found
.complain:
    jmp message
error_paint db SELF, ' needs PAINT.COM for pictures. It is on the', 10, 'Entertainment Pack floppy (MidSoft).', 0

; The registers of the caller, as they lie on the stack
struc G_
.ax         resw 1
.bx         resw 1
.cx         resw 1
.dx         resw 1
.si         resw 1
.di         resw 1
.bp         resw 1
.ds         resw 1
.es         resw 1
.ip         resw 1
.cs         resw 1
.flags      resw 1
endstruc

RUN_NAME    equ 80
run_rest    dw 0
run_name    times RUN_NAME db 0

api:                        ; AH = what to do
    jmp short api_go
api_name    db 'VIKNA'
api_go:
    sti
    cld
    push es
    push ds
    push bp
    push di
    push si
    push dx
    push cx
    push bx
    push ax
    mov bp, sp
    push cs
    pop ds
    push cs
    pop es
    mov [guest_frame], bp
    and byte [bp+G_.flags], 0FEh
    cmp ah, (api_table.end-api_table)/2
    jae .bad
    mov bl, ah
    xor bh, bh
    shl bx, 1
    mov bx, [api_table+bx]
    mov [guest_call], bx
    cmp ah, 6               ; the others draw something
    je .drawn
    mov byte [guest_new], 1
.drawn:
    mov bx, [bp+G_.bx]
    call [guest_call]
    jmp .done
.bad:
    call api_carry
.done:
    pop ax
    pop bx
    pop cx
    pop dx
    pop si
    pop di
    pop bp
    pop ds
    pop es
    iret

api_table:
    dw api_info, api_desk, api_window, api_text, api_button, api_zone, api_event, api_message, api_confirm, api_ask
    dw api_fill, api_icon, api_painter, api_again, api_close, api_open, api_mouse, api_cells
.end:

api_carry:
    mov bp, [guest_frame]
    or byte [bp+G_.flags], 1
    ret

api_info:                   ; 0: AL = version, AH = kind of screen, BX = height of a letter, DH = the last row
    mov al, VERSION
    mov ah, [kind]
    mov [bp+G_.ax], ax
    mov ax, [height]
    mov [bp+G_.bx], ax
    mov al, [last_row]
    mov [bp+G_.dx+1], al
    ret

api_desk:                   ; 1: an empty screen
    call no_zones
    mov di, cells
    mov al, [last_row]
    mov ah, 80
    mul ah
    mov cx, ax
    mov al, [pattern]
    mov ah, DESK
    rep stosw
    mov cx, 80
    mov ax, STATUS*256+' '
    rep stosw
    ret

api_window:                 ; 2: title DS:SI, at DH, DL, BH rows and BL columns
    call api_copy
    push dx
    push bx
    call frame
    mov si, guest_text
    call title
    pop bx
    pop dx
    add dl, bl
    sub dl, 4
    call locate
    push di
    mov si, text_close
    mov ah, BUTTON
    call put
    mov bx, di
    pop di
    mov cx, 27
    jmp button_done

api_text:                   ; 3: DS:SI at DH, DL in the style AL. DL = where it ends.
    call locate
    mov ah, al
    mov ds, [bp+G_.ds]
.next:
    lodsb
    test al, al
    jz .end
    stosw
    inc byte [bp+G_.dx]
    jmp .next
.end:
    ret

api_button:                 ; 4: text DS:SI at DH, DL, means the key CX. DL = where it ends.
    mov al, BUTTON
    call locate
    push di
    push dx
    push cx
    call api_text
    pop cx
    pop dx
    push cs
    pop ds
    mov bx, di
    pop di
    jmp button_done

api_zone:                   ; 5: a click at DH, DL, in BH rows and BL columns, means CX
    jmp zone

api_event:                  ; 6: waits for a key or a click, up to CX ticks, or without an end when CX is 0FFFFh.
    cmp byte [guest_new], 0 ; AX = as from get_key, DH, DL = where, BL = 0 key, 1 left, 2 right, BH = how often. Or carry.
    je .shown
    mov byte [guest_new], 0
    call flush
.shown:
    call .clock
    mov [guest_since], ax
.look:
    mov ah, 1
    int 16h
    jz .mouse
    call get_key.key
    mov bp, [guest_frame]
    mov [bp+G_.ax], ax
    mov word [bp+G_.bx], 0
    ret
.mouse:
    mov word [button], 0
    call look_at_mouse
    mov bl, 1
    jnc .click
    mov word [button], 1
    call look_at_mouse
    mov bl, 2
    mov word [button], 0
    jnc .click
    mov bp, [guest_frame]
    mov cx, [bp+G_.cx]
    cmp cx, 0FFFFh
    je .wait
    call .clock
    sub ax, [guest_since]
    cmp ax, cx
    jae api_carry
.wait:
    hlt
    call .clock
    sub ax, [last_look]
    cmp ax, 90
    jb .look
    add [last_look], ax
    call look_for_dates
    jc .look
    call remind             ; over the window of the program, which has to draw itself again
    mov bp, [guest_frame]
    mov word [bp+G_.ax], CLICK_NONE
    mov word [bp+G_.bx], 1
    mov word [bp+G_.dx], 0
    ret
.click:
    mov bp, [guest_frame]
    mov [bp+G_.ax], ax
    mov bh, [clicks]
    mov [bp+G_.bx], bx
    mov ax, [click_at]
    mov [bp+G_.dx], ax
    ret
.clock:
    push ds
    mov ax, 40h
    mov ds, ax
    mov ax, [6Ch]
    pop ds
    ret

api_message:                ; 7: DS:SI, up to three lines
    call api_copy
    jmp message

api_confirm:                ; 8: question DS:SI. AL = 'Y', 'N' or 27
    call api_copy
    call confirm
    mov bp, [guest_frame]
    mov [bp+G_.ax], al
    ret

api_ask:                    ; 9: question DS:SI, answer DS:DI, which has 52 bytes. Carry when there is none.
    call api_copy
    push si
    mov si, di
    mov di, guest_answer
    mov cx, 51
    mov ds, [bp+G_.ds]
.in:
    lodsb
    stosb
    test al, al
    jz .there
    loop .in
.there:
    push cs
    pop ds
    mov byte [guest_answer+50], 0
    pop si
    mov di, guest_answer
    call ask
    jc api_carry
    mov bp, [guest_frame]
    mov si, guest_answer
    mov di, [bp+G_.di]
    mov es, [bp+G_.ds]
    mov cx, 52
    rep movsb
    ret

api_fill:                   ; 10: BH rows and BL columns at DH, DL with the character CL in the style CH
    mov ax, cx
    xor ch, ch
.row:
    call locate
    mov cl, bl
    rep stosw
    inc dh
    dec bh
    jnz .row
    ret

api_icon:                   ; 11: the picture AL, 6 wide and 3 high, at DH, DL. CL = 1 when it is chosen.
    call locate
    and cl, 1
    or cl, TILE
    mov ch, 18
    mul ch
    mov bl, cl
    mov cl, 4
    shl ah, cl              ; the ninth bit of the number
    or ah, bl
    mov bh, 3
.row:
    mov cx, 6
.tile:
    stosw
    inc al
    jnz .number
    or ah, 10h
.number:
    loop .tile
    add di, 2*(80-6)
    dec bh
    jnz .row
    ret

api_painter:                ; 12: DS:SI is called far for each cell in the style CANVAS: BX = its number, AL, ES = screen
    mov ax, [bp+G_.si]
    mov [painter], ax
    mov ax, [bp+G_.ds]
    mov [painter+2], ax
    ret

api_again:                  ; 13: BH rows and BL columns at DH, DL have to be drawn, even if the characters are the same
.row:
    call locate
    add di, shown-cells
    mov cl, bl
    xor ch, ch
    mov ax, 0FFFFh
    rep stosw
    inc dh
    dec bh
    jnz .row
    ret

api_close:                  ; 14: the screen is for a program without windows
    mov byte [guest], 2
    jmp close_screen

api_open:                   ; 15: and ours again
    mov byte [guest], 1
    jmp open_screen

api_mouse:                  ; 16: CX, DX = where it is, BL = buttons that are down now
    xor bx, bx
    cmp byte [mouse], 0
    je .none
%if VERSION = 1
.none:
    mov dx, PEN+5
    in al, dx
    and al, 1
    mov [bp+G_.bx], al
    call pen_at
    mov [bp+G_.cx], cx
    mov [bp+G_.dx], dx
    ret
%else
    mov ax, 3
    int 33h
    mov [bp+G_.cx], cx
    mov [bp+G_.dx], dx
.none:
    mov [bp+G_.bx], bx
    ret
%endif

api_cells:                  ; 17: characters and styles from DS:SI, for BH rows and BL columns at DH, DL
    mov ds, [bp+G_.ds]
.row:
    push cs
    pop ds
    call locate
    mov ds, [bp+G_.ds]
    mov cl, bl
    xor ch, ch
    rep movsw
    inc dh
    dec bh
    jnz .row
    ret

api_copy:                   ; the text of the caller at DS:SI to `guest_text`, which is then SI. Keeps the rest.
    push ax
    push cx
    push di
    mov di, guest_text
    mov cx, 258
    mov ds, [bp+G_.ds]
.next:
    lodsb
    stosb
    test al, al
    loopnz .next
    push cs
    pop ds
    mov byte [guest_text+259], 0
    mov si, guest_text
    pop di
    pop cx
    pop ax
    ret
