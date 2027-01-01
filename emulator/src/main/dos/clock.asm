; CLOCK for Vikna. By MidSoft, 1990.
; Build with: nasm -f bin clock.asm -o CLOCK.COM

cpu 8086
org 100h
%include "vikna.inc"

COLUMNS     equ 28          ; of the picture
LINES       equ 224

start:
main:
    mov di, bss_start
    mov cx, bss_end-bss_start
    xor al, al
    rep stosb
    call canvas_measure
    mov si, canvas_painter
    call vk_painter
    mov byte [second], 0FFh
.next:
    mov ah, 2Ch
    int 21h
    cmp dh, [second]
    je .drawn
    mov [second], dh
    mov [hour], ch
    mov [minute], cl
    call draw
.drawn:
    mov cx, 6
    call vk_event
    jc .next
    cmp ax, 27
    jne .next
    mov ax, 4C00h
    int 21h

draw:
    call vk_desk
    mov bh, 5               ; the size of the window
    cmp byte [vk_kind], 1
    jb .size
    mov ax, LINES
    div byte [canvas_lines]
    mov bh, al
    mov [canvas_rows], al
    add bh, 4
.size:
    mov bl, COLUMNS+4
    mov dh, [vk_last_row]
    sub dh, bh
    shr dh, 1
    mov dl, 24
    mov si, text_title
    call vk_window
    push dx
    add dh, bh
    sub dh, 2
    mov di, line
    mov al, [hour]
    call vk_two
    mov al, ':'
    stosb
    mov al, [minute]
    call vk_two
    mov al, ':'
    stosb
    mov al, [second]
    call vk_two
    mov al, ' '
    stosb
    stosb
    push dx
    mov ah, 2Ah
    int 21h
    mov al, dl
    call vk_two
    mov al, '.'
    stosb
    mov al, dh
    call vk_two
    mov al, '.'
    stosb
    mov ax, cx
    xor dx, dx
    call vk_number
    pop dx
    mov si, line
    add dl, 6
    mov al, VK_PAPER
    call vk_print
    pop dx
    cmp byte [vk_kind], 1
    jae .face
    ret
.face:
    inc dh
    inc dl
    inc dl
    mov [canvas_at], dx
    mov di, canvas          ; white
    mov cx, COLUMNS*LINES*4/2
    mov ax, 0FFFFh
    rep stosw
    mov byte [ink], 0
    xor bx, bx              ; sixty marks
.mark:
    mov ax, 105
    call hand_end
    call canvas_point
    mov ax, bx
    mov cl, 5
    div cl
    test ah, ah
    jnz .small
    mov byte [ink], 1
    mov ax, 97
    call hand_end
    mov [x0], cx
    mov [y0], dx
    mov ax, 105
    call hand_end
    call canvas_thick
    mov byte [ink], 0
.small:
    inc bx
    cmp bx, 60
    jb .mark
    mov al, [hour]          ; twelve hours are sixty steps
    aam 12
    mov bl, 5
    mul bl                  ; AL = hour of 12
    mov bx, ax
    mov al, [minute]
    aam 12
    mov al, ah
    xor ah, ah
    add bx, ax
    mov ax, 60
    call .hand
    mov bl, [minute]
    xor bh, bh
    mov ax, 88
    call .hand
    mov byte [ink], 12
    mov bl, [second]
    xor bh, bh
    mov ax, 92
    call from_middle
    call canvas_line
    mov dx, [canvas_at]
    mov bh, [canvas_rows]
    mov bl, COLUMNS
    mov cx, VK_CANVAS*256+CANVAS_CELL
    call vk_fill
    jmp vk_again
.hand:
    call from_middle
    jmp canvas_thick

from_middle:
    mov word [x0], COLUMNS*4
    mov word [y0], LINES/2
hand_end:                   ; BX = step of 60, AX = length. CX, DX = where it ends. Keeps BX.
    push bx
    push si
    mov [length], ax
    mov si, bx
    call .sine
    add ax, COLUMNS*4
    push ax
    add si, 15
    call .sine              ; the cosine
    neg ax
    cmp byte [vk_kind], 3
    je .square
    mov cx, 3               ; the points of EGA and CGA cards are higher than wide
    imul cx
    inc cx
    idiv cx
.square:
    add ax, LINES/2
    mov dx, ax
    pop cx
    pop si
    pop bx
    ret
.sine:                      ; AX = length * sine of step SI
    mov ax, si
    aam 60
    mov bl, al
    xor bh, bh
    cmp bl, 30
    pushf
    jb .half
    sub bl, 30
.half:
    cmp bl, 15
    jbe .quarter
    neg bl
    add bl, 30
.quarter:
    mov al, [sines+bx]
    xor ah, ah
    mul word [length]
    mov al, ah
    mov ah, dl
    popf
    jb .done
    neg ax
.done:
    ret

%include "canvas.inc"

sines       db 0, 27, 53, 79, 104, 128, 150, 171, 190, 207, 221, 233, 243, 250, 254, 255
text_title  db 'Clock', 0

section .bss
bss_start:
hour        resb 1
minute      resb 1
second      resb 1
length      resw 1
line        resb 32
canvas      resb COLUMNS*LINES*4
bss_end:
