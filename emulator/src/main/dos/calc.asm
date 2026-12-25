; CALCULATOR for Vikna. By MidSoft, 1990.
; Numbers have 64 bits and count ten-thousandths, so there are four digits behind the point.
; Build with: nasm -f bin calc.asm -o CALC.COM

cpu 8086
org 100h
%include "vikna.inc"

LEFT        equ 26

start:
main:
    call clear
.next:
    call draw
    call vk_wait
    cmp ax, 27
    je .end
    test ah, ah
    jnz .next
    mov di, keys
    mov cx, keys.end-keys
    cmp al, 13
    jne .small
    mov al, '='
.small:
    cmp al, ','
    jne .letter
    mov al, '.'
.letter:
    cmp al, 'C'
    jne .search
    mov al, 'c'
.search:
    repne scasb
    jne .next
    sub di, keys+1
    shl di, 1
    mov bl, al
    call [does+di]
    jmp .next
.end:
    mov ax, 4C00h
    int 21h

keys        db '0123456789.+-*/=c', 8, 'n'
.end:
does        dw digit, digit, digit, digit, digit, digit, digit, digit, digit, digit
            dw point, operation, operation, operation, operation, equals, clear, back, negate

clear:
    mov di, number
    mov cx, state_end-number
    xor al, al
    rep stosb
    ret

digit:                      ; BL
    sub bl, '0'
    xor bh, bh
    call begin
    cmp byte [point_at], 0
    jne .behind
    cmp word [number+6], 2  ; long enough
    ja .done
    mov cx, 10
    mov si, number
    call multiply_small
    mov ax, 10000
    mul bx
    jmp .add
.behind:
    cmp byte [point_at], 5
    jae .done
    push bx
    mov bl, [point_at]
    shl bx, 1
    mov ax, [powers-2+bx]
    pop bx
    inc byte [point_at]
    mul bx
.add:
    add [number], ax
    adc [number+2], dx
    adc word [number+4], 0
    adc word [number+6], 0
.done:
    ret
powers      dw 1000, 100, 10, 1

begin:                      ; the first digit begins a new number
    cmp byte [typing], 0
    jne .done
    mov byte [typing], 1
    mov byte [failed], 0
    mov byte [point_at], 0
    xor ax, ax
    mov di, number
    stosw
    stosw
    stosw
    stosw
    stosw
.done:
    ret

point:
    call begin
    cmp byte [point_at], 0
    jne .done
    mov byte [point_at], 1
.done:
    ret

back:                       ; takes the last digit away
    cmp byte [typing], 0
    je .done
    mov al, [point_at]
    test al, al
    jz .whole
    dec al
    mov [point_at], al
    jz .done                ; it was the point
    mov bl, al
    xor bh, bh
    shl bx, 1
    mov cx, [powers-2+bx]   ; everything from that digit on
    mov ax, 10
    mul cx
    mov cx, ax
    jmp .cut
.whole:
    mov cx, 10
    mov si, number
    call divide_small
    mov cx, 10000
.cut:
    push cx
    mov si, number
    call divide_small
    pop cx
    mov si, number
    call multiply_small
.done:
    ret

negate:
    xor byte [number+8], 1
    ret

operation:                  ; BL
    push bx
    cmp byte [typing], 0
    je .set                 ; another one instead
    call equals
.set:
    pop bx
    mov [pending], bl
    mov byte [typing], 0
    mov si, number
    mov di, first
    mov cx, 5
    rep movsw
    ret

equals:
    mov byte [typing], 0
    mov byte [point_at], 0
    mov al, [pending]
    mov byte [pending], 0
    cmp al, '+'
    je plus
    cmp al, '-'
    je minus
    cmp al, '*'
    je product
    cmp al, '/'
    je quotient
    ret

minus:
    xor byte [number+8], 1
plus:                       ; number = first + number
    mov al, [first+8]
    cmp al, [number+8]
    jne .differ
    mov si, first
    mov di, number
    mov cx, 4
    clc
.add:
    lodsw
    adc [di], ax
    inc di
    inc di
    loop .add
    jc fail
    cmp byte [number+7], 80h
    jae fail
    ret
.differ:                    ; the smaller from the larger
    mov si, first+6
    mov di, number+6
    mov cx, 4
.compare:
    mov ax, [si]
    cmp ax, [di]
    jne .found
    dec si
    dec si
    dec di
    dec di
    loop .compare
.found:
    mov si, number
    mov di, first           ; first - number
    jae .larger
    xchg si, di
.larger:
    mov dl, [di+8]
    mov bx, number
    mov cx, 4
    clc
.subtract:
    mov ax, [di]
    sbb ax, [si]
    mov [bx], ax
    inc si
    inc si
    inc di
    inc di
    inc bx
    inc bx
    loop .subtract
    mov [number+8], dl
    ret
fail:
    call clear
    mov byte [failed], 1
    ret

product:                      ; number = first * number / 10000
    call sign
    mov di, big
    mov cx, 8
    xor ax, ax
    rep stosw
    xor si, si
.row:
    xor bx, bx
    xor bp, bp              ; carried on
.column:
    mov ax, [first+si]
    mul word [number+bx]
    add ax, bp
    adc dx, 0
    push bx
    add bx, si
    add [big+bx], ax
    adc dx, 0
    pop bx
    mov bp, dx
    inc bx
    inc bx
    cmp bx, 8
    jb .column
    mov [big+8+si], bp
    inc si
    inc si
    cmp si, 8
    jb .row
    mov si, big
    mov cx, 10000
    mov bx, 14
    call divide_small.from
    mov ax, [big+8]
    or ax, [big+10]
    or ax, [big+12]
    or ax, [big+14]
    jnz fail
    cmp byte [big+7], 80h
    jae fail
.take:
    mov si, big
    mov di, number
    mov cx, 4
    rep movsw
    ret

quotient:                       ; number = first * 10000 / number
    mov ax, [number]
    or ax, [number+2]
    or ax, [number+4]
    or ax, [number+6]
    jz fail
    call sign
    mov si, first
    mov di, big
    mov cx, 4
    rep movsw
    mov word [big+8], 0
    mov si, big
    mov cx, 10000
    mov dx, 5
    call multiply_small.words
    mov di, left_over
    mov cx, 5
    xor ax, ax
    rep stosw
    mov dx, 80              ; bit by bit
.bit:
    mov si, big
    mov cx, 10
    clc
.shift:
    rcl word [si], 1
    inc si
    inc si
    loop .shift
    mov si, left_over+8          ; does it fit?
    cmp word [si], 0
    jne .fits
    mov di, number+6
    mov cx, 4
.compare:
    dec si
    dec si
    mov ax, [si]
    cmp ax, [di]
    ja .fits
    jb .next
    dec di
    dec di
    loop .compare
.fits:
    mov si, number
    mov di, left_over
    mov cx, 4
    clc
.subtract:
    lodsw
    sbb [di], ax
    inc di
    inc di
    loop .subtract
    sbb word [di], 0
    or byte [big], 1
.next:
    dec dx
    jnz .bit
    cmp word [big+8], 0
    jne fail
    cmp byte [big+7], 80h
    jae fail
    jmp product.take

sign:
    mov al, [first+8]
    xor [number+8], al
    ret

multiply_small:             ; the four words at SI by CX. Keeps BX and CX.
    mov dx, 4
.words:                     ; or DX words
    push di
    mov di, dx
    push bx
    xor bx, bx
.next:
    mov ax, [si]
    mul cx
    add ax, bx
    adc dx, 0
    mov [si], ax
    mov bx, dx
    inc si
    inc si
    dec di
    jnz .next
    pop bx
    pop di
    ret

divide_small:               ; the four words at SI by CX. DX = rest
    mov bx, 6
.from:                      ; or those up to SI+BX
    xor dx, dx
.next:
    mov ax, [si+bx]
    div cx
    mov [si+bx], ax
    dec bx
    dec bx
    jns .next
    ret

draw:
    call vk_desk
    mov dh, [vk_last_row]
    sub dh, 20
    shr dh, 1
    mov dl, LEFT
    mov [corner], dx
    mov bx, 20*256+29
    mov si, text_title
    call vk_window
    mov byte [text], '0'    ; the number as text, from its end
    mov di, text_end-1
    mov byte [di], 0
    mov si, number
    push di
    mov di, big
    mov cx, 4
    rep movsw
    pop di
    mov bp, 0               ; how many digits
.digit:
    push di
    mov si, big
    mov cx, 10
    call divide_small
    pop di
    add dl, '0'
    inc bp
    cmp bp, 5
    jne .no_point
    cmp byte [di], 0        ; nothing behind it?
    jne .point
    cmp byte [typing], 0
    je .no_point
    cmp byte [point_at], 0
    je .no_point
.point:
    dec di
    mov byte [di], '.'
.no_point:
    cmp bp, 4
    ja .store
    cmp byte [di], 0        ; zeros at the end are not shown, unless somebody types them
    jne .store
    cmp dl, '0'
    jne .store
    mov al, [point_at]
    cmp byte [typing], 0
    je .skip
    test al, al
    jz .skip
    add ax, bp
    cmp al, 5
    jbe .skip
.store:
    dec di
    mov [di], dl
.skip:
    cmp bp, 5
    jb .digit
    mov ax, [big]
    or ax, [big+2]
    or ax, [big+4]
    or ax, [big+6]
    jnz .digit
    cmp byte [number+8], 0
    je .positive
    dec di
    mov byte [di], '-'
.positive:
    mov si, di
    cmp byte [failed], 0
    je .show
    mov si, text_error
.show:
    mov dx, [corner]
    add dx, 2*256+2
    push si
    mov bx, 1*256+25
    mov cx, VK_INK*256+' '
    call vk_fill
    mov al, [pending]
    test al, al
    jz .none
    mov cl, al
    mov bx, 1*256+1
    call vk_fill
.none:
    pop si
    push si
.length:
    lodsb
    test al, al
    jnz .length
    mov ax, si
    pop si
    sub ax, si              ; with its zero
    add dl, 25
    sub dl, al
    mov al, VK_INK
    call vk_print
    mov di, buttons
    mov dx, [corner]
    add dx, 4*256+2
.row:
    push dx
.button:
    mov si, di
    lodsb
    cmp al, 1
    jbe .row_done
    xor ah, ah
    mov cx, ax
    call vk_button
.end:
    lodsb
    test al, al
    jnz .end
    mov di, si
    inc dx
    jmp .button
.row_done:
    pop dx
    add dh, 3
    mov di, si
    test al, al
    jnz .row
    ret

text_title  db 'Calculator', 0
text_error  db 'Error', 0
buttons     db 'c', '  C  ', 0, 8, '  ', 1Bh, '  ', 0, 'n', '  ', 0F1h, '  ', 0, '/', '  ', 0F6h, '  ', 0, 1
            db '7', '  7  ', 0, '8', '  8  ', 0, '9', '  9  ', 0, '*', '  x  ', 0, 1
            db '4', '  4  ', 0, '5', '  5  ', 0, '6', '  6  ', 0, '-', '  -  ', 0, 1
            db '1', '  1  ', 0, '2', '  2  ', 0, '3', '  3  ', 0, '+', '  +  ', 0, 1
            db '0', '  0  ', 0, '.', '  .  ', 0, '=', '     =     ', 0, 0

section .bss
corner      resw 1
number      resw 5          ; the fifth word is 1 below zero
first       resw 5
pending     resb 1          ; what to do with both
typing      resb 1
point_at    resb 1          ; 0 before the point, then 1 and one more for each digit
failed      resb 1
state_end:
big         resw 5
left_over      resw 5          ; has to follow
            resw 2
text        resb 28
text_end:
