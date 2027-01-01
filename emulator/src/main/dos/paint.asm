; PAINT for Vikna: pictures of 400 x 224 points in 16 colours, as .BMP files. By MidSoft, 1990.
; Build with: nasm -f bin paint.asm -o PAINT.COM
;
; Two more segments: one for undo, and one with a map and a queue for filling.

cpu 8086
org 100h
%include "vikna.inc"

COLUMNS     equ 50
LINES       equ 224
PICTURE     equ 400h        ; what clicks mean
TOOL        equ 410h
COLOUR      equ 420h
T_PENCIL    equ 0
T_BRUSH     equ 1
T_ERASER    equ 2
T_LINE      equ 3
T_BOX       equ 4
T_FILL      equ 5
QUEUE       equ PLANE       ; behind the map
QUEUE_END   equ PLANE*3
B_ROW       equ COLUMNS*4   ; of a file
NAME_SIZE   equ 52
EP_WIDTH    equ COLUMNS*8
BLOCK       equ 4096

start:
main:
    cmp byte [vk_kind], 2
    jae .card
    call vk_desk
    mov si, text_card
    call vk_message
    jmp leave_now
.card:
    mov bx, 1000h           ; keep 64 KB, ask for twice as many
    mov ah, 4Ah
    int 21h
    mov bx, 2000h
    mov ah, 48h
    int 21h
    jnc .memory
    call vk_desk
    mov si, text_memory
    call vk_message
    jmp leave_now
.memory:
    mov [undo_seg], ax
    add ax, 1000h
    mov [fill_seg], ax
    mov si, canvas_painter
    call vk_painter
    mov al, [vk_last_row]
    sub al, 24
    shr al, 1
    mov ah, al
    mov al, 12
    mov [corner], ax
    add ax, 4*256+3
    mov [canvas_at], ax
    mov ax, LINES
    div byte [vk_height]
    mov [canvas_rows], al
    call wipe
    call keep
    mov si, 81h             ; a name behind the command?
    mov di, name
.skip:
    lodsb
    cmp al, ' '
    je .skip
.name:
    cmp al, ' '
    jbe .named
    cmp di, name+NAME_SIZE-1
    jae .named
    stosb
    lodsb
    jmp .name
.named:
    mov byte [di], 0
    cmp byte [name], 0
    je next
    call draw
    call load
next:
    call draw
    call vk_wait
    mov cx, ax
    and cx, 0FFF0h
    cmp ax, PICTURE
    je .paint
    cmp cx, TOOL
    je .tool
    cmp cx, COLOUR
    je .colour
    mov di, keys
.key:
    cmp word [di], 0
    je next
    cmp ax, [di]
    je .do
    add di, 4
    jmp .key
.do:
    call [di+2]
    jmp next
.tool:
    sub al, TOOL&0FFh
    mov [tool], al
    jmp next
.colour:
    sub al, COLOUR&0FFh
    mov [chosen], al
    jmp next
.paint:
    call keep
    call paint
    jmp next

keys        dw 27, quit
            dw 131h, new_picture
            dw 118h, open_picture
            dw 13Ch, save
            dw 13Fh, save_as
            dw 116h, undo
            dw 26, undo             ; Ctrl+Z
            dw 16, print_picture    ; Ctrl+P
            dw 0

; ---- Painting ----

paint:                      ; from the button going down until it goes up
    mov byte [changed], 1
    mov al, [chosen]
    mov [ink], al
    mov byte [thick], 0
    mov bl, [tool]
    cmp bl, T_FILL
    jne .no_fill
    call mouse_point
    jmp fill
.no_fill:
    cmp bl, T_ERASER
    jne .no_eraser
    mov byte [ink], 15
.no_eraser:
    cmp bl, T_BRUSH
    je .thick
    cmp bl, T_ERASER
    jne .thin
.thick:
    mov byte [thick], 1
.thin:
    call mouse_point
    mov [x0], cx
    mov [y0], dx
    cmp byte [tool], T_LINE
    jae .shape
.next:
    call canvas_line
    call show_line
    mov [x0], cx
    mov [y0], dx
.wait:
    push cx
    mov cx, 1
    call vk_event
    pop cx
    call mouse_point
    test bl, 1
    jz .done
    cmp cx, [x0]
    jne .next
    cmp dx, [y0]
    jne .next
    jmp .wait
.done:
    mov byte [thick], 0
    ret
.shape:                     ; it follows the mouse in opposite colours
    mov byte [flip], 1
    call shape
.follow:
    call show_line
    mov [last_x], cx
    mov [last_y], dx
.still:
    push cx
    mov cx, 1
    call vk_event
    pop cx
    call mouse_point
    test bl, 1
    jz .up
    cmp cx, [last_x]
    jne .moved
    cmp dx, [last_y]
    je .still
.moved:
    push cx
    push dx
    mov cx, [last_x]
    mov dx, [last_y]
    call shape
    call show_line
    pop dx
    pop cx
    call shape
    jmp .follow
.up:
    mov cx, [last_x]
    mov dx, [last_y]
    call shape
    mov byte [flip], 0
    call shape
    jmp show_line

shape:                      ; from [x0], [y0] to CX, DX. Keeps all.
    cmp byte [tool], T_LINE
    je canvas_line
    push cx
    push dx
    push word [x0]
    push word [y0]
    mov [far_x], cx
    mov [far_y], dx
    mov dx, [y0]            ; the upper edge
    call canvas_line
    mov [x0], cx            ; right
    mov dx, [far_y]
    call canvas_line
    mov [y0], dx            ; below
    pop ax
    pop cx
    push cx
    push ax
    call canvas_line
    mov [x0], cx            ; left
    mov dx, ax
    call canvas_line
    pop word [y0]
    pop word [x0]
    pop dx
    pop cx
    ret

mouse_point:                ; CX, DX = place in the picture, but never outside. BL = buttons.
    push ax
    call vk_mouse
    push dx
    mov al, [canvas_at]
    mov ah, 8
    mul ah
    sub cx, ax
    jns .left
    xor cx, cx
.left:
    cmp cx, COLUMNS*8
    jb .right
    mov cx, COLUMNS*8-1
.right:
    mov al, [canvas_at+1]
    mul byte [vk_height]
    pop dx
    sub dx, ax
    jns .top
    xor dx, dx
.top:
    cmp dx, LINES
    jb .bottom
    mov dx, LINES-1
.bottom:
    pop ax
    ret

show_line:                  ; the cells between [x0], [y0] and CX, DX are new. Keeps all.
    push ax
    push bx
    push cx
    push dx
    mov ax, [x0]
    cmp ax, cx
    jbe .columns
    xchg ax, cx
.columns:                   ; AX to CX, and one point more on either side
    test ax, ax
    jz .first
    dec ax
.first:
    inc cx
    push dx
    mov dl, 8
    div dl
    mov bh, al
    mov ax, cx
    div dl
    mov bl, al
    cmp bl, COLUMNS
    jb .last
    mov bl, COLUMNS-1
.last:                      ; BH to BL
    pop dx
    mov ax, [y0]
    cmp ax, dx
    jbe .rows
    xchg ax, dx
.rows:
    test ax, ax
    jz .first_row
    dec ax
.first_row:
    inc dx
    div byte [vk_height]
    mov ch, al
    mov ax, dx
    div byte [vk_height]
    mov cl, al
    cmp cl, [canvas_rows]
    jb .last_row
    mov cl, [canvas_rows]
    dec cl
.last_row:                  ; CH to CL
    mov dh, ch
    mov dl, bh
    sub bl, bh
    inc bl
    mov bh, cl
    sub bh, ch
    inc bh
    add dx, [canvas_at]
    call vk_again
    pop dx
    pop cx
    pop bx
    pop ax
    ret

show_all:
    push bx
    push dx
    mov dx, [canvas_at]
    mov bh, [canvas_rows]
    mov bl, COLUMNS
    call vk_again
    pop dx
    pop bx
    ret

fill:                       ; the area around CX, DX. Eight points at once: a map tells which points of a byte wait.
    call canvas_look
    cmp al, [ink]
    je .same
    mov bl, al
    mov bh, [ink]
    mov si, old
    mov cx, 4
.colours:
    shr bl, 1
    sbb al, al
    mov [si], al
    shr bh, 1
    sbb al, al
    mov [si+4], al
    inc si
    loop .colours
    call mouse_point
    mov es, [fill_seg]
    xor di, di
    push cx
    mov cx, PLANE/2
    xor ax, ax
    rep stosw
    pop cx
    call canvas_place
    sub di, canvas
    mov word [first], QUEUE
    mov word [behind], QUEUE
    mov al, ah
    call .add
.next:
    mov si, [first]
    cmp si, [behind]
    je .done
    mov di, [es:si]
    inc si
    inc si
    cmp si, QUEUE_END
    jb .in
    mov si, QUEUE
.in:
    mov [first], si
    xor al, al
    xchg al, [es:di]
    call .match             ; AH = points in the old colour
    and al, ah
    jz .next
.spread:                    ; inside the byte
    mov bl, al
    mov bh, al
    shl bl, 1
    shr bh, 1
    or bl, bh
    and bl, ah
    or bl, al
    cmp bl, al
    mov al, bl
    jne .spread
    mov ah, al
    not ah
    lea bx, [canvas+di]
    mov si, new
    mov cx, 4
.set:
    and [bx], ah
    mov dl, [si]
    and dl, al
    or [bx], dl
    add bx, PLANE
    inc si
    loop .set
    push ax
    push di
    sub di, COLUMNS
    jb .no_up
    call .add
.no_up:
    pop di
    push di
    add di, COLUMNS
    cmp di, PLANE
    jae .no_down
    call .add
.no_down:
    pop di
    pop ax
    mov bl, al
    push ax
    push dx
    mov ax, di
    xor dx, dx
    mov cx, COLUMNS
    div cx
    mov cx, dx              ; the column
    pop dx
    pop ax
    test bl, 80h
    jz .no_left
    jcxz .no_left
    dec di
    mov al, 1
    call .add
    inc di
.no_left:
    test bl, 1
    jz .next
    cmp cx, COLUMNS-1
    je .next
    inc di
    mov al, 80h
    call .add
    jmp .next
.done:
    push cs
    pop es
    call show_all
.same:
    ret
.match:                     ; keeps AL
    push bx
    push cx
    push si
    lea bx, [canvas+di]
    mov si, old
    mov cx, 4
    mov ah, 0FFh
.plane:
    mov ch, [bx]
    xor ch, [si]
    not ch
    and ah, ch
    add bx, PLANE
    inc si
    dec cl
    jnz .plane
    pop si
    pop cx
    pop bx
    ret
.add:                       ; the points AL of byte DI, if they have the old colour
    push ax
    push si
    call .match
    and al, ah
    jz .added
    cmp byte [es:di], 0
    jne .waits
    mov si, [behind]
    mov [es:si], di
    inc si
    inc si
    cmp si, QUEUE_END
    jb .store
    mov si, QUEUE
.store:
    mov [behind], si
.waits:
    or [es:di], al
.added:
    pop si
    pop ax
    ret

wipe:
    mov di, canvas
    mov cx, PLANE*4/2
    mov ax, 0FFFFh
    rep stosw
    ret

keep:                       ; for undo
    push es
    mov es, [undo_seg]
    mov si, canvas
    xor di, di
    mov cx, PLANE*4/2
    rep movsw
    pop es
    ret

undo:                       ; twice brings it back
    push es
    mov es, [undo_seg]
    mov si, canvas
    xor di, di
    mov cx, PLANE*4/2
.next:
    mov ax, [si]
    xchg ax, [es:di]
    mov [si], ax
    inc si
    inc si
    inc di
    inc di
    loop .next
    pop es
    jmp show_all

; ---- Files ----

drop:                       ; carry when the picture should stay
    cmp byte [changed], 0
    je .drop
    mov si, text_save
    call vk_confirm
    cmp al, 27
    stc
    je .done
    cmp al, 'N'
    je .drop
    call save
    jc .done
.drop:
    clc
.done:
    ret

quit:
    call drop
    jc drop.done
leave_now:
    mov ax, 4C00h
    int 21h

new_picture:
    call drop
    jc .done
    call keep
    call wipe
    mov byte [changed], 0
    mov byte [name], 0
    call show_all
.done:
    ret

open_picture:
    call drop
    jc .done
    mov byte [answer], 0
    mov si, text_open
    mov di, answer
    call vk_ask
    jc .done
    call take_name
    jmp load
.done:
    ret

take_name:                  ; .BMP is added when there is no point
    mov si, answer
    mov di, name
    xor ah, ah
.next:
    lodsb
    cmp al, '\'
    jne .no_folder
    xor ah, ah
.no_folder:
    cmp al, '.'
    jne .no_point
    mov ah, 1
.no_point:
    stosb
    test al, al
    jnz .next
    test ah, ah
    jnz .done
    cmp di, name+NAME_SIZE-3
    ja .done
    dec di
    mov si, text_bmp
    call vk_add
.done:
    ret

load:                       ; the file `name`
    mov dx, name
    mov ax, 3D00h
    int 21h
    mov si, text_missing
    jc .say
    mov bx, ax
    mov dx, buffer
    mov cx, HEADER
    mov ah, 3Fh
    int 21h
    jc .wrong
    cmp ax, cx
    jne .wrong
    cmp word [buffer], 'BM'
    jne .wrong
    cmp word [buffer+28], 4 ; bits for a point
    jne .wrong
    cmp word [buffer+30], 0 ; not compressed
    jne .wrong
    mov dx, [buffer+10]     ; where the points are
    mov cx, [buffer+12]
    mov ax, 4200h
    int 21h
    mov ax, [buffer+18]     ; the width
    cmp ax, 2000
    ja .wrong
    add ax, 7
    mov cl, 3
    shr ax, cl
    shl ax, 1
    shl ax, 1
    mov [row_size], ax
    mov dx, [buffer+22]
    cmp dx, 2000
    ja .wrong
    call keep
    call wipe
    mov byte [changed], 0
    mov word [block_at], block+BLOCK
.row:                       ; the lowest one comes first
    dec dx
    js .close
    push dx
    mov di, buffer          ; white behind its end
    mov cx, B_ROW/2
    mov ax, 0FFFFh
    rep stosw
    mov di, buffer
    mov cx, [row_size]
.read:
    mov si, [block_at]
    cmp si, block+BLOCK
    jb .there
    push cx
    mov dx, block
    mov cx, BLOCK
    mov ah, 3Fh
    int 21h
    pop cx
    mov si, block
.there:
    movsb
    mov [block_at], si
    loop .read
    pop dx
    cmp dx, LINES
    jae .row
    call from_row
    jmp .row
.wrong:
    mov si, text_wrong
    call .close
.say:
    mov byte [name], 0
    jmp vk_message
.close:
    mov ah, 3Eh
    int 21h
    jmp show_all

from_row:                   ; the points in the buffer to line DX. Keeps BX, DX.
    push bx
    push dx
    call row_place
    mov si, buffer
    mov cx, COLUMNS
.byte:
    push cx
    mov cx, 4
.pair:
    lodsb                   ; two points: 4 bits each, the highest plane first
%rep 2
    shl al, 1
    rcl dh, 1
    shl al, 1
    rcl dl, 1
    shl al, 1
    rcl bh, 1
    shl al, 1
    rcl bl, 1
%endrep
    loop .pair
    mov [di], bl
    mov [di+PLANE], bh
    mov [di+PLANE*2], dl
    mov [di+PLANE*3], dh
    inc di
    pop cx
    loop .byte
    pop dx
    pop bx
    ret

row_place:                  ; DX = line, DI = its first byte
    push dx
    mov ax, COLUMNS
    mul dx
    add ax, canvas
    mov di, ax
    pop dx
    ret

save:
    cmp byte [name], 0
    jne write
save_as:
    mov si, name
    mov di, answer
    mov cx, NAME_SIZE
    rep movsb
    mov si, text_name
    mov di, answer
    call vk_ask
    jc .done
    call take_name
    mov dx, name
    mov ax, 3D00h
    int 21h
    jc write
    mov bx, ax
    mov ah, 3Eh
    int 21h
    mov si, text_exists
    call vk_confirm
    cmp al, 'Y'
    je write
    stc
.done:
    ret

write:                      ; carry when it fails
    mov dx, name
    xor cx, cx
    mov ah, 3Ch
    int 21h
    mov si, text_no_write
    jc .say
    mov bx, ax
    mov si, header
    mov di, block           ; whole sectors go to the disk much faster
    mov cx, HEADER
    rep movsb
    mov [block_at], di
    mov dx, LINES
.row:
    dec dx
    js .written
    push dx
    call to_row
    pop dx
    mov si, buffer
    mov di, [block_at]
    mov cx, B_ROW
.copy:
    movsb
    cmp di, block+BLOCK
    jb .same
    call .part
    jc .failed
    mov di, block
.same:
    loop .copy
    mov [block_at], di
    jmp .row
.failed:
    mov ah, 3Eh
    int 21h
    mov si, text_no_write
.say:
    call vk_message
    stc
    ret
.written:
    mov di, [block_at]
    call .part
    jc .failed
    mov ah, 3Eh
    int 21h
    mov byte [changed], 0
    clc
    ret
.part:                      ; the block up to DI
    push cx
    push dx
    mov dx, block
    mov cx, di
    sub cx, dx
    mov ah, 40h
    int 21h
    jc .part_done
    cmp ax, cx
.part_done:
    pop dx
    pop cx
    ret

to_row:                     ; line DX to the buffer. Keeps BX.
    push bx
    call row_place
    mov si, buffer
    mov cx, COLUMNS
.byte:
    push cx
    mov bl, [di]
    mov bh, [di+PLANE]
    mov dl, [di+PLANE*2]
    mov dh, [di+PLANE*3]
    mov cx, 4
.pair:
%rep 2
    shl dh, 1
    rcl al, 1
    shl dl, 1
    rcl al, 1
    shl bh, 1
    rcl al, 1
    shl bl, 1
    rcl al, 1
%endrep
    mov [si], al
    inc si
    loop .pair
    inc di
    pop cx
    loop .byte
    pop bx
    ret

; ---- Printing ----

print_picture:
    mov si, text_no_port
    call ep_ready
    jc .say
    mov si, text_ribbon
    call vk_confirm
    cmp al, 27
    je .done
    mov word [ep_table], ep_inks
    cmp al, 'N'
    jne .colour
    mov word [ep_table], ep_greys
.colour:
    mov si, text_print
    mov dx, 9*256+24
    mov bx, 5*256+32
    call vk_window
    mov si, text_printing
    add dx, 2*256+5
    mov al, VK_PAPER
    call vk_print
    xor cx, cx
    call vk_event           ; shows it
    call ep_begin
    jc .done
    mov si, canvas
.strip:
    call ep_clear
    mov cx, 80h             ; CL = the bit, CH = odd lines
.line:
    xor di, di
.byte:
    mov bl, [si]
    mov bh, [si+PLANE]
    mov dl, [si+PLANE*2]
    mov dh, [si+PLANE*3]
    inc si
    mov ax, bx
    and ax, dx
    and al, ah
    inc al
    jnz .dots
    add di, 8               ; all white
    jmp .next
.dots:
    xor al, al
    shl dh, 1
    rcl al, 1
    shl dl, 1
    rcl al, 1
    shl bh, 1
    rcl al, 1
    shl bl, 1
    rcl al, 1
    call ep_dot
    inc di
    test di, 7
    jnz .dots
.next:
    cmp di, COLUMNS*8
    jb .byte
    xor ch, 1
    shr cl, 1
    jnz .line
    call ep_send
    jc .done
    push si
    xor cx, cx
    call vk_event
    pop si
    jc .go_on
    cmp ax, 27
    je .end
.go_on:
    cmp si, canvas+PLANE
    jb .strip
.end:
    mov si, text_end
    jmp ep_text
.say:
    call vk_message
.done:
    ret

ep_stuck:                   ; the printer takes nothing
    push ax
    push si
    mov si, text_stuck
    call vk_confirm
    cmp al, 'Y'
    pop si
    pop ax
    je .again
    stc
.again:
    ret

; ---- The window ----

draw:
    call vk_desk
    mov di, title
    mov si, text_title
    call vk_add
    mov si, name
    cmp byte [si], 0
    jne .named
    mov si, text_untitled
.named:
    call vk_add
    cmp byte [changed], 0
    je .same
    mov ax, '*'
    stosw
.same:
    mov si, title
    mov dx, [corner]
    mov bh, [canvas_rows]
    add bh, 8
    mov bl, COLUMNS+6
    call vk_window
    add dx, 1*256+2
    push dx
    mov si, buttons
.button:
    lodsw
    test ax, ax
    jz .buttons_done
    mov cx, ax
    call vk_button
.end:
    lodsb
    test al, al
    jnz .end
    jmp .button
.buttons_done:
    pop dx
    inc dh
    inc dh
    mov si, tools
    xor cx, cx
.tool:
    mov al, VK_PAPER
    cmp cl, [tool]
    jne .style
    mov al, VK_INK
.style:
    push dx
    call vk_print
    mov ax, dx
    pop dx
    mov bh, 1
    mov bl, al
    sub bl, dl
    push cx
    add cx, TOOL
    call vk_zone
    pop cx
    mov dl, al
    inc dx
.tool_end:
    lodsb
    test al, al
    jnz .tool_end
    inc cx
    cmp cl, 6
    jb .tool
    mov dx, [canvas_at]
    mov bh, [canvas_rows]
    mov bl, COLUMNS
    mov cx, VK_CANVAS*256+CANVAS_CELL
    call vk_fill
    mov cx, PICTURE
    call vk_zone
    add dh, bh              ; the colours; the first cells show the chosen one
    inc dh
    mov bx, 2*256+5
    mov cl, [chosen]
    mov ch, VK_CANVAS
    call vk_fill
    add dl, 7
    xor cl, cl
.colour:
    mov bx, 2*256+2
    mov ch, VK_CANVAS
    call vk_fill
    push cx
    xor ch, ch
    add cx, COLOUR
    call vk_zone
    pop cx
    add dl, 2
    inc cx
    cmp cl, 16
    jb .colour
    ret

%include "canvas.inc"
%include "epson.inc"

buttons     dw 131h
            db ' New ', 0
            dw 118h
            db ' Open ', 0
            dw 13Ch
            db ' Save ', 0
            dw 13Fh
            db ' Save as ', 0
            dw 116h
            db ' Undo ', 0
            dw 16
            db ' Print ', 0
            dw 27
            db ' Exit ', 0
            dw 0
tools       db ' Pencil ', 0, ' Brush ', 0, ' Eraser ', 0, ' Line ', 0, ' Box ', 0, ' Fill ', 0
text_title  db 'Paint - ', 0
text_untitled db '(untitled)', 0
text_card   db 'Paint needs an EGA or VGA card.', 0
text_memory db 'Not enough memory for Paint.', 0
text_save   db 'Save the picture first?', 0
text_open   db 'Open which picture?', 0
text_name   db 'Save it as?', 0
text_exists db 'There is such a file. Replace it?', 0
text_bmp    db '.BMP', 0
text_missing db 'There is no such file.', 0
text_wrong  db 'That is no picture with 16 colours.', 0
text_no_write db 'Cannot write it. Is the disk full', 10, 'or protected?', 0
text_no_port db 'This computer has no printer port.', 0
text_ribbon db 'Is there a colour ribbon in the printer?', 0
text_print  db 'Print', 0
text_printing db 'Printing. Esc stops.', 0
text_stuck  db 'The printer takes nothing.', 10, 'Try again?', 0
text_end    db 27, '@', 12, 0
chosen      db 0
tool        db 0
changed     db 0

header      db 'BM'
            dd HEADER+B_ROW*LINES, 0, HEADER
            dd 40, COLUMNS*8, LINES
            dw 1, 4
            dd 0, B_ROW*LINES, 2835, 2835, 16, 16
            dd 000000h, 0000AAh, 00AA00h, 00AAAAh, 0AA0000h, 0AA00AAh, 0AA5500h, 0AAAAAAh
            dd 555555h, 5555FFh, 55FF55h, 55FFFFh, 0FF5555h, 0FF55FFh, 0FFFF55h, 0FFFFFFh
HEADER      equ $-header

section .bss
undo_seg    resw 1
fill_seg    resw 1
corner      resw 1
last_x      resw 1
last_y      resw 1
far_x       resw 1
far_y       resw 1
first       resw 1
behind      resw 1
row_size    resw 1
block_at    resw 1
old         resb 4
new         resb 4          ; has to follow
name        resb NAME_SIZE+4
answer      resb NAME_SIZE+4
title       resb 80
buffer      resb 1024
block       resb BLOCK
canvas      resb PLANE*4
section .text
