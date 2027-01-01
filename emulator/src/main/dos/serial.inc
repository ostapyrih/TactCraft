; The serial port for our DOS programs: 9600 8N1, received by interrupt into a ring buffer.
; Include it between code and data; reserve BUFFER_SIZE bytes at `buffer` in .bss.

; With BACKGROUND defined the interrupt calls `background` at its end, with DS = CS and interrupts off.

%ifndef BUFFER_SIZE
BUFFER_SIZE equ 4096        ; a power of two
%endif

find_port:                  ; BL = port, 0 to 3. Carry when the computer has no such port.
    xor bh, bh
    shl bx, 1
    push ds
    mov ax, 40h
    mov ds, ax
    mov dx, [bx]
    pop ds
    test dx, dx
    jnz .found
    stc
    ret
.found:
    mov [base], dx
    mov byte [irq], 4       ; COM1 and COM3
    test bl, 2
    jz .irq
    mov byte [irq], 3
.irq:
    clc
    ret

open_port:
%ifdef HOSTED
    cmp word [HOST_MARK], HOST_IS
    je set_line.done        ; the host has it open
%endif
    ; Take over the interrupt
    mov al, [irq]
    add al, 8
    push es
    mov ah, 35h
    int 21h
    mov [old], bx
    mov [old+2], es
    pop es
    mov dx, handler
    mov ah, 25h
    int 21h
    call set_line
    mov cl, [irq]
    mov ah, 1
    shl ah, cl
    not ah
    cli
    in al, 21h
    mov [mask], al
    and al, ah
    out 21h, al
    sti
    ret

set_line:                   ; speed, format and buffers of the port at [base]
    mov dx, [base]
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
    mov al, 7               ; the buffers of a 16550A; an 8250 does not care
    out dx, al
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
.done:
    ret

close_port:
%ifdef HOSTED
    cmp word [HOST_MARK], HOST_IS
    je set_line.done
%endif
    cli
    mov al, [mask]
    out 21h, al
    sti
    mov dx, [base]
    inc dx
    xor al, al
    out dx, al
    inc dx
    out dx, al
    inc dx
    inc dx
    out dx, al
    push ds
    mov al, [irq]
    add al, 8
    lds dx, [old]
    mov ah, 25h
    int 21h
    pop ds
    ret

receive:                    ; the next character in AL, or carry
%ifdef HOSTED
    cmp word [HOST_MARK], HOST_IS
    jne .own
    call far [HOST_RECEIVE]
    ret
.own:
%endif
    push si
    mov si, [head]
    cmp si, [tail]
    stc
    je .done
    mov al, [buffer+si]
    inc si
    and si, BUFFER_SIZE-1
    mov [head], si
    clc
.done:
    pop si
    ret

send:                       ; DL = character, kept
    push dx
    mov ah, dl
    mov dx, [base]
    add dx, 5
.wait:
    in al, dx
    test al, 20h
%ifdef SHARES
    jnz .empty
    call share              ; others may work meanwhile
    jmp .wait
.empty:
%else
    jz .wait
%endif
    sub dx, 5
    mov al, ah
    out dx, al
    pop dx
    ret

handler:
    push ax
    push bx
    push dx
    push ds
    push cs
    pop ds
.next:
    mov dx, [base]
    inc dx
    inc dx
    in al, dx
    test al, 1
    jnz .done
    dec dx
    dec dx
    in al, dx
    mov bx, [tail]
    mov [buffer+bx], al
    inc bx
    and bx, BUFFER_SIZE-1
    cmp bx, [head]
    je .next                ; full: the character is lost
    mov [tail], bx
    jmp .next
.done:
    mov al, 20h
    out 20h, al
%ifdef BACKGROUND
    call background
%endif
    pop ds
    pop dx
    pop bx
    pop ax
    iret

head        dw 0
tail        dw 0

section .bss
base        resw 1
old         resw 2
irq         resb 1
mask        resb 1
buffer      resb BUFFER_SIZE
section .text
