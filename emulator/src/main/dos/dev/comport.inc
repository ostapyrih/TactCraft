; COM1 at 9600 baud. Characters that come in are kept by an interrupt, so none is lost.
; Call com_open first and com_close before you leave. Without com_close the PC crashes later.

COM:    equ 0x3f8               ; COM2 is 0x2f8, and its interrupt is 11 instead of 12
VECTOR: equ 12
MASK:   equ 0x10                ; COM2: 0x08

com_open:
        push es
        mov ax,0x3500+VECTOR
        int 0x21                ; the old handler
        mov [com_old],bx
        mov [com_old+2],es
        pop es
        mov dx,com_handler
        mov ax,0x2500+VECTOR
        int 0x21
        mov dx,COM+3
        mov al,0x80
        out dx,al
        mov dx,COM
        mov al,12               ; 115200 / 9600
        out dx,al
        inc dx
        mov al,0
        out dx,al
        mov dx,COM+3
        mov al,3                ; 8 bits, no parity, 1 stop bit
        out dx,al
        mov dx,COM+1
        mov al,1                ; interrupt for each character
        out dx,al
        mov dx,COM+4
        mov al,0x0b
        out dx,al
        mov dx,COM
        in al,dx
        in al,0x21
        and al,0xff-MASK
        out 0x21,al
        ret

com_close:
        in al,0x21
        or al,MASK
        out 0x21,al
        push ds
        mov dx,[com_old]
        mov ax,[com_old+2]
        mov ds,ax
        mov ax,0x2500+VECTOR
        int 0x21
        pop ds
        ret

com_handler:
        push ax
        push bx
        push dx
        push ds
        push cs
        pop ds
.next:
        mov dx,COM+5
        in al,dx
        test al,1
        jz .done
        mov dx,COM
        in al,dx
        mov bx,[com_in]
        mov [bx+com_ring],al
        inc bl                  ; 256 characters, then it starts again
        mov [com_in],bx
        jmp .next
.done:
        mov al,0x20
        out 0x20,al
        pop ds
        pop dx
        pop bx
        pop ax
        iret

com_read:                       ; AL = the next character, or carry when there is none
        push bx
        mov bx,[com_out]
        cmp bx,[com_in]
        stc
        je .done
        mov al,[bx+com_ring]
        inc bl
        mov [com_out],bx
        clc
.done:
        pop bx
        ret

com_write:                      ; AL
        push dx
        push ax
        mov dx,COM+5
.wait:
        in al,dx
        test al,0x20
        jz .wait
        pop ax
        mov dx,COM
        out dx,al
        pop dx
        ret

com_text:                       ; SI = text that ends with 0
        lodsb
        cmp al,0
        je .done
        call com_write
        jmp com_text
.done:
        ret

com_old: dw 0,0
com_in: dw 0
com_out: dw 0
com_ring: times 256 db 0
