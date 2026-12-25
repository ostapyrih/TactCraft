; With DRIVER defined: DRVLINK.SYS, drives at the other end of a serial cable. In FDCONFIG.SYS:
;     DEVICE=C:\FREEDOS\DRVLINK.SYS 1       the number is the COM port
; It makes three drives: the hard disk of the other computer and its two floppy drives. Of a portable floppy drive only
; the first one works.
; Without it: DRVLINK.COM, which lends the drives of this computer. Usage: DRVLINK [port 1-4]. Esc stops it.
; Build with emulator/tools/build_dos.sh.

%ifdef DRIVER

UNITS equ 3
%include "blockdrv.inc"
%include "drvlink.inc"

TRIES equ 3

base        dw 0
kept        times 5 db 0    ; how a program had set the port: divisor, interrupts, line, modem
media       times UNITS dw 0
asked       times UNITS dw 0

borrow_port:                ; carry when nobody is there. DX = base
    mov dx, [base]
    add dx, 3
    in al, dx
    mov [kept+3], al
    inc dx
    in al, dx
    mov [kept+4], al
    dec dx
    mov al, 80h
    out dx, al
    sub dx, 3
    in al, dx
    mov [kept], al
    inc dx
    in al, dx
    mov [kept+1], al
    inc dx
    inc dx
    mov al, 3
    out dx, al
    dec dx
    dec dx
    in al, dx
    mov [kept+2], al
    dec dx
    xor al, al
    call speed_up
    add dx, 6
    in al, dx
    sub dx, 6
    test al, 20h            ; the other side is ready
    jnz .there
    call return_port
    mov al, ERR_NOT_READY
    stc
.there:
    ret

return_port:                ; keeps AX and the flags
    pushf
    push ax
    mov dx, [base]
    add dx, 5
.wait:                      ; the last character has to leave first
    in al, dx
    test al, 40h
    jz .wait
    dec dx
    dec dx
    mov al, 80h
    out dx, al
    sub dx, 3
    mov al, [kept]
    out dx, al
    inc dx
    mov al, [kept+1]
    out dx, al
    inc dx
    inc dx
    mov al, [kept+3]
    and al, 7Fh
    out dx, al
    dec dx
    xor al, al
    out dx, al
    dec dx
    mov al, [kept+2]
    out dx, al
    add dx, 3
    mov al, [kept+4]
    out dx, al
    pop ax
    popf
    ret

ask:                        ; AL = command, CL = count of sectors
    push ax
    mov bx, SUM_START
    mov al, 'D'
    call put
    mov al, 'L'
    call put
    pop ax
    call put
    mov al, [unit]
    call put
    mov si, sector
    mov ch, 4
.sector:
    lodsb
    call put
    dec ch
    jnz .sector
    mov al, cl
    call put
    jmp put_sum

answer:                     ; AL = error with carry
    call get
    jc .silent
    sub al, 1
    cmc                     ; no carry when it was 0
    ret
.silent:
    mov al, ERR_NOT_READY
    ret

check:
    call borrow_port
    jc .done
    mov al, 'I'
    mov cl, 0
    call ask
    call answer
    jc .return
    call get
    jc .silent
    mov cl, al
    call get
    jc .silent
    mov ah, al
    mov al, cl
    mov bl, [unit]
    xor bh, bh
    shl bx, 1
    cmp ax, [media+bx]
    mov [media+bx], ax
    mov al, 1
    je .fine
    mov al, 0FFh
.fine:
    clc
    jmp .return
.silent:
    mov al, ERR_NOT_READY
    stc
.return:
    call return_port
.done:
    ret

move:
    call borrow_port
    jnc .begin
    ret
.begin:
    mov bp, TRIES
.next:
    mov ax, [count]
    test ax, ax
    jz .done
    cmp ax, MOST
    jbe .few
    mov ax, MOST
.few:
    mov cx, ax
    cmp byte [writing], 0
    jne .write
    push cx
    mov al, 'R'
    call ask
    call answer
    pop cx
    jc .refused
    les di, [buffer]
.read:
    push cx
    call get_sector
    pop cx
    jc .again
    mov [buffer], di
    call .step
    mov bp, TRIES
    loop .read
    jmp .next
.write:
    push cx
    mov al, 'W'
    call ask
    pop cx
    push cx
    lds si, [buffer]
.send:
    push cx
    call put_sector
    pop cx
    loop .send
    push cs
    pop ds
    call answer
    pop cx
    jc .refused
    mov [buffer], si
.sent:
    call .step
    loop .sent
    mov bp, TRIES
    jmp .next
.refused:                   ; noise is worth another try, a missing floppy is not
    cmp al, ERR_DATA
    jne .fail
.again:
    dec bp
    mov al, ERR_DATA
    jz .fail
.drain:                     ; until the rest has gone by
    call get
    jnc .drain
    jmp .next
.fail:
    stc
.done:
    call return_port
    ret
.step:
    add word [sector], 1
    adc word [sector+2], 0
    dec word [count]
    ret

end_of_driver:

setup:
    mov dl, 1
    call find_number
    mov bl, dl
    dec bl
    cmp bl, 4
    jae .none
    xor bh, bh
    shl bx, 1
    mov ax, 40h
    mov es, ax
    mov ax, [es:bx]
    mov [base], ax
    test ax, ax
    jz .none
    add dl, '0'
    mov [msg_port], dl
    mov dx, msg_found
    mov al, UNITS
    jmp .say
.none:
    mov dx, msg_none
    mov al, 0
.say:
    push ax
    mov ah, 9
    int 21h
    pop ax
    ret

msg_found   db 'DRVLINK: three drives for what is at COM'
msg_port    db '1: hard disk or portable drive, A:, B:', 13, 10, '$'
msg_none    db 'DRVLINK: this computer has no such COM port.', 13, 10, '$'

%else

cpu 8086
org 100h
    jmp start

%include "drvlink.inc"

ESC_KEY equ 27

start:
    cld
    mov si, 81h
.option:
    lodsb
    cmp al, 13
    je .chosen
    sub al, '1'
    cmp al, 3
    ja .option
    mov [port], al
.chosen:
    mov bl, [port]
    xor bh, bh
    shl bx, 1
    mov ax, 40h
    mov es, ax
    mov ax, [es:bx]
    mov [base], ax
    mov dx, msg_no_port
    test ax, ax
    jnz .has_port
    mov ah, 9
    int 21h
    mov ax, 4C01h
    int 21h
.has_port:
    mov ax, 2524h           ; a missing floppy is an answer, not a question to the user
    mov dx, critical
    int 21h
    mov ax, 2523h           ; Ctrl+C would leave the interrupt behind
    mov dx, ignore
    int 21h
    mov ax, [es:6Ch]        ; another number each time, so that the other side forgets what it knew
    or al, 1
    mov [media], ax
    mov [media+2], ax
    mov [media+4], ax
    mov al, [es:75h]
    mov [present], al       ; hard disks
    int 11h
    test al, 1
    jz .no_floppies
    mov byte [present+1], 1
    test al, 0C0h
    jz .no_floppies
    mov byte [present+2], 1
.no_floppies:
    mov ah, 0Dh             ; everything to the disks
    int 21h
    mov al, [port]
    add al, '1'
    mov [msg_number], al
    mov dx, msg_title
    mov ah, 9
    int 21h
    mov si, names
    mov bx, present
    mov cx, 3
.name:
    lodsb
    cmp byte [bx], 0
    je .absent
    mov dl, al
    call show
    mov dl, ':'
    call show
    mov dl, ' '
    call show
.absent:
    inc bx
    loop .name
    mov dx, msg_running
    mov ah, 9
    int 21h
    call take_interrupt
    mov dx, [base]
    mov al, 8               ; interrupts through
    call speed_up

wait_for_request:
    mov dx, [base]
    inc dx
    mov al, 1               ; the first character ends the HLT
    out dx, al
    mov ah, 1
    int 16h
    jz .no_key
    xor ah, ah
    int 16h
    cmp al, ESC_KEY
    je leave_program
.no_key:
    mov dx, [base]
    add dx, 5
    cli
    in al, dx
    test al, 1
    jnz .there
    sti
    hlt
    jmp wait_for_request
.there:
    sti
    sub dx, 4
    xor al, al
    out dx, al
    dec dx
    mov bx, SUM_START
    call get
    cmp al, 'D'
    jne wait_for_request
    call get
    jc wait_for_request
    cmp al, 'L'
    jne wait_for_request
    push cs
    pop es
    mov di, command
    mov cx, 7
.request:
    call get
    jc wait_for_request
    stosb
    loop .request
    call get_sum
    jc wait_for_request
    mov al, [command]
    cmp al, 'I'
    je .info
    cmp al, 'R'
    je .read
    cmp al, 'W'
    je .write
    jmp wait_for_request

.info:
    call medium
    mov dx, [base]
    call put
    test al, al
    jnz .to_wait
    call unit_word
    mov ax, [media+bx]
    push ax
    call put
    pop ax
    mov al, ah
    call put
.to_wait:
    jmp wait_for_request

.read:
    mov cl, 25h
    call transfer
    mov dx, [base]
    call put
    test al, al
    jnz .to_wait
    mov si, buffer
    call sectors
.send:
    push cx
    call put_sector
    pop cx
    loop .send
    jmp wait_for_request

.write:
    call sectors
    mov di, buffer
.receive:
    push cx
    call get_sector
    pop cx
    jc .garbled
    loop .receive
    mov cl, 26h
    call transfer
.answer:
    mov dx, [base]
    call put
    jmp wait_for_request
.garbled:
    call get                ; until it is quiet
    jnc .garbled
    mov al, 5               ; data error
    jmp .answer

sectors:                    ; CX = count
    mov cl, [requested]
    xor ch, ch
    cmp cl, MOST
    jbe .done
    mov cl, MOST
.done:
    ret

unit_word:
    mov bl, [drive]
    xor bh, bh
    shl bx, 1
    ret

medium:                     ; Is there such a drive, and still the same floppy in it? AL = status
    mov al, 2
    mov bl, [drive]
    cmp bl, 3
    jae .done
    xor bh, bh
    cmp byte [present+bx], 0
    je .done
    test bl, bl
    jz .fine
    mov dl, bl
    dec dl
    mov ah, 16h
    int 13h
    jnc .fine
    call unit_word
    inc word [media+bx]
    call refresh
.fine:
    xor al, al
.done:
    ret

refresh:                    ; DOS forgets what it knew about the drive
    push ds
    mov bl, [drive]
    xor bh, bh
    mov dl, [numbers+bx]
    inc dl
    mov ah, 32h
    int 21h
    pop ds
    ret

transfer:                   ; CL = interrupt, 25h or 26h. AL = status
    mov [.number], cl
    call medium
    test al, al
    jnz .refused
    mov dl, '<'
    cmp cl, 26h
    je .show
    mov dl, '>'
.show:
    call show
    mov dl, 8
    call show
    call sectors
    mov ax, [first]
    mov [packet], ax
    mov ax, [first+2]
    mov [packet+2], ax
    mov [packet+4], cx
    mov [packet+8], cs
    mov bl, [drive]
    xor bh, bh
    mov al, [numbers+bx]
    mov bx, packet
    mov cx, -1
    push si
    push di
    push bp
    push ds
    push es
    db 0CDh
.number db 25h
    pop bx                  ; it leaves the flags there
    pop es
    pop ds
    pop bp
    pop di
    pop si
    cld
    sti
    jc .error
    xor al, al
.refused:
    ret
.error:
    inc al
    ret

show:                       ; DL
    push ax
    mov ah, 2
    int 21h
    pop ax
    ret

; Only ends HLT: the characters themselves are read by the program.
take_interrupt:
    mov cl, 4
    test byte [port], 1
    jz .line
    mov cl, 3
.line:
    mov al, cl
    add al, 8
    mov [.number], al
    mov [vector], al
    push es
    mov ah, 35h
    int 21h
    mov [old], bx
    mov [old+2], es
    pop es
    mov ah, 25h
    db 0B0h                 ; mov al, number
.number db 0Ch
    mov dx, handler
    int 21h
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

handler:
    push ax
    push dx
    mov dx, [cs:base]
    inc dx
    xor al, al
    out dx, al
    mov al, 20h
    out 20h, al
    pop dx
    pop ax
    iret

critical:
    mov al, 3
ignore:
    iret

leave_program:
    mov dx, [base]
    inc dx
    xor al, al
    out dx, al
    add dx, 3
    out dx, al
    mov al, [mask]
    out 21h, al
    push ds
    mov al, [vector]
    lds dx, [old]
    mov ah, 25h
    int 21h
    pop ds
    mov byte [drive], 0     ; the other side has written to it
.forget:
    mov bl, [drive]
    xor bh, bh
    cmp byte [present+bx], 0
    je .next
    call refresh
.next:
    inc byte [drive]
    cmp byte [drive], 3
    jb .forget
    mov dx, msg_end
    mov ah, 9
    int 21h
    mov ax, 4C00h
    int 21h

port        db 0
present     db 0, 0, 0
numbers     db 2, 0, 1      ; of the drives, for DOS
names       db 'CAB'
media       dw 0, 0, 0
packet      dd 0
            dw 0
            dw buffer, 0

msg_title   db 13, 10, 'DRVLINK lends the drives of this computer at COM'
msg_number  db '1: $'
msg_running db 13, 10, 'The other computer needs DRVLINK.SYS and sees them as new drives.', 13, 10
            db 'Leave this running. Esc stops it.', 13, 10, '$'
msg_end     db 13, 10, 'The drives are yours again.', 13, 10, '$'
msg_no_port db 'This computer has no such COM port.', 13, 10, '$'

section .bss
base        resw 1
old         resw 2
vector      resb 1
mask        resb 1
command     resb 1          ; the request, in this order
drive       resb 1
first       resd 1
requested   resb 1
buffer      resb MOST*512

%endif
