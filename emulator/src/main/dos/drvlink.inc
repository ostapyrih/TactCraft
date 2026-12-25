; The language of DRVLINK, spoken at 115200 8N1 by the driver on one side and the program, or a portable floppy
; drive, on the other. The side with the drives only answers.
;     request   'D' 'L', command, drive, sector (4), count (1 to 16), sum (2)
;     'I'       answer: status, number of the medium (2). Another number means another medium
;     'R'       answer: status, then for each sector 512 bytes and their sum (2)
;     'W'       after the request follow the sectors like that. Answer: status
; Status: 0 fine, otherwise the error code of DOS plus 1. A sum is that of the bytes plus 4C44h.

SUM_START   equ 4C44h
MOST        equ 16

; DX = base of the port everywhere. DS = CS.

speed_up:                   ; 115200 8N1, buffers on and empty, both lines on. AL = more for the line register
    push ax
    add dx, 3
    mov al, 80h
    out dx, al
    sub dx, 3
    mov al, 1
    out dx, al
    inc dx
    xor al, al
    out dx, al
    inc dx
    inc dx
    mov al, 3
    out dx, al
    dec dx
    mov al, 7
    out dx, al
    dec dx
    xor al, al
    out dx, al
    add dx, 3
    pop ax
    or al, 3
    out dx, al
    sub dx, 4
    in al, dx
    ret

put:                        ; AL. Adds it to BX.
    push ax
    xor ah, ah
    add bx, ax
    add dx, 5
.wait:
    in al, dx
    test al, 20h
    jz .wait
    sub dx, 5
    pop ax
    out dx, al
    ret

put_sum:
    push bx
    mov al, bl
    call put
    pop bx
    push bx
    mov al, bh
    call put
    pop bx
    ret

put_sector:                 ; from DS:SI, whatever DS is
    mov bx, SUM_START
    mov cx, 512
.next:
    lodsb
    call put
    loop .next
    jmp put_sum

get:                        ; AL, added to BX. Carry after a second of silence.
    push cx
    push ds
    mov cx, 40h
    mov ds, cx
    mov cx, [6Ch]
    add dx, 5
.wait:
    in al, dx
    test al, 1
    jnz .there
    mov ax, [6Ch]
    sub ax, cx
    cmp ax, 20
    jb .wait
    sub dx, 5
    pop ds
    pop cx
    stc
    ret
.there:
    sub dx, 5
    in al, dx
    xor ah, ah
    add bx, ax
    pop ds
    pop cx
    clc
    ret

get_sum:                    ; compares it with BX. Carry when it is wrong.
    push si
    mov si, bx
    call get
    jc .done
    mov cl, al
    call get
    jc .done
    mov ah, al
    mov al, cl
    cmp ax, si
    je .done
    stc
.done:
    pop si
    ret

get_sector:                 ; to ES:DI. Carry when something is wrong, with DI as before.
    push di
    mov bx, SUM_START
    call get                ; the first may take a while
    jc .bad
    stosb
    mov cx, 511
    add dx, 5
    xor ah, ah
.next:                      ; no time for calls on an XT
    push cx
    mov cx, 60000           ; far more than one character takes
.wait:
    in al, dx
    test al, 1
    loopz .wait
    pop cx
    jz .silent
    sub dx, 5
    in al, dx
    add dx, 5
    stosb
    add bx, ax
    loop .next
    sub dx, 5
    call get_sum
    jc .bad
    add sp, 2
    clc
    ret
.silent:
    sub dx, 5
.bad:
    pop di
    stc
    ret
