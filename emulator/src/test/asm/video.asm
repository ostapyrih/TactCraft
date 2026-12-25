; Shows every mode of an EGA or VGA, one after each key: colours, text and a diagonal line, all through the BIOS.
; A boot sector.
cpu 8086
org 7C00h
start:
    xor ax, ax
    mov ds, ax
    mov ss, ax
    mov sp, 7C00h
    cld
.next:
    mov si, [where]
    lodsb
    mov [where], si
    mov [mode], al
    cmp al, 0FFh
    je .end
    xor ah, ah
    int 10h
    mov si, name
    call puts
    mov al, [mode]
    call hex
    mov ax, 0E0Dh
    int 10h
    mov ax, 0E0Ah
    int 10h
    mov cx, 16              ; a row of blocks in 16 colours
    xor bl, bl
.colour:
    push cx
    mov ah, 9
    mov al, 0DBh
    xor bh, bh
    mov cx, 2
    int 10h
    mov ah, 3
    int 10h
    add dl, 2
    mov ah, 2
    int 10h
    inc bl
    pop cx
    loop .colour
    cmp byte [mode], 7
    je .key
    cmp byte [mode], 4
    jb .key
    cmp byte [mode], 0Dh
    jae .planes
    mov ax, 0B800h          ; the memory of a CGA, filled with something recognisable
    mov es, ax
    xor di, di
    mov cx, 4000h
.fill:
    mov ax, di
    mul ah
    add ax, di
    stosb
    loop .fill
    jmp .key
.planes:
    mov cx, 199
.pixel:
    mov dx, cx
    mov ax, 0C0Eh
    xor bh, bh
    int 10h
    mov ah, 0Dh             ; what was drawn can be read
    int 10h
    cmp al, 0Eh
    je .right
    cmp byte [mode], 11h
    je .right
    cmp byte [mode], 0Fh
    je .right
    mov si, wrong
    call puts
    jmp .key
.right:
    loop .pixel
.key:
    xor ah, ah
    int 16h
    jmp .next
.end:
    mov ax, 3
    int 10h
    mov ax, 1112h           ; 8x8 characters: 43 or 50 rows
    xor bl, bl
    int 10h
    mov cx, 60
.line:
    push cx
    mov al, cl
    call hex
    mov si, line
    call puts
    pop cx
    loop .line
    mov ah, 1Ah             ; which card?
    xor al, al
    int 10h
    call hex
    mov al, bl
    call hex
    mov ah, 12h
    mov bl, 10h
    int 10h
    mov al, bl
    call hex
.stop:
    hlt
    jmp .stop

puts:
    lodsb
    test al, al
    jz .done
    mov ah, 0Eh
    mov bx, 0Fh
    int 10h
    jmp puts
.done:
    ret
hex:
    push bx
    push ax
    mov cl, 4
    shr al, cl
    call .digit
    pop ax
    push ax
    and al, 0Fh
    call .digit
    pop ax
    pop bx
    ret
.digit:
    add al, 90h
    daa
    adc al, 40h
    daa
    mov ah, 0Eh
    mov bx, 0Fh
    int 10h
    ret
where dw modes
mode  db 0
name  db 'Mode ', 0
line  db ' line', 13, 10, 0
wrong db 'WRONG PIXEL', 0
modes db 0, 1, 2, 3, 7, 4, 5, 6, 0Dh, 0Eh, 0Fh, 10h, 11h, 12h, 13h, 0FFh
times 510-($-$$) db 0
dw 0AA55h
