; SOLITAIRE for Vikna. By MidSoft, 1990.
; Build with: nasm -f bin cards.asm -o CARDS.COM
;
; A card is 1 to 13 for ace to king, and 16 times its suit: hearts, diamonds, clubs, spades. Two piles are chosen one
; after the other; the program finds which cards can go from the first to the second.

cpu 8086
org 100h
%include "vikna.inc"

STOCK       equ 0
WASTE       equ 1
HOME        equ 2           ; four piles
TABLE       equ 6           ; seven
PILES       equ 13
P_COUNT     equ 0
P_HIDDEN    equ 1           ; so many of them lie on their faces
P_CARDS     equ 2
PILE        equ 32
WIDTH       equ 9
CLICK       equ 400h
NONE        equ 0FFh

start:
main:
    xor ah, ah
    int 1Ah
    mov [seed], dx
deal:
    mov di, piles
    mov cx, PILES*PILE
    xor al, al
    rep stosb
    mov byte [chosen], NONE
    mov byte [won], 0
    mov di, deck
    xor bl, bl
.suit:
    mov cx, 13
    mov al, bl
.card:
    inc ax
    stosb
    loop .card
    add bl, 16
    cmp bl, 64
    jb .suit
    mov cx, 51              ; shuffle
.shuffle:
    mov ax, [seed]
    mov dx, 25173
    mul dx
    add ax, 13849
    mov [seed], ax
    mov dx, cx
    inc dx
    mul dx                  ; DX = 0 to CX
    mov si, dx
    mov di, cx
    mov al, [deck+si]
    xchg al, [deck+di]
    mov [deck+si], al
    loop .shuffle
    mov si, deck
    mov bx, piles+TABLE*PILE
    mov cx, 1
.pile:
    push cx
    mov [bx+P_COUNT], cl
    mov [bx+P_HIDDEN], cl
    dec byte [bx+P_HIDDEN]
    lea di, [bx+P_CARDS]
    rep movsb
    pop cx
    add bx, PILE
    inc cx
    cmp cx, 7
    jbe .pile
    mov cx, 24
    mov [piles+P_COUNT], cl
    mov [piles+P_HIDDEN], cl
    mov di, piles+P_CARDS
    rep movsb

next:
    call draw
    call vk_wait
    cmp ax, 27
    je .end
    cmp ax, 13Ch
    je deal
    cmp ah, 4
    je .click
    test ah, ah
    jnz .none
    cmp al, ' '
    je .stock
    mov ah, WASTE
    cmp al, '0'
    je .pile
    mov ah, NONE            ; to the piles above, whichever fits
    cmp al, 13
    je .home
    sub al, '1'
    cmp al, 7
    jae .none
    mov ah, al
    add ah, TABLE
.pile:
    mov al, ah
    xor bx, bx
    jmp .choose
.none:
    mov byte [chosen], NONE
    jmp next
.end:
    mov ax, 4C00h
    int 21h
.click:
    cmp bl, 2               ; the right button sends it up, too
    jne .left
    mov [chosen], al
    jmp .home
.left:
    test al, al
    jnz .choose
.stock:
    mov byte [chosen], NONE
    call turn
    jmp next
.choose:                    ; AL = pile
    mov ah, [chosen]
    cmp ah, NONE
    je .first
    cmp ah, al
    je .home                ; twice the same
    mov byte [chosen], NONE
    mov dl, al
    mov al, ah
    call move
    jnc .check
    mov al, dl              ; it did not fit: perhaps this is the first one
.first:
    call pile_of
    cmp byte [bx+P_COUNT], 0
    je next
    mov [chosen], al
    jmp next
.home:
    mov al, [chosen]
    mov byte [chosen], NONE
    cmp al, NONE
    je next
    cmp al, HOME
    jb .up
    cmp al, TABLE
    jb next
.up:
    mov dl, HOME
.try:
    push ax
    call move
    pop ax
    jnc .check
    inc dx
    cmp dl, TABLE
    jb .try
    jmp next
.check:
    mov al, [piles+HOME*PILE]
    add al, [piles+(HOME+1)*PILE]
    add al, [piles+(HOME+2)*PILE]
    add al, [piles+(HOME+3)*PILE]
    cmp al, 52
    jne next
    mov byte [won], 1
    jmp next

pile_of:                    ; AL = number, kept. BX = pile
    push ax
    mov bl, PILE
    mul bl
    mov bx, ax
    add bx, piles
    pop ax
    ret

turn:                       ; the next card of the stock, or all again
    mov si, piles
    mov di, piles+WASTE*PILE
    mov bl, [si]
    xor bh, bh
    test bl, bl
    jz .again
    mov al, [si+bx+P_CARDS-1]
    dec byte [si]
    dec byte [si+P_HIDDEN]
    mov bl, [di]
    mov [di+bx+P_CARDS], al
    inc byte [di]
    ret
.again:
    mov cl, [di]
    xor ch, ch
    mov [si], cl
    mov [si+P_HIDDEN], cl
    mov byte [di], 0
    jcxz .done
    add di, P_CARDS
    add di, cx
    add si, P_CARDS
.back:
    dec di
    mov al, [di]
    mov [si], al
    inc si
    loop .back
.done:
    ret

move:                       ; AL = from, DL = to, kept. Carry when nothing fits.
    call pile_of
    mov si, bx
    mov ah, al
    mov al, dl
    call pile_of
    mov di, bx
    mov [target], al
    mov cl, [si+P_COUNT]
    xor ch, ch
    jcxz .no
    mov bx, cx              ; the last card, or from a table pile any that can be seen
    dec bx
    cmp al, TABLE
    jb .test
    cmp ah, TABLE
    jb .test
    mov bl, [si+P_HIDDEN]
    xor bh, bh
.test:
    call fits
    jnc .go
    inc bx
    cmp bx, cx
    jb .test
.no:
    stc
    ret
.go:
    cmp al, TABLE           ; a king that lies at the bottom does not go to another empty pile
    jb .take
    test bx, bx
    jnz .take
    cmp byte [di], 0
    jne .take
    cmp ah, TABLE
    jae .no
.take:
    push dx
    sub cx, bx              ; so many
    sub [si+P_COUNT], cl
    push si
    lea si, [si+bx+P_CARDS]
    mov bl, [di]
    xor bh, bh
    add [di], cl
    lea di, [di+bx+P_CARDS]
    rep movsb
    pop si
    mov al, [si+P_COUNT]    ; what is under it turns over
    test al, al
    jz .empty
    cmp [si+P_HIDDEN], al
    jb .done
    dec ax
    mov [si+P_HIDDEN], al
    jmp .done
.empty:
    mov [si+P_HIDDEN], al
.done:
    pop dx
    clc
    ret

fits:                       ; card BX of pile SI onto pile DI? Carry when not. Keeps everything.
    push ax
    push bx
    mov ah, [si+bx+P_CARDS]
    mov bl, [di]
    xor bh, bh
    cmp byte [target], TABLE
    jae .table
    cmp byte [target], HOME
    jb .no
    test bx, bx
    jnz .on_home
    mov al, ah
    and al, 15
    cmp al, 1
    jne .no
    jmp .yes
.on_home:
    mov al, [di+bx+P_CARDS-1]
    inc ax
    cmp al, ah
    jne .no
    jmp .yes
.table:
    test bx, bx
    jnz .on_table
    mov al, ah
    and al, 15
    cmp al, 13
    jne .no
    jmp .yes
.on_table:
    mov al, [di+bx+P_CARDS-1]
    mov bl, al
    xor bl, ah
    test bl, 32             ; red and black in turn
    jz .no
    and ax, 0F0Fh
    dec ax
    cmp al, ah
    jne .no
.yes:
    clc
    jmp .done
.no:
    stc
.done:
    pop bx
    pop ax
    ret

; ---- The picture ----

draw:
    call vk_desk
    xor dx, dx
    mov bh, 1
    mov bl, 80
    mov si, text_title
    mov cx, VK_INK*256+' '
    call vk_fill
    mov dl, 1
    mov al, VK_INK
    call vk_print
    mov dl, 58
    mov cx, 13Ch
    mov si, text_new
    call vk_button
    inc dx
    mov cx, 27
    mov si, text_exit
    call vk_button
    mov dh, [vk_last_row]
    mov dl, 1
    mov si, text_help
    cmp byte [won], 0
    je .help
    mov si, text_won
.help:
    mov al, VK_STATUS
    call vk_print
    xor al, al
.pile:
    push ax
    call draw_pile
    pop ax
    inc ax
    cmp al, PILES
    jb .pile
    ret

draw_pile:                  ; AL
    mov [now], al
    call pile_of
    mov dh, 1
    cmp al, TABLE
    jb .above
    mov dh, 6
    sub al, TABLE
    jmp .column
.above:
    cmp al, HOME
    jb .column
    inc ax                  ; a gap
.column:
    mov dl, WIDTH+1
    mul dl
    add al, 6
    mov dl, al
    mov al, [now]
    mov ah, CLICK/256
    mov [means], ax
    mov cl, [bx+P_COUNT]
    xor ch, ch
    test cx, cx
    jnz .some
    push dx                 ; only where it would be
    mov al, VK_DESK
    mov si, corners
    call vk_print
    pop dx
    push dx
    add dl, 6
    mov si, corners+4
    call vk_print
    pop dx
    push dx
    add dh, 4
    mov si, corners+8
    call vk_print
    pop dx
    push dx
    add dx, 4*256+6
    mov si, corners+12
    call vk_print
    pop dx
    jmp .zone
.some:
    cmp byte [now], TABLE
    jae .fan
    mov al, [bx+P_HIDDEN]
    mov si, card_back
    test al, al
    jnz .whole
    push bx
    add bx, cx
    mov al, [bx+P_CARDS-1]
    pop bx
    jmp draw_card
.whole:
    mov byte [style], VK_PAPER
    mov ch, 5
    push dx
.line:
    call draw_line
    inc dh
    dec ch
    jnz .line
    pop dx
.zone:
    mov bx, 5*256+WIDTH
    mov cx, [means]
    jmp vk_zone
.fan:
    mov al, [vk_last_row]   ; how many lines there are for the cards but the last
    sub al, 6+5
    xor si, si              ; the first one that is shown
    mov ah, cl
    dec ah
    sub ah, al
    jbe .card
    mov al, ah
    xor ah, ah
    mov si, ax              ; what lies at the bottom is left out
.card:
    mov ax, si
    inc ax
    cmp ax, cx
    jb .covered
    push bx
    add bx, si
    mov al, [bx+P_CARDS]
    pop bx
    jmp draw_card
.covered:
    push cx
    push si
    mov ax, si
    cmp al, [bx+P_HIDDEN]
    mov byte [style], VK_PAPER
    mov si, card_back
    jb .line_of
    mov si, ax
    push bx
    add bx, si
    mov al, [bx+P_CARDS]
    pop bx
    call prepare
    mov si, card
.line_of:
    call draw_line
    push bx
    mov bx, 1*256+WIDTH
    mov cx, [means]
    call vk_zone
    pop bx
    pop si
    pop cx
    inc dh
    inc si
    jmp .card

draw_line:                  ; SI = 9 characters, at DX. SI goes on.
    push ax
    push bx
    push cx
    push di
    mov di, cells
    mov cx, WIDTH
    mov ah, [style]
.next:
    lodsb
    stosw
    loop .next
    push si
    mov si, cells
    mov bx, 1*256+WIDTH
    call vk_cells
    pop si
    pop di
    pop cx
    pop bx
    pop ax
    ret

prepare:                    ; AL = card: its lines go to `card`, its style to `style`
    push ax
    push cx
    push si
    push di
    push ax
    mov si, card_front
    mov di, card
    mov cx, 5*WIDTH
    rep movsb
    pop ax
    mov ah, al
    mov byte [style], VK_RED
    test al, 32
    jz .red
    mov byte [style], VK_PAPER
.red:
    mov cl, 4
    shr al, cl
    add al, 3               ; the BIOS has the suits from 3 on
    mov [card+2*WIDTH+4], al
    mov cl, al
    mov al, ah
    and ax, 15
    dec ax
    shl ax, 1
    mov si, ax
    mov ax, [names+si]
    mov [card+1], ax
    mov [card+3], cl
    mov [card+4*WIDTH+6], ax
    mov [card+4*WIDTH+5], cl
    mov al, [now]
    cmp al, [chosen]
    jne .done
    mov byte [style], VK_INK
.done:
    pop di
    pop si
    pop cx
    pop ax
    ret

draw_card:                  ; AL, all of it, at DX
    call prepare
    mov si, card
    mov ch, 5
    push dx
.line:
    call draw_line
    inc dh
    dec ch
    jnz .line
    pop dx
    mov bx, 5*256+WIDTH
    mov cx, [means]
    jmp vk_zone

seed        dw 0
names       db 'A 2 3 4 5 6 7 8 9 10J Q K '
; Five lines for each kind of card
card_front  db 0DAh, 0C4h, 0C4h, 0C4h, 0C4h, 0C4h, 0C4h, 0C4h, 0BFh
%rep 3
            db 0B3h, '       ', 0B3h
%endrep
            db 0C0h, 0C4h, 0C4h, 0C4h, 0C4h, 0C4h, 0C4h, 0C4h, 0D9h
corners     db 0DAh, 0C4h, 0C4h, 0, 0C4h, 0C4h, 0BFh, 0, 0C0h, 0C4h, 0C4h, 0, 0C4h, 0C4h, 0D9h, 0
card_back   db 0DAh, 0B1h, 0B1h, 0B1h, 0B1h, 0B1h, 0B1h, 0B1h, 0BFh
%rep 3
            db 0B3h, 0B1h, 0B1h, 0B1h, 0B1h, 0B1h, 0B1h, 0B1h, 0B3h
%endrep
            db 0C0h, 0B1h, 0B1h, 0B1h, 0B1h, 0B1h, 0B1h, 0B1h, 0D9h
text_title  db 'Solitaire', 0
text_new    db ' New (F2) ', 0
text_exit   db ' Exit ', 0
text_help   db 'Click a pile, then where it goes; twice or right: up. Keys: Space 0 1-7 Enter', 0
text_won    db 'You have won! F2 deals again.', 0

section .bss
target        resb 1
now         resb 1
chosen      resb 1
won         resb 1
style       resb 1
means       resw 1
cells       resw WIDTH
card        resb 5*WIDTH
deck        resb 52
piles       resb PILES*PILE
