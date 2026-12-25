; CARDDRV.SYS: a drive for memory cards in the reader of a desktop computer. In FDCONFIG.SYS:
;     DEVICE=C:\FREEDOS\CARDDRV.SYS
; The reader is at 3E0h: 0 status (1 card, 2 changed, 4 protected, 8 failed; writing clears "changed"), 1 is A5h,
; 2 size in sectors, 4 sector, 6 command (1 fetch, 2 store), 7 the 512 bytes one after another.
; Build with emulator/tools/build_dos.sh.

UNITS equ 1
%include "blockdrv.inc"

READER equ 3E0h

check:
    mov dx, READER
    in al, dx
    mov ah, al
    mov al, 1
    test ah, 2
    jz .done
    out dx, al
    mov al, 0FFh
.done:
    clc
    ret

move:
    les di, [buffer]
    lds si, [buffer]
.next:
    cmp word [cs:count], 0
    je .done
    mov dx, READER
    in al, dx
    mov ah, al
    mov al, ERR_NOT_READY
    test ah, 1
    jz .fail
    mov dx, READER+4
    mov ax, [cs:sector]
    out dx, al
    inc dx
    mov al, ah
    out dx, al
    inc dx                  ; the command
    mov cx, 512
    cmp byte [cs:writing], 0
    jne .write
    mov al, 1
    out dx, al
    call .failed
    jc .fail
    inc dx
.read:
    in al, dx
    stosb
    loop .read
    jmp .moved
.write:
    push dx
    mov dx, READER
    in al, dx
    pop dx
    test al, 4
    mov al, ERR_PROTECTED
    jnz .fail
    mov al, 0               ; no command: begin with the first byte
    out dx, al
    inc dx
.send:
    lodsb
    out dx, al
    loop .send
    dec dx
    mov al, 2
    out dx, al
    call .failed
    jc .fail
.moved:
    inc word [cs:sector]
    dec word [cs:count]
    jmp .next
.done:
    push cs
    pop ds
    clc
    ret
.fail:
    push cs
    pop ds
    stc
    ret
.failed:
    push dx
    mov dx, READER
    in al, dx
    pop dx
    test al, 8
    jz .fine
    mov al, ERR_SECTOR
    stc
.fine:
    ret

end_of_driver:              ; the rest is needed only once

setup:
    mov dx, READER+1
    in al, dx
    cmp al, 0A5h
    mov dx, msg_none
    mov al, 0
    jne .say
    mov dx, msg_found
    mov al, 1
.say:
    push ax
    mov ah, 9
    int 21h
    pop ax
    ret

msg_found   db 'CARDDRV: the memory card reader is a drive of its own now.', 13, 10, '$'
msg_none    db 'CARDDRV: this computer has no memory card reader.', 13, 10, '$'
