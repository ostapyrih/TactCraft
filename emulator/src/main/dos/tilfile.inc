; Reads .TIL files: pictures of 8 by 8 dots as a text. A line begins with the number of a picture, eight rows of
; . 1 2 3 follow, everything else is for people.

TILES_SIZE equ 2000h

tiles_begin:                ; `tiles` gets only the letters
    push es
    push ds
    pop es
    mov di, tiles
    mov cx, TILES_SIZE/2
    xor ax, ax
    rep stosw
    mov si, tile_font
    mov di, tiles+32*16
    mov cx, 95
.letter:
    push cx
    mov cx, 4
    rep movsw
    sub si, 8
    mov cx, 4
    rep movsw
    pop cx
    loop .letter
    pop es
    ret

tiles_read:                 ; the text at ES:SI up to DI, into `tiles`. Carry: AX = the line that is wrong
    mov word [tile_line], 0
.outside:
    call .line
    jc .good
    mov al, [es:si]
    sub al, '0'
    cmp al, 9
    ja .skip
    xor ax, ax
.digit:
    mov bl, [es:si]
    sub bl, '0'
    cmp bl, 9
    ja .numbered
    inc si
    mov dx, 10
    mul dx
    xor bh, bh
    add ax, bx
    cmp ax, 512
    jb .digit
    jmp .bad
.numbered:
    mov cl, 4
    shl ax, cl
    mov bx, ax
%ifdef LABELS
    call label_read
%endif
    add bx, tiles
    call .rest
    mov cx, 8
.row:
    push cx
.blank:
    call .line
    jc .wrong_row
    cmp byte [es:si], ' '
    jb .empty
    mov cx, 8
.dot:
    mov al, [es:si]
    inc si
    cmp al, '.'
    jne .colour
    mov al, '0'
.colour:
    sub al, '0'
    cmp al, 3
    ja .wrong_row
    shr al, 1
    rcl dl, 1
    shr al, 1
    rcl dh, 1
    loop .dot
    mov [bx], dl
    mov [bx+8], dh
    inc bx
    call .rest
    pop cx
    loop .row
    jmp .outside
.empty:
    call .rest
    jmp .blank
.skip:
    call .rest
    jmp .outside
.good:
    clc
    ret
.wrong_row:
    pop cx
.bad:
    mov ax, [tile_line]
    stc
    ret
.line:                      ; to the first letter of the next line. Carry at the end
    inc word [tile_line]
.space:
    cmp si, di
    cmc
    jc .ended
    cmp byte [es:si], ' '
    jne .there
    inc si
    jmp .space
.there:
    clc
.ended:
    ret
.rest:                      ; behind the end of the line
    cmp si, di
    jae .rested
    mov al, [es:si]
    inc si
    cmp al, 10
    jne .rest
.rested:
    ret

section .bss
tile_line   resw 1
tiles       resb TILES_SIZE
section .text
