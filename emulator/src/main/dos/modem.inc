; For our DOS programs that work with a telephone modem. Include it after serial.inc.
; The program keeps its stack at `stack_top`, the end of its memory, and calls `shrink` first.

carrier:                    ; carry when there is no connection. Keeps everything else.
    push ax
    push dx
    mov dx, [base]
    add dx, 6
    in al, dx
    test al, 80h
    pop dx
    pop ax
    jnz .there
    stc
    ret
.there:
    clc
    ret

send_text:                  ; characters at SI up to a zero
    lodsb
    test al, al
    jz .done
    mov dl, al
    call send
    jmp send_text
.done:
    ret

clock:                      ; AX = ticks of the BIOS clock, 18 in a second. Read directly, so that DOS sees midnight.
    push ds
    mov ax, 40h
    mov ds, ax
    mov ax, [6Ch]
    pop ds
    ret

pause:                      ; CX = ticks
    call clock
    mov bx, ax
.wait:
%ifdef SHARES
    call rest
%else
    hlt
%endif
    call clock
    sub ax, bx
    cmp ax, cx
    jb .wait
    ret

hang_up:                    ; also without a connection
    call carrier
    jc .commands
    mov cx, 24
    call pause
    mov si, .escape
    call send_text
    mov cx, 24
    call pause
.commands:
    mov si, .hang
    call send_text
    mov cx, 6
    jmp pause
.escape db '+++', 0
.hang   db 'ATH', 13, 0

shrink:                     ; gives memory back, so that another program can run
    mov bx, stack_top+15
    mov cl, 4
    shr bx, cl
    mov ah, 4Ah
    int 21h
    ret

find_xfer:                  ; XFER.COM lies next to this program, whose name follows the environment
    push ds
    push es
    push cs
    pop es
    mov ds, [2Ch]
    xor si, si
.variables:
    lodsb
    test al, al
    jnz .variables
    cmp byte [si], 0
    jne .variables
    add si, 3
    mov di, xfer_path
    mov bx, di
.copy:
    lodsb
    stosb
    cmp al, '\'
    jne .not_directory
    mov bx, di
.not_directory:
    test al, al
    jnz .copy
    pop es
    pop ds
    mov di, bx
    mov si, .name
    mov cx, 9
    rep movsb
    ret
.name db 'XFER.COM', 0

; Runs XFER with the command line that lies at `xfer_line`: its length, then text and 13.
; The port is closed meanwhile. Carry when XFER is missing or the file did not get through.
run_xfer:
%ifdef SHARES
    cmp byte [multi], 0
    je .alone
    jmp run_hosted
.alone:
%endif
    call close_port
    mov ax, cs
    mov word [xfer_block], 0
    mov word [xfer_block+2], xfer_line
    mov [xfer_block+4], ax
    mov word [xfer_block+6], 5Ch
    mov [xfer_block+8], ax
    mov word [xfer_block+10], 6Ch
    mov [xfer_block+12], ax
    mov [xfer_stack], sp
%ifdef WINDOW
    call vk_close
%endif
    mov dx, xfer_path
    mov bx, xfer_block
    mov ax, 4B00h
    int 21h
%ifdef WINDOW
    sbb ax, ax              ; the carry
    mov [cs:xfer_carry], ax
    cli                     ; the stack first
    mov bx, cs
    mov ss, bx
    mov sp, [cs:xfer_stack]
    sti
    mov ds, bx
    call vk_open
    mov byte [pane_new], 1
    shl word [xfer_carry], 1
%endif
    mov bx, cs
    mov ds, bx
    mov es, bx
    cli
    mov ss, bx
    mov sp, [cs:xfer_stack]
    sti
    cld
    pushf
    call open_port
    popf
    jc .missing
    mov ah, 4Dh
    int 21h
    test ax, ax
    jnz .failed
    clc
    ret
.missing:
    mov ah, 9
    mov dx, .msg_missing
    int 21h
.failed:
    stc
    ret
.msg_missing db 'XFER.COM has to be next to this program.', 13, 10, '$'

section .bss
xfer_path   resb 80
xfer_line   resb 128
xfer_block  resb 14
xfer_stack  resw 1
xfer_carry  resw 1
section .text
