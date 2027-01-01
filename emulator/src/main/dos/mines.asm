; MINESWEEPER for Vikna. By MidSoft, 1990.
; Build with: nasm -f bin mines.asm -o MINES.COM

cpu 8086
org 100h
%include "vikna.inc"

STRIDE      equ 18          ; the field has an edge around it
MINE        equ 1           ; bits of a place
OPEN        equ 2
FLAG        equ 4
EDGE        equ 8
CLICK       equ 400h
NEW         equ 2
OTHER       equ 3

start:
main:
    call new_game
.next:
    call draw
    mov cx, 9               ; the clock goes on
    call vk_event
    jc .next
    cmp ax, 27
    je .end
    cmp ax, 13Ch            ; F2
    je main
    cmp ax, 13Dh            ; F3
    je .other
    cmp ax, CLICK
    je .click
    mov di, [chosen]
    cmp ax, 148h
    je .up
    cmp ax, 150h
    je .down
    cmp ax, 14Bh
    je .left
    cmp ax, 14Dh
    je .right
    cmp ax, 13
    je .open
    cmp ax, ' '
    je .open
    or al, 20h
    cmp ax, 'f'
    je .flag
    jmp .next
.end:
    mov ax, 4C00h
    int 21h
.other:
    xor byte [level], 1
    jmp main
.up:
    sub di, STRIDE
    jmp .move
.down:
    add di, STRIDE
    jmp .move
.left:
    dec di
    jmp .move
.right:
    inc di
.move:
    test byte [field+di], EDGE
    jnz .next
    mov [chosen], di
    jmp .next
.click:
    push bx
    sub dx, [corner]
    mov al, dl              ; three columns each
    xor ah, ah
    mov cl, 3
    div cl
    mov cl, al
    mov al, STRIDE
    mul dh
    xor ch, ch
    add ax, cx
    add ax, STRIDE+1
    mov di, ax
    mov [chosen], di
    pop bx
    cmp bl, 2
    je .flag
.open:
    call open
    jmp .next
.flag:
    cmp byte [over], 0
    jne .next
    test byte [field+di], OPEN
    jnz .next
    xor byte [field+di], FLAG
    mov ax, -1
    test byte [field+di], FLAG
    jnz .count
    mov ax, 1
.count:
    add [left], ax
    jmp .next

new_game:
    mov di, field
    mov cx, STRIDE*STRIDE
    mov al, EDGE
    rep stosb
    mov al, 9
    mov word [left], 10
    cmp byte [level], 0
    je .small
    mov al, 16
    mov word [left], 40
.small:
    mov [side], al
    mov dh, al
    mov di, field+STRIDE+1
.row:
    mov cl, al
    xor ch, ch
    push ax
    push di
    xor al, al
    rep stosb
    pop di
    pop ax
    add di, STRIDE
    dec dh
    jnz .row
    mov word [chosen], STRIDE+1
    mov byte [over], 0
    mov byte [laid], 0
    mov word [seconds], 0
    ret

lay_mines:                  ; not at DI, nor beside it
    mov byte [laid], 1
    call ticks
    mov [began], ax
    xor [seed], ax
    mov cx, [left]
    mov ah, 0
    mov al, [level]
    mov cl, 10
    test al, al
    jz .mines
    mov cl, 40
.mines:
    xor ch, ch
.next:
    call .random
    mov bl, ah
    call .random
    mov al, STRIDE
    mul ah
    xor bh, bh
    add ax, bx
    add ax, STRIDE+1
    mov bx, ax
    test byte [field+bx], MINE
    jnz .next
    mov si, around          ; not where the player begins
.near:
    lodsw
    add ax, di
    cmp ax, bx
    je .next
    cmp si, around.end
    jb .near
    cmp bx, di
    je .next
    or byte [field+bx], MINE
    loop .next
    ret
.random:                    ; AH = 0 to side-1
    mov ax, [seed]
    mov dx, 25173
    mul dx
    add ax, 13849
    mov [seed], ax
    mov al, ah
    mul byte [side]
    ret

around      dw -STRIDE-1, -STRIDE, -STRIDE+1, -1, 1, STRIDE-1, STRIDE, STRIDE+1
.end:

count:                      ; AL = mines around DI
    push bx
    push si
    push cx
    mov si, around
    xor cl, cl
.next:
    lodsw
    mov bx, ax
    test byte [field+di+bx], MINE
    jz .none
    inc cx
.none:
    cmp si, around.end
    jb .next
    mov al, cl
    pop cx
    pop si
    pop bx
    ret

open:                       ; DI
    cmp byte [over], 0
    jne .done
    test byte [field+di], OPEN+FLAG
    jnz .done
    cmp byte [laid], 0
    jne .laid
    call lay_mines
.laid:
    or byte [field+di], OPEN
    test byte [field+di], MINE
    jz .spread
    mov byte [over], 1
    ret
.spread:                    ; what lies beside an empty place opens, until nothing changes
    xor dl, dl
    mov di, STRIDE+1
.place:
    test byte [field+di], OPEN
    jz .next
    call count
    test al, al
    jnz .next
    mov si, around
.near:
    lodsw
    mov bx, ax
    test byte [field+di+bx], OPEN+EDGE+FLAG
    jnz .known
    or byte [field+di+bx], OPEN
    mov dl, 1
.known:
    cmp si, around.end
    jb .near
.next:
    inc di
    cmp di, STRIDE*STRIDE
    jb .place
    test dl, dl
    jnz .spread
    mov di, STRIDE+1        ; is everything open but the mines?
.look:
    test byte [field+di], MINE+OPEN+EDGE
    jz .done
    inc di
    cmp di, STRIDE*STRIDE
    jb .look
    mov byte [over], 2
.done:
    ret

draw:
    cmp byte [laid], 0
    je .time
    cmp byte [over], 0
    jne .time
    call ticks
    sub ax, [began]
    xor dx, dx
    mov cx, 18
    div cx
    mov [seconds], ax
.time:
    call vk_desk
    mov al, [side]
    mov ah, 3
    mul ah
    mov bl, al
    add bl, 4
    cmp bl, 42
    jae .wide
    mov bl, 42
.wide:
    mov bh, [side]
    add bh, 5
    mov dh, [vk_last_row]
    sub dh, bh
    shr dh, 1
    mov dl, 80
    sub dl, bl
    shr dl, 1
    mov si, text_title
    call vk_window
    push dx
    inc dh
    inc dl
    inc dl
    mov cx, 13Ch
    mov si, text_new
    call vk_button
    inc dx
    mov cx, 13Dh
    mov si, text_small
    cmp byte [level], 0
    jne .level
    mov si, text_large
.level:
    call vk_button
    inc dx
    mov di, line
    mov si, text_mines
    call vk_add
    mov ax, [left]
    test ax, ax
    jns .positive
    xor ax, ax
.positive:
    push dx
    xor dx, dx
    call vk_number
    mov si, text_time
    call vk_add
    mov ax, [seconds]
    call vk_number
    pop dx
    mov si, line
    mov al, VK_PAPER
    call vk_print
    pop dx
    push dx
    add dh, bh
    sub dh, 2
    inc dx
    inc dx
    mov si, text_keys
    mov al, [over]
    test al, al
    mov al, VK_PAPER
    jz .say
    mov al, VK_RED
    mov si, text_lost
    cmp byte [over], 1
    je .say
    mov al, VK_GREEN
    mov si, text_won
.say:
    call vk_print
    pop dx
    add dh, 3
    mov al, [side]
    mov ah, 3
    mul ah
    sub bl, al
    shr bl, 1
    add dl, bl
    mov [corner], dx
    mov bh, [side]
    mov bl, al
    mov cx, CLICK
    call vk_zone
    mov di, STRIDE+1
    mov ch, [side]
.row:
    push di
    push dx
    mov cl, [side]
.place:
    call draw_place
    inc di
    add dl, 3
    dec cl
    jnz .place
    pop dx
    pop di
    add di, STRIDE
    inc dh
    dec ch
    jnz .row
    ret

draw_place:                 ; DI, at DX
    push bx
    push cx
    mov bl, [field+di]
    mov ax, VK_PAPER*256+' '
    test bl, OPEN
    jnz .open
    mov ah, VK_GREY+50h
    cmp byte [vk_kind], 2
    jae .edges
    mov al, 0FAh            ; without colours it has no edges
.edges:
    test bl, FLAG
    jz .no_flag
    mov al, 10h             ; a pennant
.no_flag:
    cmp byte [over], 0
    je .ready
    test bl, MINE
    jz .ready
    mov ax, VK_PAPER*256+0Fh
    jmp .ready
.open:
    test bl, MINE
    jz .number
    mov ax, VK_RED*256+0Fh
    jmp .ready
.number:
    call count
    mov ah, VK_PAPER
    test al, al
    mov cl, al
    mov al, 0FAh
    jz .ready
    mov al, cl
    push bx
    mov bx, styles
    xlat
    pop bx
    mov ah, al
    mov al, cl
    add al, '0'
.ready:
    cmp di, [chosen]
    jne .plain
    cmp byte [over], 0
    jne .plain
    mov ah, VK_INK
.plain:
    mov [cells+2], ax
    mov al, ' '
    mov [cells], ax
    mov [cells+4], ax
    cmp ah, VK_GREY+50h
    jne .flat
    or byte [cells+1], 20h
    or byte [cells+5], 80h
.flat:
    mov si, cells
    mov bx, 1*256+3
    call vk_cells
    pop cx
    pop bx
    ret

ticks:
    push cx
    push dx
    xor ah, ah
    int 1Ah
    mov ax, dx
    pop dx
    pop cx
    ret

styles      db VK_PAPER, VK_BLUE, VK_GREEN, VK_RED, VK_BLUE, VK_RED, VK_GREEN, VK_PAPER, VK_PAPER
level       db 0
seed        dw 1990
text_title  db 'Minesweeper', 0
text_new    db ' New (F2) ', 0
text_large  db ' 16x16 ', 0
text_small  db ' 9x9 ', 0
text_mines  db ' Mines ', 0
text_time   db '  Time ', 0
text_keys   db 'Enter opens, F or right button: flag', 0
text_lost   db 'Boom! That was one of them.', 0
text_won    db 'Done. All mines found!', 0

section .bss
side        resb 1
over        resb 1          ; 1 lost, 2 won
laid        resb 1          ; the mines are laid after the first step
chosen      resw 1
left        resw 1
began       resw 1
seconds     resw 1
corner      resw 1
cells       resw 3
line        resb 40
field       resb STRIDE*STRIDE
