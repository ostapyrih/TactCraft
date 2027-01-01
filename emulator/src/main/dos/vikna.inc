; For programs with windows of their own. Vikna draws them, and tells about keys and the mouse.
; Begin your program with:   cpu 8086 / org 100h / %include "vikna.inc"   and go on at the label `start`.
; Your program starts there with DS = ES = CS. On a computer without Vikna it says so and ends.
; End it with  mov ax, 4C00h / int 21h.
;
; A place is DH = row, DL = column; there are 80 columns and 25 or 30 rows. A size is BH = rows, BL = columns.
; Draw everything again after each key or click: first `vk_desk`, then the window, its texts and its buttons.
; All routines keep the registers in which they do not answer. DS has to be your own segment.

    db 0E9h                 ; a jump over the word by which Vikna knows such programs
    dw vk_start-vk_name
vk_name:    db "VIKNA"

VK_PAPER:   equ 0           ; styles of texts
VK_INK:     equ 1           ; what is chosen, titles
VK_BACK:    equ 4
VK_STATUS:  equ 6
VK_GREY:  equ 7
VK_RED:     equ 12          ; these are like paper on a screen without colours
VK_GREEN:   equ 13
VK_CANVAS:  equ 14          ; your program draws these cells, see vk_painter
VK_BLUE:    equ 15
VK_UP:      equ 0F0h        ; add it to a style for a cell that looks like a button
VK_NOTHING: equ 1FFh        ; a click beside everything

vk_start:
    cld
    mov ax, 3563h           ; is somebody at interrupt 63h?
    int 21h
    db 26h                  ; es: (written so that Tinyasm understands it, too)
    cmp word [bx+2], 4956h  ; 'VI'
    jne .no
    db 26h
    cmp word [bx+4], 4E4Bh  ; 'KN'
    jne .no
    push cs
    pop es
    xor ah, ah
    int 63h
    mov [vk_version], al
    mov [vk_kind], ah
    mov [vk_height], bx
    mov [vk_last_row], dh
    jmp start
.no:
    push cs
    pop es
    mov dx, vk_text
    mov ah, 9
    int 21h
    mov ax, 4C01h
    int 21h
vk_text:    db "This program requires MidSoft Vikna. Start it there.", 13, 10, "$"
vk_version: db 0            ; 1 on a palmtop, 2 or 3
vk_kind:    db 0            ; 0 green screen, 1 CGA, 2 EGA, 3 VGA. Colours need 2 or more.
vk_last_row: db 0            ; 24, or 29 with VGA
vk_height:  dw 0            ; lines in a character

vk_desk:                    ; an empty screen
    mov ah, 1
    jmp vk_call
vk_window:                  ; DS:SI = title, DX = place, BX = size. Its close button means the key 27 (Esc).
    mov ah, 2
    jmp vk_call
vk_print:                   ; DS:SI = text up to a zero, DX = place, AL = style. DL = behind it.
    mov ah, 3
    jmp vk_call
vk_button:                  ; DS:SI = text, DX = place, CX = the key that a click means. DL = behind it.
    mov ah, 4
    jmp vk_call
vk_zone:                    ; clicks at DX in the size BX mean CX. Take numbers from 400h on.
    mov ah, 5
    jmp vk_call
vk_wait:                    ; the next key or click: AX = the character, 100h + its scan code, or what the click means.
    mov cx, 0FFFFh          ; For a click DX = place, BL = 1 left, 2 right button, BH = how often. For a key BL = 0.
vk_event:                   ; the same, but waits only for CX ticks of 1/18 second. Carry when nothing came.
    mov ah, 6
    jmp vk_call
vk_message:                 ; DS:SI = text of up to three lines with 10 between them, waits for OK
    mov ah, 7
    jmp vk_call
vk_confirm:                 ; DS:SI = question. AL = 'Y', 'N' or 27
    mov ah, 8
    jmp vk_call
vk_ask:                     ; DS:SI = question, DS:DI = 52 bytes with the answer so far. Carry when there is none.
    mov ah, 9
    jmp vk_call
vk_fill:                    ; DX = place, BX = size, CL = character, CH = style
    mov ah, 10
    jmp vk_call
vk_icon:                    ; AL = number of a picture of Vikna, DX = place, CL = 1 when it is chosen. 6 columns, 3 rows.
    mov ah, 11
    jmp vk_call
vk_painter:                 ; DS:SI = a routine that Vikna calls (far) for each cell in the style VK_CANVAS, with
    mov ah, 12              ; BX = row * 80 + column, AL = character, ES = the screen
    jmp vk_call
vk_again:                   ; DX = place, BX = size: these cells have to be drawn even if they are the same
    mov ah, 13
    jmp vk_call
vk_close:                   ; before you start another program that writes on the screen
    mov ah, 14
    jmp vk_call
vk_open:                    ; and after it
    mov ah, 15
    jmp vk_call
vk_mouse:                   ; CX, DX = where the mouse is, in points; BL = buttons that are down now (1 left, 2 right)
    mov ah, 16
    jmp vk_call
vk_cells:                   ; DS:SI = characters and styles for the place DX and size BX
    mov ah, 17
vk_call:
    int 63h
    ret

vk_two:                     ; AL = 0 to 99 as two digits to ES:DI
    push ax
    aam
    xchg al, ah
    add ax, 3030h
    stosw
    pop ax
    ret

vk_number:                  ; DX:AX as digits to ES:DI, then a zero there. DI = where that is.
    push ax
    push bx
    push cx
    push dx
    push si
    mov si, 10
    xor cx, cx
.digit:
    mov bx, ax
    mov ax, dx
    xor dx, dx
    div si
    xchg ax, bx
    div si
    push dx
    inc cx
    mov dx, bx
    mov bx, ax
    or bx, dx
    jnz .digit
.show:
    pop ax
    add al, '0'
    stosb
    loop .show
    db 26h
    mov byte [di], 0
    pop si
    pop dx
    pop cx
    pop bx
    pop ax
    ret

vk_add:                     ; text at DS:SI to ES:DI, with its zero. DI = where that is.
    push ax
.next:
    lodsb
    stosb
    test al, al
    jnz .next
    dec di
    pop ax
    ret
