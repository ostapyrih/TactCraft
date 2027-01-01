; A picture of 16 colours in a window of Vikna: COLUMNS bytes wide, LINES high, at `canvas`: four planes, blue first.
; A CGA card shows it in black, white and dots between, and only every second line, because its points are that high.
; Call canvas_measure first. Include it between code and data, after COLUMNS and LINES.
; Characters below CANVAS_CELL in the style VK_CANVAS are cells in that colour.

CANVAS_CELL equ 80h
PLANE       equ COLUMNS*LINES

canvas_measure:             ; sets `canvas_lines`, the lines of the picture in one row of characters
    mov ax, [vk_height]
    cmp byte [vk_kind], 2
    jae .set
    shl ax, 1
.set:
    mov [canvas_lines], ax
    ret
canvas_lines dw 16

canvas_cga:                 ; as below, for two colours
    mov cx, bx
    mov ch, al
    mov ax, bx
    mov cl, 80
    div cl                  ; AL = row, AH = column
    mov bl, ah
    xor bh, bh
    mov cl, al
    xor ah, ah
    push cx
    mov cx, 320
    mul cx
    pop cx
    add ax, bx
    mov di, ax
    cmp ch, CANVAS_CELL
    jb .colour
    mov al, cl
    sub al, [canvas_at+1]
    mul byte [canvas_lines]
    mov dx, COLUMNS
    mul dx
    sub bl, [canvas_at]
    add ax, bx
    add ax, canvas
    mov si, ax
    mov cx, 8
.line:                      ; the darker one of two lines
    mov ah, [si+PLANE]
    mov al, [si+PLANE*3]
    call .shade
    mov dl, al
    mov ah, [si+COLUMNS+PLANE]
    mov al, [si+COLUMNS+PLANE*3]
    call .shade
    and al, dl
    call .store
    add si, COLUMNS*2
    loop .line
    retf
.colour:
    mov bl, ch
    mov cx, 8
.fill:
    xor ax, ax
    test bl, 8              ; bright
    jz .dark
    dec al
.dark:
    test bl, 2              ; green
    jz .shown
    dec ah
.shown:
    call .shade
    call .store
    loop .fill
    retf
.store:                     ; AL to the next line of the screen
    mov [es:di], al
    xor di, 2000h
    test di, 2000h
    jnz .same
    add di, 80
.same:
    ret
.shade:                     ; AL = points that are bright, AH = green: both white, one of them every second point
    mov dh, al
    xor dh, ah
    and al, ah
    mov ah, 55h
    test cl, 1
    jz .dots
    mov ah, 0AAh
.dots:
    and dh, ah
    or al, dh
    ret

canvas_painter:             ; called by Vikna
    push cs
    pop ds
    cld
    cmp byte [vk_kind], 2
    jb canvas_cga
    mov ch, al
    mov ax, bx
    mov cl, 80
    div cl                  ; AL = row, AH = column
    mov cl, ah
    push cx
    mov cl, al
    mul byte [vk_height]
    mov bx, 80
    mul bx
    mov di, ax
    mov al, cl              ; AL = row
    pop cx
    mov bl, cl
    xor bh, bh
    add di, bx              ; DI = on the screen
    cmp ch, CANVAS_CELL
    jb .colour
    sub al, [canvas_at+1]
    mul byte [vk_height]
    push di
    mov di, COLUMNS
    mul di
    pop di
    sub bl, [canvas_at]
    add ax, bx
    add ax, canvas
    mov si, ax
    mov dx, 3CEh
    mov ax, 1               ; the points come from here
    out dx, ax
    mov dl, 0C4h
    mov ax, 102h
.plane:
    out dx, ax
    push ax
    push si
    push di
    mov cx, [vk_height]
.line:
    lodsb
    stosb
    add si, COLUMNS-1
    add di, 79
    loop .line
    pop di
    pop si
    pop ax
    add si, PLANE
    shl ah, 1
    cmp ah, 10h
    jb .plane
    retf
.colour:
    mov dx, 3CEh
    mov ah, ch
    mov al, 0
    out dx, ax
    mov ax, 0F01h
    out dx, ax
    mov dl, 0C4h
    mov ax, 0F02h
    out dx, ax
    mov cx, [vk_height]
.fill:
    stosb
    add di, 79
    loop .fill
    retf

canvas_place:               ; CX, DX = point. DI = its byte, AH = its bit. Carry when it is outside. Keeps the rest.
    cmp cx, COLUMNS*8
    cmc
    jc .done
    cmp dx, LINES
    cmc
    jc .done
    push cx
    push dx
    mov ax, COLUMNS
    mul dx
    mov di, ax
    mov ax, cx
    shr ax, 1
    shr ax, 1
    shr ax, 1
    add di, ax
    add di, canvas
    and cl, 7
    mov ah, 80h
    shr ah, cl
    pop dx
    pop cx
    clc
.done:
    ret

canvas_point:               ; CX, DX in the colour `ink`, or in the opposite one with `flip`. Keeps everything.
    push ax
    push bx
    push di
    call canvas_place
    jc .done
    mov bl, [ink]
    mov bh, 4
    cmp byte [flip], 0
    jne .flip
.plane:
    or [di], ah
    shr bl, 1
    jc .set
    xor [di], ah
.set:
    add di, PLANE
    dec bh
    jnz .plane
    jmp .done
.flip:
    xor [di], ah
    add di, PLANE
    dec bh
    jnz .flip
.done:
    pop di
    pop bx
    pop ax
    ret

canvas_look:                ; AL = colour of CX, DX. Carry when it is outside. Keeps the rest, but AH.
    push bx
    push di
    call canvas_place
    jc .done
    xor al, al
    mov bl, 1
.plane:
    test [di], ah
    jz .off
    or al, bl
.off:
    add di, PLANE
    shl bl, 1
    cmp bl, 10h
    jb .plane
    clc
.done:
    pop di
    pop bx
    ret

canvas_thick:               ; a line of three points width
    mov byte [thick], 1
    call canvas_line
    mov byte [thick], 0
    ret

canvas_dot:                 ; one point, or a block of three by three
    cmp byte [thick], 0
    je canvas_point
    push bx
    push cx
    push dx
    dec dx
    mov bh, 3
.row:
    push cx
    dec cx
    mov bl, 3
.point:
    call canvas_point
    inc cx
    dec bl
    jnz .point
    pop cx
    inc dx
    dec bh
    jnz .row
    pop dx
    pop cx
    pop bx
    ret

canvas_line:                ; from [x0], [y0] to CX, DX. Keeps those.
    push ax
    push bx
    push cx
    push dx
    push si
    push di
    push bp
    mov [x1], cx
    mov [y1], dx
    mov word [step_x], 1
    mov si, cx
    sub si, [x0]
    jns .right
    neg si
    neg word [step_x]
.right:                     ; SI = how far to the side
    mov word [step_y], 1
    mov di, dx
    sub di, [y0]
    jns .down
    neg di
    neg word [step_y]
.down:                      ; DI = how far down
    mov bp, si
    sub bp, di              ; the error
    mov cx, [x0]
    mov dx, [y0]
.next:
    call canvas_dot
    cmp cx, [x1]
    jne .go
    cmp dx, [y1]
    je .done
.go:
    mov bx, bp
    shl bx, 1
    mov ax, bx
    add ax, di
    jle .no_x               ; twice the error > -down
    sub bp, di
    add cx, [step_x]
.no_x:
    cmp bx, si
    jge .next
    add bp, si
    add dx, [step_y]
    jmp .next
.done:
    pop bp
    pop di
    pop si
    pop dx
    pop cx
    pop bx
    pop ax
    ret

ink         db 0
thick       db 0
flip        db 0

section .bss
canvas_at   resw 1          ; row and column of its corner
canvas_rows resb 1
x0          resw 1
y0          resw 1
x1          resw 1
y1          resw 1
step_x      resw 1
step_y      resw 1
section .text
