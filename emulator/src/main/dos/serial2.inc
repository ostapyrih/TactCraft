; Two serial ports at once, 9600 8N1, received by interrupt. Like serial.inc, but everything takes the slot
; in DI: 0 for the first port, 2 for the second. Include it between code and data.

BUFFER_SIZE equ 2048        ; a power of two, for each port

find_port:                  ; BL = port, 0 to 3. Carry when the computer has no such port.
    push bx
    push dx
    xor bh, bh
    push bx
    shl bx, 1
    push ds
    mov ax, 40h
    mov ds, ax
    mov dx, [bx]
    pop ds
    pop bx
    mov [base+di], dx
    mov ax, 4               ; COM1 and COM3
    test bl, 1
    jz .irq
    dec ax
.irq:
    mov [irq+di], ax
    cmp dx, 1               ; carry if it is zero
    pop dx
    pop bx
    ret

open_port:
    push bx
    push cx
    push dx
    push es
    mov al, [irq+di]
    add al, 8
    mov ah, 35h
    int 21h
    push di
    shl di, 1
    mov [old+di], bx
    mov [old+di+2], es
    pop di
    mov dx, handler0
    test di, di
    jz .set
    mov dx, handler1
.set:
    mov ah, 25h
    int 21h
    mov dx, [base+di]
    add dx, 3
    mov al, 80h
    out dx, al
    sub dx, 3
    mov al, 12              ; 9600 baud
    out dx, al
    inc dx
    xor al, al
    out dx, al
    inc dx
    inc dx
    mov al, 3
    out dx, al
    dec dx
    dec dx
    mov al, 1               ; interrupt for every character
    out dx, al
    add dx, 3
    mov al, 0Bh             ; on, ready, interrupts connected
    out dx, al
    inc dx
    in al, dx               ; drop what was waiting
    sub dx, 5
    in al, dx
    mov cl, [irq+di]
    mov ah, 1
    shl ah, cl
    not ah
    cli
    in al, 21h
    and al, ah
    out 21h, al
    sti
    pop es
    pop dx
    pop cx
    pop bx
    ret

close_port:
    mov cl, [irq+di]
    mov ah, 1
    shl ah, cl
    cli
    in al, 21h
    or al, ah
    out 21h, al
    sti
    mov dx, [base+di]
    inc dx
    xor al, al
    out dx, al
    add dx, 3
    out dx, al
    push ds
    mov al, [irq+di]
    add al, 8
    push di
    shl di, 1
    lds dx, [old+di]
    pop di
    mov ah, 25h
    int 21h
    pop ds
    ret

receive:                    ; the next character in AL, or carry
    push bx
    mov bx, [head+di]
    cmp bx, [tail+di]
    stc
    je .done
    push bx
    add bx, [buffers+di]
    mov al, [bx]
    pop bx
    inc bx
    and bx, BUFFER_SIZE-1
    mov [head+di], bx
    clc
.done:
    pop bx
    ret

send:                       ; DL = character, kept
    push dx
    mov ah, dl
    mov dx, [base+di]
    add dx, 5
.wait:
    in al, dx
    test al, 20h
    jz .wait
    sub dx, 5
    mov al, ah
    out dx, al
    pop dx
    ret

handler0:
    push di
    xor di, di
    jmp handler
handler1:
    push di
    mov di, 2
handler:
    push ax
    push bx
    push dx
    push ds
    push cs
    pop ds
.next:
    mov dx, [base+di]
    inc dx
    inc dx
    in al, dx
    test al, 1
    jnz .done
    dec dx
    dec dx
    in al, dx
    mov bx, [tail+di]
    push bx
    add bx, [buffers+di]
    mov [bx], al
    pop bx
    inc bx
    and bx, BUFFER_SIZE-1
    cmp bx, [head+di]
    je .next                ; full: the character is lost
    mov [tail+di], bx
    jmp .next
.done:
    mov al, 20h
    out 20h, al
    pop ds
    pop dx
    pop bx
    pop ax
    pop di
    iret

head        dw 0, 0
tail        dw 0, 0
buffers     dw buffer, buffer + BUFFER_SIZE

section .bss
base        resw 2
irq         resw 2
old         resd 2
buffer      resb 2 * BUFFER_SIZE
section .text
