; BATTERY: how full the battery of a palmtop is. ERRORLEVEL is the percentage, or 255 without a battery.
; It asks the ports 2D0h-2D4h: always B7h, percent, bit 0 mains and bit 1 charging, minutes left (FFFFh unknown).
; Build with emulator/tools/build_dos.sh.

GAUGE  equ 2D0h
BLOCKS equ 25

    cpu 8086
    org 100h

    cld
    mov dx, GAUGE
    in al, dx
    cmp al, 0B7h
    je .there
    mov dx, text_none
    call print
    mov ax, 4CFFh
    int 21h
.there:
    inc dx
    in al, dx
    mov [percent], al
    inc dx
    in al, dx
    mov [state], al
    inc dx
    in al, dx
    mov bl, al
    inc dx
    in al, dx
    mov bh, al
    mov [minutes], bx

    mov dx, text_battery
    call print
    mov al, [percent]
    xor ah, ah
    add ax, 3               ; a nearly empty one still shows a block
    mov bl, 100/BLOCKS
    div bl
    mov bl, al
    mov cx, BLOCKS
.block:
    mov dl, 0DBh
    test bl, bl
    jz .light
    dec bl
    jmp .show
.light:
    mov dl, 0B0h
.show:
    mov ah, 2
    int 21h
    loop .block
    mov dx, text_space
    call print
    mov al, [percent]
    xor ah, ah
    call number
    mov dx, text_percent
    call print

    mov dx, text_charging
    test byte [state], 2
    jnz .power
    mov dx, text_mains
    test byte [state], 1
    jnz .power
    mov dx, text_cells
.power:
    call print
    test byte [state], 1
    jnz .end
    cmp word [minutes], 0FFFFh
    je .end
    mov dx, text_left
    call print
    mov ax, [minutes]
    xor dx, dx
    mov bx, 60
    div bx
    push dx
    test ax, ax
    jz .short
    call number
    mov dx, text_hours
    call print
.short:
    pop ax
    call number
    mov dx, text_minutes
    call print
    cmp byte [percent], 20
    ja .end
    mov dx, text_low
    call print
.end:
    mov al, [percent]
    mov ah, 4Ch
    int 21h

print:
    mov ah, 9
    int 21h
    ret

number:                     ; prints AX
    mov bx, 10
    xor cx, cx
.digit:
    xor dx, dx
    div bx
    push dx
    inc cx
    test ax, ax
    jnz .digit
.out:
    pop dx
    add dl, '0'
    mov ah, 2
    int 21h
    loop .out
    ret

text_none     db 'This computer has no battery.', 13, 10, '$'
text_battery  db 'Battery    $'
text_space    db '  $'
text_percent  db '%', 13, 10, 'Power      $'
text_charging db 'mains, charging', 13, 10, '$'
text_mains    db 'mains, battery full', 13, 10, '$'
text_cells    db 'battery', 13, 10, '$'
text_left     db 'Time left  about $'
text_hours    db ' h $'
text_minutes  db ' min', 13, 10, '$'
text_low      db 'Low! Connect the thin cord to an outlet.', 13, 10, '$'

    section .bss
percent resb 1
state   resb 1
minutes resw 1
