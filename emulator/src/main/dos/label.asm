; LABEL prints stickers for cartridges: a picture of 16 colours (.BMP, from Paintbrush), made as small as a sticker,
; and a name below it.
; Build with: nasm -f bin label.asm -o LABEL.COM

cpu 8086
org 100h

SIDE        equ 32          ; dots of a sticker, both ways
EP_WIDTH    equ SIDE
LARGEST     equ 640
BLOCK       equ 4096
WHITE       equ 15
TITLE_SIZE  equ 32

start:
    cld
    mov si, 81h
    call skip
    cmp al, 13
    je usage
    mov di, name
    xor bl, bl
.letter:
    lodsb
    cmp al, ' '
    jbe .named
    cmp al, '\'
    je .folder
    cmp al, ':'
    jne .no_folder
.folder:
    xor bl, bl
    mov word [title_at], di
    inc word [title_at]
.no_folder:
    cmp al, '.'
    jne .no_dot
    mov bl, 1
    mov [dot_at], di
.no_dot:
    stosb
    cmp di, name+80
    jb .letter
    jmp usage
.named:
    dec si
    test bl, bl
    jnz .complete
    mov [dot_at], di
    mov ax, '.B'
    stosw
    mov ax, 'MP'
    stosw
.complete:
    mov byte [di], 0
.option:
    call skip
    cmp al, '/'
    jne .number
    mov ax, [si+1]
    and al, 0DFh
    cmp al, 'B'
    jne usage
    mov word [ep_table], ep_greys
    add si, 2
    jmp .option
.number:
    mov di, si              ; a word of digits says how many
    xor bx, bx
.digit:
    lodsb
    sub al, '0'
    cmp al, 9
    ja .no_digit
    xor ah, ah
    xchg ax, bx
    mov cx, 10
    mul cx
    add bx, ax
    cmp bx, 99
    ja usage
    jmp .digit
.no_digit:
    cmp al, ' '-'0'
    je .word
    cmp al, 13-'0'
    jne .title
.word:
    dec si
    cmp si, di
    je .title
    test bx, bx
    jz usage
    mov [copies], bx
    mov di, si
.title:
    mov si, di
    call skip
    cmp al, '/'             ; /B may come last, too
    je .option
    mov di, title
    mov cx, TITLE_SIZE
    cmp al, 13
    je .from_name
.copy:
    lodsb
    cmp al, ' '
    jb .titled
    stosb
    loop .copy
    jmp .titled
.from_name:
    mov si, [title_at]
.copy_name:
    cmp si, [dot_at]
    jae .titled
    movsb
    loop .copy_name
.titled:
    mov byte [di], 0

    call open
    call measure
    call shrink
    mov ah, 3Eh
    mov bx, [handle]
    int 21h
    mov dx, msg_no_port
    call ep_ready
    jc fail
    mov dx, msg_printing
    call print
    mov cx, [copies]
.sticker:
    push cx
    call sticker
    pop cx
    jc .stopped
    mov dl, '.'
    mov ah, 2
    int 21h
    loop .sticker
    mov dx, msg_done
    call print
    mov ax, 4C00h
    int 21h
.stopped:
    mov dx, msg_stopped
    jmp fail
usage:
    mov dx, msg_usage
fail:
    call print
    mov ax, 4C01h
    int 21h

print:
    mov ah, 9
    int 21h
    ret

skip:                       ; SI to the next word, AL = its first letter
    lodsb
    cmp al, ' '
    je skip
    cmp al, 9
    je skip
    dec si
    ret

ep_stuck:                   ; the printer takes nothing
    push ax
    push dx
    mov dx, msg_stuck
    call print
    xor ah, ah
    int 16h
    cmp al, 27
    pop dx
    pop ax
    stc
    je .done
    clc
.done:
    ret

; ---- The file ----

open:
    mov dx, name
    mov ax, 3D00h
    int 21h
    mov dx, msg_missing
    jc fail
    mov [handle], ax
    mov bx, ax
    mov dx, block
    mov cx, 54
    mov ah, 3Fh
    int 21h
    jc .wrong
    cmp ax, cx
    jne .wrong
    cmp word [block], 'BM'
    jne .wrong
    cmp word [block+28], 4  ; bits for a point
    jne .wrong
    cmp word [block+30], 0  ; not compressed
    jne .wrong
    mov ax, [block+10]
    mov [points], ax
    mov ax, [block+12]
    mov [points+2], ax
    mov ax, [block+18]
    dec ax
    cmp ax, LARGEST
    jae .large
    inc ax
    mov [wide], ax
    add ax, 7
    mov cl, 3
    shr ax, cl
    shl ax, 1
    shl ax, 1
    mov [row_size], ax
    mov ax, [block+22]
    dec ax
    cmp ax, LARGEST
    jae .large
    inc ax
    mov [high_], ax
    ret
.wrong:
    mov dx, msg_wrong
    jmp fail
.large:
    mov dx, msg_large
    jmp fail

rewind:                     ; to the lowest line, which comes first
    mov bx, [handle]
    mov dx, [points]
    mov cx, [points+2]
    mov ax, 4200h
    int 21h
    mov word [block_at], block+BLOCK
    ret

read_line:                  ; the next one, a colour in each byte, to `line`
    mov di, line
    mov cx, [row_size]
.byte:
    mov si, [block_at]
    cmp si, block+BLOCK
    jb .there
    push cx
    mov bx, [handle]
    mov dx, block
    mov cx, BLOCK
    mov ah, 3Fh
    int 21h
    pop cx
    mov si, block
.there:
    lodsb
    mov [block_at], si
    aam 16
    xchg al, ah
    stosw
    loop .byte
    ret

measure:                    ; finds what is not white: LEFT to RIGHT, LOW to TOP
    call rewind
    mov word [left], LARGEST
    mov word [low_], -1
    xor bp, bp
.line:
    call read_line
    mov al, WHITE
    mov di, line
    mov cx, [wide]
    repe scasb
    je .next
    sub di, line+1
    cmp di, [left]
    jae .no_left
    mov [left], di
.no_left:
    mov di, line-1
    mov cx, [wide]
    add di, cx
    std
    repe scasb
    cld
    sub di, line-1
    cmp di, [right]
    jbe .no_right
    mov [right], di
.no_right:
    mov [top], bp
    cmp word [low_], -1
    jne .next
    mov [low_], bp
.next:
    inc bp
    cmp bp, [high_]
    jb .line
    mov dx, msg_empty
    cmp word [low_], -1
    jne .found
    jmp fail
.found:                     ; the square around it, but not smaller than a sticker
    mov ax, [right]
    sub ax, [left]
    inc ax
    mov bx, [top]
    sub bx, [low_]
    inc bx
    mov cx, SIDE
    cmp cx, ax
    jae .wide_enough
    mov cx, ax
.wide_enough:
    cmp cx, bx
    jae .high_enough
    mov cx, bx
.high_enough:
    mov [side], cx
    sub ax, cx
    sar ax, 1
    add ax, [left]
    mov [from_x], ax
    sub bx, cx
    sar bx, 1
    add bx, [low_]
    mov [from_y], bx
    mov di, map             ; where each point goes, and how many go there
    xor bx, bx
    xor dx, dx
.point:
    mov al, bl
    stosb
    shl bx, 1
    inc word [many+bx]
    shr bx, 1
    add dx, SIDE
    cmp dx, [side]
    jb .same
    sub dx, [side]
    inc bx
.same:
    loop .point
    ret

shrink:                     ; the picture to `small`, 32 x 32 colours
    call rewind
    mov di, small
    mov cx, SIDE*SIDE
    mov al, WHITE
    rep stosb
    xor bp, bp              ; the line of the file
.line:
    call read_line
    mov bx, bp
    sub bx, [from_y]
    cmp bp, [low_]
    jb .next
    push bx
    mov si, [left]
.point:
    mov al, [line+si]
    cmp al, WHITE
    je .white
    mov bx, si
    sub bx, [from_x]
    mov bl, [map+bx]
    xor bh, bh
    mov cl, 4
    shl bx, cl
    or bl, al
    shl bx, 1
    inc word [counts+bx]
.white:
    inc si
    cmp si, [right]
    jbe .point
    pop bx
    cmp bp, [top]
    je .last
    mov al, [map+bx]
    cmp al, [map+bx+1]
    je .next
.last:
    call cells
.next:
    inc bp
    cmp bp, [top]
    jbe .line
    ret

cells:                      ; a line of cells is complete: BX = the line in the square
    push bp
    mov al, [map+bx]
    xor ah, ah
    mov si, ax
    shl si, 1
    mov bp, [many+si]       ; lines in it
    neg al
    add al, SIDE-1          ; the lowest comes first
    mov cl, 5
    shl ax, cl
    mov di, ax
    add di, small
    mov si, counts
    xor bx, bx
.cell:
    push bx
    xor dx, dx              ; points that are not white, the most of one colour, that colour
    xor bx, bx
    mov ah, WHITE
    mov cx, 16
.colour:
    push ax
    lodsw
    mov word [si-2], 0
    add dx, ax
    cmp ax, bx
    jbe .fewer
    mov bx, ax
    pop ax
    mov ah, 16
    sub ah, cl
    jmp .counted
.fewer:
    pop ax
.counted:
    loop .colour
    pop bx
    mov cl, ah
    mov ax, dx              ; thin lines have to stay: a third is enough
    add dx, ax
    add dx, ax
    push dx
    mov ax, bp
    mul word [many+bx]
    pop dx
    test dx, dx
    jz .empty
    cmp dx, ax
    jae .ink
.empty:
    mov cl, WHITE
.ink:
    mov al, cl
    stosb
    inc bx
    inc bx
    cmp bx, SIDE*2
    jb .cell
    pop bp
    ret

; ---- Printing ----

sticker:                    ; carry when the user gives up
    call ep_begin
    jc .done
    mov si, small
    mov dl, SIDE/8
.strip:
    call ep_clear
    mov cx, 80h             ; CL = the bit, CH = odd lines
.line:
    xor di, di
.dot:
    lodsb
    call ep_dot
    inc di
    cmp di, SIDE
    jb .dot
    xor ch, 1
    shr cl, 1
    jnz .line
    call ep_send
    jc .done
    dec dl
    jnz .strip
    mov si, spacing
    call ep_text
    jc .done
    mov si, title
    call ep_text
    jc .done
    mov al, 12
    call ep_byte
.done:
    ret

spacing     db 27, '2', 0
title_at    dw name
copies      dw 1
right       dw 0
msg_usage   db 'LABEL prints stickers for cartridges.', 13, 10, 10
            db '  LABEL GAME.BMP              one sticker, with the name of the file', 13, 10
            db '  LABEL GAME.BMP 16           sixteen of them', 13, 10
            db '  LABEL GAME.BMP 16 My game   and with this name', 13, 10
            db '  LABEL GAME.BMP /B           for a black ribbon', 13, 10, 10
            db 'Paint the picture with Paintbrush, or with any program that writes .BMP', 13, 10
            db 'files of 16 colours. White around it is cut off. Put blank labels into the', 13, 10
            db 'printer, and a colour ribbon.', 13, 10, '$'
msg_missing db 'There is no such picture.', 13, 10, '$'
msg_wrong   db 'This is no .BMP picture of 16 colours.', 13, 10, '$'
msg_large   db 'The picture is larger than 640 x 640.', 13, 10, '$'
msg_empty   db 'The picture is all white.', 13, 10, '$'
msg_no_port db 'This computer has no printer port.', 13, 10, '$'
msg_printing db 'Printing: $'
msg_done    db ' done. Click the printer to tear them off.', 13, 10, '$'
msg_stopped db 13, 10, 'Stopped.', 13, 10, '$'
msg_stuck   db 13, 10, 'The printer takes nothing. Is it on, and are there labels in it?', 13, 10
            db 'Any key tries again, Esc stops. $'

%include "epson.inc"

counts      times SIDE*16 dw 0  ; for each cell and colour
many        times SIDE+1 dw 0   ; points of the square in each column or line of cells

section .bss
handle      resw 1
points      resw 2
wide        resw 1
high_       resw 1
row_size    resw 1
block_at    resw 1
dot_at      resw 1
left        resw 1
low_        resw 1
top         resw 1
side        resw 1
from_x      resw 1
from_y      resw 1
name        resb 90
title       resb TITLE_SIZE+1
map         resb LARGEST+1
small       resb SIDE*SIDE
line        resb LARGEST+16
block       resb BLOCK
section .text
