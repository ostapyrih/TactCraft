; TILES: draws the pictures of games for the 8-bit console. TILES CAVES opens CAVES.TIL, a text that EDIT can
; change, too, and that GBASIC and ASM65 read. A picture has 8 by 8 dots: nothing or one of three colours.
; Needs a CGA, EGA or VGA card. A mouse helps, but the keys are enough.
; Build with emulator/tools/build_dos.sh.

cpu 8086
org 100h
%define LABELS
%define FILE_KIND 'TIL'

GRID_X      equ 8           ; the large picture: 8 by 8 cells of 12 by 12 points
GRID_Y      equ 20
PAGE_X      equ 120         ; all 256 pictures of a page: 16 by 16, 12 by 9 points apart
PAGE_Y      equ 20
TRY_X       equ 8           ; the picture nine times next to each other
TRY_Y       equ 124
INK_X       equ 40          ; the four colours
INK_Y       equ 124
SCREEN      equ 0B800h
LABEL       equ 16

start:
    cld
    mov sp, stack_top
    mov di, bss_begin
    mov cx, stack_top-256
    sub cx, di
    xor al, al
    rep stosb
    call file_named
    mov ah, 0Fh
    int 10h
    mov [old_mode], al
    cmp al, 7
    mov dx, msg_card
    je quit_with

    call tiles_begin
    call file_load
    jc .new
    xor si, si
    call tiles_read
    push cs
    pop es
    jnc .ready
    jmp file_wrong
.new:
    mov si, starter
    mov di, starter_end
    call tiles_read
    mov byte [is_new], 1
.ready:
    mov bx, tiles+257*16    ; the first thing that moves, or else of the background
    mov dx, 257
.first:
    mov cx, 8
    mov di, bx
    xor ax, ax
    repe scasw
    jne .there
    inc dx
    add bx, 16
    cmp bx, tiles+512*16
    jb .first
    mov dx, 1
.there:
    mov [picture], dx
    mov byte [ink], 2
    mov ax, 4
    int 10h
    mov ah, 0Bh             ; black, cyan, magenta, white
    mov bx, 101h
    int 10h
    mov ax, 3533h           ; a mouse?
    int 21h
    mov ax, es
    push cs
    pop es
    or ax, bx
    jz .no_mouse
    xor ax, ax
    int 33h
    inc ax
    jnz .no_mouse
    inc byte [mouse]
.no_mouse:
    call draw_all
    mov si, msg_new
    cmp byte [is_new], 0
    jne .greet
    mov si, msg_empty
.greet:
    call say

; ---- What the user does ----

loop_:
    call mouse_moves
    mov ah, 1
    int 16h
    jnz .key
    hlt
    jmp loop_
.key:
    xor ah, ah
    int 16h
    push ax
    call pointer_off
    mov si, msg_empty
    call say
    pop ax
    mov bx, keys
.look:
    mov cx, [bx]
    jcxz loop_
    test ch, ch             ; a scan code, or else a letter
    jz .letter
    cmp ah, ch
    je .this
    jmp .other
.letter:
    push ax
    cmp al, 'A'
    jb .small
    cmp al, 'Z'
    ja .small
    add al, 20h
.small:
    cmp al, cl
    pop ax
    je .this
.other:
    add bx, 4
    jmp .look
.this:
    call [bx+2]
    jmp loop_

keys:
    dw 4800h, k_up, 5000h, k_down, 4B00h, k_left, 4D00h, k_right
    dw 4900h, k_before, 5100h, k_after, 4700h, k_row_before, 4F00h, k_row_after
    dw 0F00h, k_page, 3C00h, save, 0100h, k_quit, 5300h, k_clear
    dw ' ', k_dot, '.', k_0, '0', k_0, '1', k_1, '2', k_2, '3', k_3
    dw 'x', k_mirror, 'y', k_flip, 'r', k_turn, 'c', k_copy, 'v', k_paste, 'u', k_undo, 'n', k_name, 0

k_up:
    mov al, -8
    jmp step
k_down:
    mov al, 8
    jmp step
k_left:
    mov al, -1
    jmp step
k_right:
    mov al, 1
step:
    push ax
    call draw_cursor
    pop ax
    add al, [cursor]
    and al, 63
    mov [cursor], al
    jmp draw_cursor

k_before:
    mov ax, -1
    jmp other
k_after:
    mov ax, 1
    jmp other
k_row_before:
    mov ax, -16
    jmp other
k_row_after:
    mov ax, 16
    jmp other
k_page:
    mov ax, 256
other:                      ; the picture AX further
    add ax, [picture]
    and ax, 511
go_to:                      ; the picture AX
    push ax
    call draw_frame
    pop ax
    mov dx, ax
    xchg dx, [picture]
    mov byte [undo_there], 0
    cmp dh, ah
    je .same_page
    call draw_page
    call draw_title
.same_page:
    call draw_frame
    jmp draw_picture

k_0:
    xor al, al
    jmp paint
k_1:
    mov al, 1
    jmp paint
k_2:
    mov al, 2
    jmp paint
k_3:
    mov al, 3
paint:
    push ax
    call draw_ink_frame
    pop ax
    mov [ink], al
    call draw_ink_frame
k_dot:
    call remember
    mov al, [cursor]
    mov ah, [ink]
    call set_dot
    jmp draw_dot

tile_at:                    ; BX = the picture in memory. Keeps the rest
    mov bx, [picture]
    shl bx, 1
    shl bx, 1
    shl bx, 1
    shl bx, 1
    add bx, tiles
    ret

remember:                   ; for U
    mov byte [changed], 1
    mov byte [undo_there], 1
    call tile_at
    mov si, bx
    mov di, undo
    mov cx, 8
    rep movsw
    ret

set_dot:                    ; AL = place, AH = colour
    call tile_at
    mov cl, al
    mov dl, al
    shr dl, 1
    shr dl, 1
    shr dl, 1
    xor dh, dh
    add bx, dx
    and cl, 7
    mov dl, 80h
    shr dl, cl
    mov dh, dl
    not dh
    and [bx], dh
    and [bx+8], dh
    shr ah, 1
    jnc .low
    or [bx], dl
.low:
    shr ah, 1
    jnc .high
    or [bx+8], dl
.high:
    ret
dot:                        ; AL = place: AL = colour. Changes AH, BX, CX, DX
    call tile_at
    mov cl, al
    shr al, 1
    shr al, 1
    shr al, 1
    xor ah, ah
    add bx, ax
    and cl, 7
    inc cl
    mov dx, [bx]
    mov dh, [bx+8]
    xor al, al
    rol dh, cl
    rcl al, 1
    rol dl, cl
    rcl al, 1
    ret

k_clear:
    call remember
    call tile_at
    mov di, bx
    mov cx, 8
    xor ax, ax
    rep stosw
    jmp draw_changed
k_copy:
    call tile_at
    mov si, bx
    mov di, copied
    mov cx, 8
    rep movsw
    mov byte [have_copy], 1
    mov si, msg_copied
    jmp say
k_paste:
    cmp byte [have_copy], 0
    je k_nothing
    call remember
    mov si, copied
    jmp from_si
k_undo:
    cmp byte [undo_there], 0
    je k_nothing
    call tile_at
    mov si, undo
    mov cx, 8
.swap:
    mov ax, [si]
    xchg ax, [bx]
    mov [si], ax
    inc si
    inc si
    inc bx
    inc bx
    loop .swap
    jmp draw_changed
k_nothing:
    ret
from_si:
    call tile_at
    mov di, bx
    mov cx, 8
    rep movsw
    jmp draw_changed

k_mirror:
    mov dx, 7               ; the new place is the old one, exclusive or DX
    jmp turned
k_flip:
    mov dx, 38h
    jmp turned
k_turn:
    mov dx, 8000h
turned:
    mov [way], dx
    call remember
    xor al, al
.dot:                       ; the picture as 64 colours
    push ax
    call dot
    mov dl, al
    pop ax
    mov bl, al
    xor bh, bh
    mov [dots+bx], dl
    inc al
    cmp al, 64
    jb .dot
    xor al, al
.put:
    mov bl, al
    mov dx, [way]
    test dh, dh
    js .quarter
    xor bl, dl
    jmp .from
.quarter:                   ; column c, row r comes from column r, row 7 - c
    mov bl, al
    and bl, 7
    xor bl, 7
    shl bl, 1
    shl bl, 1
    shl bl, 1
    mov cl, al
    shr cl, 1
    shr cl, 1
    shr cl, 1
    or bl, cl
.from:
    xor bh, bh
    mov ah, [dots+bx]
    push ax
    call set_dot
    pop ax
    inc al
    cmp al, 64
    jb .put
    jmp draw_changed

; ---- Names ----

label_at:                   ; BX = the name of the picture in memory
    mov bx, [picture]
    shl bx, 1
    shl bx, 1
    shl bx, 1
    shl bx, 1
    add bx, labels
    ret

label_read:                 ; for tiles_read: what stands behind the number, at ES:SI; BX = number * 16. Keeps BX
    push di
    push bx
    lea di, [bx+labels]
    mov cx, LABEL-1
.blank:
    cmp byte [es:si], ' '
    jne .next
    inc si
    jmp .blank
.next:
    mov al, [es:si]
    cmp al, ' '
    jb .end
    mov [di], al
    inc si
    inc di
    loop .next
.end:
    mov byte [di], 0
    pop bx
    pop di
    ret

k_name:
    mov si, msg_name
    call say
    call label_at
    mov di, bx
    xor cx, cx
    mov byte [bx], 0
.show:
    push cx
    push di
    mov byte [di], '_'
    mov byte [di+1], 0
    call label_at
    mov si, bx
    mov ax, 10*256+192
    call write_line
    pop di
    pop cx
    mov byte [di], 0
    xor ah, ah
    int 16h
    cmp al, 13
    je .done
    cmp al, 27
    je .done
    cmp al, 8
    je .back
    cmp al, ' '
    jb .show
    cmp al, 7Eh
    ja .show
    cmp cx, LABEL-2
    jae .show
    mov [di], al
    inc di
    inc cx
    jmp .show
.back:
    jcxz .show
    dec di
    dec cx
    jmp .show
.done:
    mov byte [di], 0
    mov byte [changed], 1
    mov si, msg_empty
    call say
    jmp draw_number

; ---- The mouse ----

mouse_moves:
    cmp byte [mouse], 0
    je .none
    mov ax, 3
    int 33h
    shr cx, 1
    cmp cx, [mouse_x]
    jne .moved
    cmp dx, [mouse_y]
    jne .moved
    cmp byte [pointer], 0
    je .moved
    test bl, 3
    jnz .pressed
    mov byte [held], 0
.none:
    ret
.moved:
    push bx
    push cx
    push dx
    call pointer_off
    pop dx
    pop cx
    pop bx
    mov [mouse_x], cx
    mov [mouse_y], dx
    push bx
    call .do
    pop bx
    test bl, 3
    jnz pointer_on
    mov byte [held], 0
    jmp pointer_on
.pressed:
    cmp byte [held], 0
    jne .none
    push bx
    call pointer_off
    pop bx
    call .do
    jmp pointer_on
.do:                        ; with the buttons BL
    test bl, 3
    jz .none
    mov ax, [mouse_x]
    sub ax, GRID_X
    cmp ax, 96
    jae .not_grid
    mov cl, 12
    div cl
    mov ch, al
    mov ax, [mouse_y]
    sub ax, GRID_Y
    cmp ax, 96
    jae .not_grid
    div cl
    shl al, 1
    shl al, 1
    shl al, 1
    or al, ch
    push ax
    push bx
    call draw_cursor
    pop bx
    pop ax
    mov [cursor], al
    push bx
    cmp byte [held], 0      ; one stroke is one step for U
    jne .stroke
    call remember
.stroke:
    pop bx
    mov byte [held], 1
    mov al, [cursor]
    mov ah, [ink]
    test bl, 1
    jnz .set
    xor ah, ah              ; the right button takes away
.set:
    call set_dot
    jmp draw_dot
.not_grid:
    cmp byte [held], 0
    jne .none
    mov byte [held], 2
    mov ax, [mouse_x]
    sub ax, PAGE_X
    cmp ax, 192
    jae .not_page
    mov cl, 12
    div cl
    mov ch, al
    mov ax, [mouse_y]
    sub ax, PAGE_Y
    cmp ax, 144
    jae .not_page
    mov cl, 9
    div cl
    mov cl, 4
    shl al, cl
    or al, ch
    mov ah, [picture+1]
    jmp go_to
.not_page:
    mov ax, [mouse_x]
    sub ax, INK_X
    cmp ax, 64
    jae .nothing
    mov bx, [mouse_y]
    sub bx, INK_Y
    cmp bx, 12
    jae .nothing
    mov cl, 4
    shr ax, cl
    push ax
    call draw_ink_frame
    pop ax
    mov [ink], al
    jmp draw_ink_frame
.nothing:
    ret

pointer_off:
    cmp byte [pointer], 0
    je pointer_done
    jmp pointer_draw
pointer_on:
    cmp byte [pointer], 0
    jne pointer_done
pointer_draw:               ; an arrow, drawn with exclusive or: twice is not at all
    xor byte [pointer], 1
    mov si, arrow
    mov dx, [mouse_y]
    mov ch, 9
.row:
    lodsb
    mov ah, al
    mov bx, [mouse_x]
.dot:
    shl ah, 1
    jnc .next
    call flip
.next:
    inc bx
    test ah, ah
    jnz .dot
    inc dx
    dec ch
    jnz .row
pointer_done:
    ret
arrow       db 80h, 0C0h, 0E0h, 0F0h, 0F8h, 0FCh, 0E0h, 0B0h, 10h

; ---- The screen ----

line_at:                    ; ES:DI = where the line DX begins. Changes AX
    mov ax, SCREEN
    mov es, ax
    mov ax, dx
    shr ax, 1
    mov di, ax
    shl di, 1
    shl di, 1
    add di, ax
    shl di, 1
    shl di, 1
    shl di, 1
    shl di, 1
    test dl, 1
    jz .even
    add di, 2000h
.even:
    ret

flip:                       ; the point BX, DX. Keeps everything
    push ax
    push cx
    push di
    push es
    cmp bx, 320
    jae .out
    cmp dx, 200
    jae .out
    call line_at
    mov ax, bx
    shr ax, 1
    shr ax, 1
    add di, ax
    mov cl, bl
    and cl, 3
    shl cl, 1
    mov al, 0C0h
    shr al, cl
    xor [es:di], al
.out:
    pop es
    pop di
    pop cx
    pop ax
    ret

frame:                      ; BX, DX = corner, SI = wide, BP = high; flips the points
    push bx
    push dx
    mov cx, si
.across:
    call flip
    push dx
    add dx, bp
    dec dx
    call flip
    pop dx
    inc bx
    loop .across
    pop dx
    pop bx
    mov cx, bp
    sub cx, 2
    inc dx
.down:
    call flip
    push bx
    add bx, si
    dec bx
    call flip
    pop bx
    inc dx
    loop .down
    ret

draw_all:
    call draw_title
    call draw_page
    call draw_frame
    call draw_inks
    call draw_ink_frame
    mov si, help_1
    mov ax, 172
    call write_line
    mov si, help_2
    mov ax, 180
    call write_line
    jmp draw_picture

draw_title:
    mov si, file_name
    mov ax, 2
    call write_line
    mov si, msg_background
    test word [picture], 256
    jz .page
    mov si, msg_sprites
.page:
    mov ax, 15*256+2
    jmp write_line

draw_picture:
    mov byte [at_dot], 0
.next:
    mov al, [at_dot]
    call draw_cell
    inc byte [at_dot]
    cmp byte [at_dot], 64
    jb .next
    call draw_cursor
    call draw_try
    jmp draw_number

draw_changed:               ; the picture has changed
    call draw_small
    jmp draw_picture

draw_dot:                   ; only the one under the cursor has
    mov al, [cursor]
    call draw_cell
    call draw_cursor
    call draw_small
    jmp draw_try

draw_cell:                  ; the dot AL
    push ax
    call dot
    mov bl, al
    xor bh, bh
    mov bl, [full+bx]       ; four points of this colour
    mov bh, bl
    and bh, 0FCh
    pop ax
    mov cl, al
    shr al, 1
    shr al, 1
    shr al, 1
    mov ah, 12
    mul ah
    add ax, GRID_Y
    mov dx, ax
    and cl, 7
    mov al, 3
    mul cl
    add ax, GRID_X/4
    mov si, ax
    mov cx, 11
.line:
    push cx
    call line_at
    add di, si
    mov al, bl
    stosb
    stosb
    mov al, bh
    or al, 1                ; a thin line between the cells
    stosb
    inc dx
    pop cx
    loop .line
    push cs
    pop es
    ret
full        db 0, 55h, 0AAh, 0FFh

draw_cursor:                ; flips the middle of the cell
    mov al, [cursor]
    mov cl, al
    shr al, 1
    shr al, 1
    shr al, 1
    mov ah, 12
    mul ah
    add ax, GRID_Y+3
    mov dx, ax
    and cl, 7
    mov al, 12
    mul cl
    add ax, GRID_X+3
    mov bx, ax
    mov si, 6
    mov bp, 6
    jmp frame

place_small:                ; the picture AX of a page: BX, DX = point
    mov cl, al
    shr al, 1
    shr al, 1
    shr al, 1
    shr al, 1
    mov ah, 9
    mul ah
    add ax, PAGE_Y
    mov dx, ax
    and cl, 15
    mov al, 12
    mul cl
    add ax, PAGE_X
    mov bx, ax
    ret

draw_frame:                 ; around the picture in the page
    mov ax, [picture]
    call place_small
    sub bx, 2
    dec dx
    mov si, 12
    mov bp, 10
    jmp frame

draw_page:
    mov ax, [picture]
    xor al, al
.next:
    push ax
    call .one
    pop ax
    inc al
    jnz .next
    ret
.one:
    mov si, ax
    mov cl, 4
    shl si, cl
    add si, tiles
    call place_small
    jmp draw_tile
draw_small:                 ; the picture in the page
    mov ax, [picture]
    jmp draw_page.one

draw_try:                   ; three by three
    mov dx, TRY_Y
.row:
    mov bx, TRY_X
.column:
    push bx
    push dx
    call tile_at
    mov si, bx
    pop dx
    pop bx
    push bx
    push dx
    call draw_tile
    pop dx
    pop bx
    add bx, 8
    cmp bx, TRY_X+24
    jb .column
    add dx, 8
    cmp dx, TRY_Y+24
    jb .row
    ret

draw_tile:                  ; the 16 bytes at SI to BX, DX; BX can be divided by 4
    shr bx, 1
    shr bx, 1
    mov cx, 8
.line:
    push cx
    call line_at
    add di, bx
    push dx
    lodsb
    mov dl, al
    mov dh, [si+7]
    mov cx, 8
.dot:
    shl dh, 1
    rcl ax, 1
    shl dl, 1
    rcl ax, 1
    loop .dot
    xchg al, ah
    stosw
    pop dx
    inc dx
    pop cx
    loop .line
    push cs
    pop es
    ret

draw_inks:
    xor bx, bx
.next:
    push bx
    mov dx, INK_Y
    mov cx, 12
.line:
    push cx
    call line_at
    mov cl, 2
    mov ax, bx
    shl ax, cl
    add ax, INK_X/4
    add di, ax
    mov al, [full+bx]
    mov ah, al
    stosw
    stosb
    pop cx
    inc dx
    loop .line
    push cs
    pop es
    pop bx
    push bx
    mov al, bl              ; its key
    add al, '0'
    mov ah, bl
    shl ah, 1
    add ah, INK_X/8
    mov dx, INK_Y+16
    call letter
    pop bx
    inc bx
    cmp bx, 4
    jb .next
    ret
draw_ink_frame:
    mov al, [ink]
    mov cl, 4
    shl al, cl
    xor ah, ah
    add ax, INK_X-2
    mov bx, ax
    mov dx, INK_Y-2
    mov si, 16
    mov bp, 16
    jmp frame

draw_number:                ; and the name
    mov di, line
    mov ax, [picture]
    xor ah, ah
    call to_digits
    mov byte [di], 0
    mov si, line
    mov ax, 1*256+152
    call write_ten
    call label_at
    mov si, bx
    mov ax, 1*256+160
write_ten:                  ; at most twelve letters, with blanks behind them
    mov cx, 12
    jmp write_line.count

say:                        ; the line at the bottom
    mov al, [si]
    or al, [said]
    jnz .write
    ret
.write:
    mov al, [si]
    mov [said], al
    mov ax, 192
write_line:                 ; SI = text, AH = column, AL = height. Up to 40 columns, or 14 of the title
    mov cx, 40
    sub cl, ah
    cmp al, 2
    jne .count
    mov cx, 15
    test ah, ah
    jz .count
    mov cx, 25
.count:
    mov dl, al
    xor dh, dh
.next:
    lodsb
    test al, al
    jnz .show
    dec si
    mov al, ' '
.show:
    push ax
    push cx
    call letter
    pop cx
    pop ax
    inc ah
    loop .next
    ret

letter:                     ; AL in the column AH at the line DX. Keeps DX and SI
    push dx
    push si
    mov bl, ah
    xor bh, bh
    shl bx, 1
    xor ah, ah
    mov si, ax
    shl si, 1
    shl si, 1
    shl si, 1
    add si, tile_font-32*8
    mov cx, 8
.line:
    push cx
    call line_at
    add di, bx
    lodsb
    push dx
    mov dl, al
    mov cx, 8
.dot:                       ; each dot twice: white
    shl dl, 1
    pushf
    rcl ax, 1
    popf
    rcl ax, 1
    loop .dot
    pop dx
    xchg al, ah
    stosw
    inc dx
    pop cx
    loop .line
    push cs
    pop es
    pop si
    pop dx
    ret

; ---- The file ----

save:
    mov si, msg_saving
    call say
    mov dx, file_name
    xor cx, cx
    mov ah, 3Ch
    int 21h
    jc .failed
    mov [handle], ax
    mov es, [text]
    xor di, di
    mov si, header
    mov cx, header_end-header
    call .copy
    xor bx, bx              ; the picture
.picture:
    call .write_it          ; is there anything?
    jnc .next
    push di
    mov di, line
    mov ax, bx
    push bx
    push es
    push cs
    pop es
    call to_digits
    mov byte [di], 0
    pop es
    pop bx
    pop di
    mov si, line
    call .text
    mov si, bx
    mov cl, 4
    shl si, cl
    push si
    add si, labels
    cmp byte [si], 0
    je .no_name
    mov al, ' '
    stosb
    call .text
.no_name:
    call .new_line
    pop si
    add si, tiles
    mov ch, 8
.row:
    mov dl, [si]
    mov dh, [si+8]
    inc si
    mov cl, 8
.dot:
    xor al, al
    shl dh, 1
    rcl al, 1
    shl dl, 1
    rcl al, 1
    add al, '0'
    cmp al, '0'
    jne .dotted
    mov al, '.'
.dotted:
    stosb
    dec cl
    jnz .dot
    call .new_line
    dec ch
    jnz .row
.next:
    inc bx
    cmp bx, 512
    jb .picture
    mov cx, di
    push cs
    pop es
    mov bx, [handle]
    push ds
    mov ds, [text]
    xor dx, dx
    mov ah, 40h
    int 21h
    pop ds
    pushf
    push ax
    push cx
    mov ah, 3Eh
    int 21h
    pop cx
    pop ax
    popf
    jc .failed
    cmp ax, cx
    jne .failed
    mov byte [changed], 0
    mov si, msg_saved
    call say
    clc
    ret
.failed:
    mov si, msg_not_saved
    call say
    stc
    ret
.new_line:
    mov ax, 0A0Dh
    stosw
    ret
.text:
    lodsb
    test al, al
    jz .texted
    stosb
    jmp .text
.texted:
    ret
.copy:                      ; CX letters with the ends of lines as DOS has them
    lodsb
    cmp al, 10
    jne .plain
    mov al, 13
    stosb
    mov al, 10
.plain:
    stosb
    loop .copy
    ret
.write_it:                  ; carry: the picture BX has a name, or is not what is there anyway
    push bx
    mov cl, 4
    shl bx, cl
    cmp byte [labels+bx], 0
    jne .yes
    add bx, tiles
    mov si, zeros
    cmp bx, tiles+32*16
    jb .compare
    cmp bx, tiles+127*16
    jae .compare
    mov si, bx              ; the letters
    sub si, tiles
    shr si, 1
    add si, tile_font-32*8
.compare:
    mov cx, 8
.byte:
    mov al, [si]
    cmp al, [bx]
    jne .yes
    cmp al, [bx+8]
    jne .yes
    inc si
    inc bx
    loop .byte
    pop bx
    clc
    ret
.yes:
    pop bx
    stc
    ret

k_quit:
    cmp byte [changed], 0
    je quit
    mov si, msg_save
    call say
.ask:
    xor ah, ah
    int 16h
    cmp al, 27
    je .stay
    and al, 0DFh
    cmp al, 'N'
    je quit
    cmp al, 'Y'
    jne .ask
    call save
    jnc quit
    ret
.stay:
    mov si, msg_empty
    jmp say
quit:
    mov al, [old_mode]
    xor ah, ah
    int 10h
    mov ax, 4C00h
    int 21h

%include "textfile.inc"
%include "tilfile.inc"

msg_usage   db 'TILES CAVES draws the pictures in CAVES.TIL for a game of the console.', 13, 10, '$'
msg_card    db 'TILES needs a CGA, EGA or VGA card. With this one write the pictures in EDIT:', 13, 10
            db 'a number, then eight rows of . 1 2 3', 13, 10, '$'
msg_background db 'Background  Tab:sprites', 0
msg_sprites db 'Sprites  Tab:background', 0
help_1      db 'Arrows 0-3:dot PgUp PgDn:other F2:save', 0
help_2      db 'X Y:mirror R:turn C V:copy U:undo N:name', 0
msg_new     db 'A new file, with pictures to begin with', 0
msg_copied  db 'Go to another one and press V', 0
msg_name    db 'Its name: ', 0
msg_saving  db 'Saving...', 0
msg_saved   db 'Saved', 0
msg_not_saved db 'Not saved! Is the disk full?', 0
msg_save    db 'Save it? Y or N', 0
msg_empty   db 0
zeros       db 0, 0, 0, 0, 0, 0, 0, 0
tile_font:  incbin "font_8x8.bin", 32*8, 95*8
starter:    incbin "gamedev/starter.til"
starter_end:
header      db '; Pictures of 8 by 8 dots from TILES. The dot is nothing, 1 2 3 are the colours of a palette.', 10
            db '; 0 to 255 are for the background, where the letters have 32 to 126. 256 and more are for what moves:', 10
            db '; picture 1 of a thing that moves is number 257 here.', 10
header_end:

section .bss
bss_begin:
picture     resw 1          ; 0 to 511
cursor      resb 1          ; 0 to 63
ink         resb 1
at_dot      resb 1
changed     resb 1
is_new      resb 1
old_mode    resb 1
undo_there  resb 1
have_copy   resb 1
undo        resb 16
copied      resb 16
dots        resb 64
way         resw 1
mouse       resb 1
mouse_x     resw 1
mouse_y     resw 1
pointer     resb 1          ; the arrow is on the screen
said        resb 1          ; something stands at the bottom
held        resb 1          ; a button: 1 paints, 2 has done its work
labels      resb 512*LABEL
            resb 512
stack_top:
section .text
