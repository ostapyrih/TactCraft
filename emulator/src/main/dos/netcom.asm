; NETCOM: a network card made of a COM port. It is a packet driver, so all network programs work with it, and what they
; send goes through a radio modem or a null modem cable to a computer with a real card, where GATE runs.
;   NETCOM 1 [link]    the port, and the same link number as GATE. 1 when it is not there
;   NETCOM             looks for a port by itself. NET does this in a computer without a network card
;   NETCOM STOP        gives port and memory back
; Computers with NETCOM on one frequency also hear each other without any gate. link.inc describes the language.
; Build with emulator/tools/build_dos.sh.

cpu 8086
org 100h

%define BACKGROUND
%define BUFFER_SIZE 2048
%include "linkdef.inc"
HANDLES     equ 8
H_RECEIVER  equ 0           ; 0 when the entry is free
H_LENGTH    equ 4           ; of the type
H_TYPE      equ 5
HANDLE      equ 7
DRIVER_INT  equ 60h

BAD_HANDLE  equ 1
NO_CLASS    equ 2
NO_TYPE     equ 3
BAD_MODE    equ 8
NO_SPACE    equ 9
TYPE_IN_USE equ 10
BAD_COMMAND equ 11
CANT_SEND   equ 12

    jmp init

; ---- What programs call ----

entry:
    jmp short called
    nop
    db 'PKT DRVR', 0        ; programs look for it here
mark        db 'NETCOM', 0  ; and NOVAK for this, because it has to be patient then
patience    dw 110          ; ticks to wait for an answer: NOVAK reads it, too
called:
    push bp
    push es
    push ds
    push di
    push si
    push dx
    push cx
    push bx
    push ax
    mov bp, sp
    cld
    push cs
    pop ds
    mov bl, ah
    xor bh, bh
    mov si, commands
.look:
    lodsb
    cmp al, 0FFh
    je .unknown
    cmp al, bl
    lodsw
    jne .look
    mov bx, [bp+2]
    call ax
    jmp .end
.unknown:
    mov dh, BAD_COMMAND
    stc
.end:
    jc .error
    and byte [bp+22], 0FEh
    jmp .return
.error:
    or byte [bp+22], 1
    mov [bp+7], dh
.return:
    pop ax
    pop bx
    pop cx
    pop dx
    pop si
    pop di
    pop ds
    pop es
    pop bp
    iret

commands:
    db 1
    dw driver_info
    db 2
    dw access
    db 3
    dw release
    db 4
    dw send_packet
    db 5
    dw terminate
    db 6
    dw get_address
    db 7
    dw check_handle
    db 20
    dw set_mode
    db 21
    dw get_mode
    db 0FFh

driver_info:
    mov word [bp+2], 11
    mov word [bp+4], 0100h  ; class 1, number 0
    mov word [bp+6], 1
    mov word [bp+8], mark
    mov [bp+12], cs
    mov byte [bp], 2
    clc
    ret

access:                     ; AL = class, DL = number, DS:SI = type, CX = its length, ES:DI = receiver
    mov dh, NO_CLASS
    cmp byte [bp], 1
    jne .bad
    mov dh, NO_TYPE
    mov cx, [bp+4]
    cmp cx, 2
    ja .bad
    xor ax, ax
    jcxz .no_type
    mov es, [bp+12]
    mov si, [bp+8]
    mov al, [es:si]
    cmp cl, 2
    jb .no_type
    mov ah, [es:si+1]
.no_type:
    mov bx, handles
    xor di, di              ; a free entry
.next:
    cmp word [bx+H_RECEIVER+2], 0
    jne .taken
    test di, di
    jnz .go_on
    mov di, bx
    jmp .go_on
.taken:
    call same_type
    mov dh, TYPE_IN_USE
    je .bad
.go_on:
    add bx, HANDLE
    cmp bx, handles+HANDLES*HANDLE
    jb .next
    mov dh, NO_SPACE
    test di, di
    jz .bad
    mov [di+H_TYPE], ax
    mov [di+H_LENGTH], cl
    mov ax, [bp+10]
    mov [di+H_RECEIVER], ax
    mov ax, [bp+14]
    mov [di+H_RECEIVER+2], ax
    mov [bp], di
    clc
    ret
.bad:
    stc
    ret

same_type:                  ; zero when AX, CL = length, and entry BX mean the same frames, as far as both go
    push dx
    push cx
    mov dx, ax
    xor dx, [bx+H_TYPE]
    cmp cl, [bx+H_LENGTH]
    jbe .shorter
    mov cl, [bx+H_LENGTH]
.shorter:
    cmp cl, 1
    ja .both
    xor dh, dh
    cmp cl, 1
    je .both
    xor dl, dl
.both:
    test dx, dx
    pop cx
    pop dx
    ret

check_handle:               ; BX
    push ax
    push dx
    mov ax, bx
    sub ax, handles
    cmp ax, HANDLES*HANDLE
    jae .bad
    xor dx, dx
    push bx
    mov bx, HANDLE
    div bx
    pop bx
    test dx, dx
    jnz .bad
    cmp word [bx+H_RECEIVER+2], 0
    je .bad
    pop dx
    pop ax
    clc
    ret
.bad:
    pop dx
    pop ax
    mov dh, BAD_HANDLE
    stc
    ret

release:
    call check_handle
    jc .done
    mov word [bx+H_RECEIVER+2], 0
.done:
    ret

get_address:                ; to ES:DI, which has room for CX bytes
    call check_handle
    jc .done
    mov dh, NO_SPACE
    cmp word [bp+4], 6
    jb .done                ; carry
    mov word [bp+4], 6
    mov si, address
    mov di, [bp+10]
    mov cx, 3
    rep movsw
    clc
.done:
    ret

set_mode:                   ; it hears only what is for this computer
    call check_handle
    jc .done
    mov dh, BAD_MODE
    cmp word [bp+4], 3
    je .done
    stc
.done:
    ret

get_mode:
    call check_handle
    jc .done
    mov word [bp], 3
.done:
    ret

send_packet:                ; DS:SI, CX bytes
    mov dh, CANT_SEND
    cmp byte [sending], 0
    jne .bad
    mov cx, [bp+4]
    mov ax, cx
    sub ax, 14
    cmp ax, LONGEST-14
    ja .bad
    mov byte [sending], 1
    sti                     ; it takes long
    push cs
    pop es
    mov ds, [bp+12]
    mov si, [bp+8]
    mov di, outgoing
    push cx
    rep movsb
    pop cx
    push cs
    pop ds
    call ready
    mov dh, CANT_SEND
    jc .busy
    call shorten
    mov si, outgoing
    call send_pieces
    mov byte [sending], 0
    clc
    ret
.busy:
    mov byte [sending], 0
.bad:
    stc
    ret

shorten:                    ; CX bytes at `outgoing`: without what only fills up a short frame
    cmp cx, 60
    ja .done
    mov ax, [outgoing+12]
    cmp ax, 0608h
    jne .not_arp
    mov cx, 42
    ret
.not_arp:
    cmp ax, 0008h
    jne .done
    mov ax, [outgoing+16]
    xchg al, ah
    add ax, 14
    cmp ax, cx
    jae .done
    mov cx, ax
.done:
    ret

ready:                      ; Another program may have used the port. Carry while it still does.
    push cx
    push es
    mov bl, [irq]
    add bl, 8
    xor bh, bh
    shl bx, 1
    shl bx, 1
    xor ax, ax
    mov es, ax
    mov dx, cs
    cmp word [es:bx], handler
    jne .taken
    cmp [es:bx+2], dx
    jne .taken
    mov dx, [base]
    inc dx
    in al, dx
    test al, 1
    jnz .fine
    call set_line
    mov cl, [irq]
    mov ah, 1
    shl ah, cl
    not ah
    cli
    in al, 21h
    and al, ah
    out 21h, al
    sti
    mov si, msg_leave
    call send_text
    mov si, msg_kiss
    call send_text
.fine:
    clc
    jmp .done
.taken:
    stc
.done:
    pop es
    pop cx
    ret

terminate:                  ; not while programs wait for frames
    mov bx, handles
.next:
    cmp word [bx+H_RECEIVER+2], 0
    jne .used
    add bx, HANDLE
    cmp bx, handles+HANDLES*HANDLE
    jb .next
    sti
    call ready
    jc .used
    mov si, msg_leave       ; the modem goes back to commands
    call send_text
    mov dx, [base]
    add dx, 5
.wait:
    in al, dx
    test al, 40h
    jz .wait
    call close_port
    xor ax, ax
    mov es, ax
    cli
    mov [es:DRIVER_INT*4], ax
    mov [es:DRIVER_INT*4+2], ax
    clc
    ret
.used:
    mov dh, CANT_SEND
    stc
    ret

; ---- What comes ----

background:                 ; after each character: works on it with interrupts on, and never twice at once
    cmp byte [working], 0
    jne .done
    mov byte [working], 1
    mov [old_stack], sp
    mov [old_stack+2], ss
    push cs
    pop ss
    mov sp, stack_end
    push cx
    push si
    push di
    push bp
    push es
    push cs
    pop es
    cld
.again:
    sti
    call from_link
    cli
    mov ax, [head]
    cmp ax, [tail]
    jne .again
    pop es
    pop bp
    pop di
    pop si
    pop cx
    mov ss, [old_stack+2]
    mov sp, [old_stack]
    mov byte [working], 0
.done:
    ret

hello:                      ; AL = 1: here is a gate
    mov [gate], al
    ret

arrived:                    ; a frame of CX bytes in `whole`
    test byte [whole], 1
    jnz .for_us
    mov si, whole
    mov di, address
    push cx
    mov cx, 3
    repe cmpsw
    pop cx
    jne .done
.for_us:
    mov di, whole
    add di, cx
.fill:
    cmp cx, 60              ; Ethernet has no shorter frames
    jae .long
    mov byte [di], 0
    inc di
    inc cx
    jmp .fill
.long:
    mov [length], cx
    mov ax, [whole+12]
    mov bx, handles
.next:
    cmp word [bx+H_RECEIVER+2], 0
    je .other
    mov cl, 2
    call same_type
    je .deliver
.other:
    add bx, HANDLE
    cmp bx, handles+HANDLES*HANDLE
    jb .next
.done:
    ret
.deliver:                   ; first the program gives us room, then it hears that the frame is there
    mov cx, [length]
    mov [whose], bx
    xor ax, ax
    call .call
    mov ax, es
    or ax, di
    jz .back
    push di
    mov cx, [length]
    mov si, whole
    shr cx, 1
    rep movsw
    adc cx, cx
    rep movsb
    pop si
    mov cx, [length]
    mov bx, [whose]
    push es
    pop ds
    mov ax, 1
    call .call
.back:
    push cs
    pop es
    ret
.call:
    mov dx, [cs:bx+H_RECEIVER]
    mov [cs:target], dx
    mov dx, [cs:bx+H_RECEIVER+2]
    mov [cs:target+2], dx
    call far [cs:target]
    push cs
    pop ds
    cld
    ret

clock:                      ; AX = clock ticks
    push ds
    mov ax, 40h
    mov ds, ax
    mov ax, [6Ch]
    pop ds
    ret

msg_leave   db FEND, 0FFh, FEND, 0

section .bss
bss_start:
section .text
%include "serial.inc"
%include "link.inc"

; ---- The start ----

init:
    cld
    mov sp, program_end
    mov di, bss_start       ; DOS leaves garbage there
    mov cx, program_end-64
    sub cx, di
    xor al, al
    rep stosb
    mov ah, 4Ah             ; only as much memory as it needs
    mov bx, program_end+15
    mov cl, 4
    shr bx, cl
    int 21h
    mov byte [working], 1   ; nothing in the background yet
    mov byte [link], 1
    call find_driver
    mov si, 81h
    call blanks
    cmp al, 13
    je automatic
    and al, 0DFh
    cmp al, 'S'
    je stop
    cmp byte [there], 0
    jne running
    call number
    jc usage
    dec ax
    cmp ax, 3
    ja usage
    mov [port], al
    call blanks
    cmp al, 13
    je .open
    call number
    jc usage
    dec ax
    cmp ax, 249
    ja usage
    inc ax
    mov [link], al
.open:
    call make_address
    mov bl, [port]
    call find_port
    mov dx, msg_no_port
    jc fail
    call is_free
    mov dx, msg_used
    jc fail
    call try_port
    jmp install
running:
    mov dx, msg_running
fail:
    call print
    mov ax, 4C01h
    int 21h
automatic:
    cmp byte [there], 0
    jne running
    call make_address
.port:
    mov bl, [port]
    call find_port
    jc .next
    call is_free
    jc .next
    mov dx, [base]          ; is something connected and switched on?
    add dx, 6
    in al, dx
    test al, 30h
    jz .next
    call try_port
    cmp byte [speed], 0
    jne install
    cmp byte [gate], 0
    jne install
    mov si, msg_leave
    call send_text
    call close_port
.next:
    inc byte [port]
    cmp byte [port], 4
    jb .port
    mov dx, msg_nothing
    jmp fail

usage:
    mov dx, msg_usage
    jmp fail

install:
    mov al, [port]
    add al, '1'
    mov [msg_port], al
    mov dx, msg_radio
    cmp byte [speed], 0
    jne .link
    mov dx, msg_wire
.link:
    call print
    mov dx, msg_at
    call print
    cmp byte [speed], 3
    jne .fast
    mov word [patience], 250
    mov dx, msg_slow
    call print
.fast:
    mov dx, msg_gate
    cmp byte [gate], 0
    jne .gate
    mov dx, msg_no_gate
.gate:
    call print
    mov ax, 2500h+DRIVER_INT
    mov dx, entry
    int 21h
    push es
    mov es, [2Ch]           ; the variables are not needed any more
    mov ah, 49h
    int 21h
    pop es
    cli
    mov byte [working], 0
    sti
    mov dx, stack_end+15
    mov cl, 4
    shr dx, cl
    mov ax, 3100h
    int 21h

try_port:                   ; opens it and asks the modem and a gate. [speed] and [gate] say who is there
    call open_port
    call greet
    mov cx, 3
.ask:
    push cx
    xor al, al
    call say_hello
    call clock
    mov bx, ax
.wait:
    push bx
    call from_link
    pop bx
    cmp byte [gate], 0
    jne .found
    hlt
    call clock
    sub ax, bx
    cmp byte [speed], 0
    jne .radio
    cmp ax, 9               ; a cable is fast
    jb .wait
    jmp .again
.radio:
    cmp ax, 45
    jb .wait
.again:
    pop cx
    loop .ask
    ret
.found:
    pop cx
    ret

is_free:                    ; carry when a program, perhaps the mouse, listens to the port at [base]
    mov dx, [base]
    inc dx
    in al, dx
    and al, 0Fh
    cmp al, 1
    cmc
    ret

make_address:               ; one that nobody else has, as far as chance goes. The 2 says that it came from no factory
    mov ah, 2Ch             ; the time
    int 21h
    mov ax, dx
    mov cx, 25173
    mul cx
    mov bx, ax
    xor ah, ah
    int 1Ah
    add bx, dx
    cli
    xor al, al              ; the timer counts more than a million times in a second
    out 43h, al
    in al, 40h
    mov ah, al
    in al, 40h
    sti
    mov word [address], 5402h
    mov byte [address+2], 43h
    mov [address+3], bx
    xor al, ah
    mov [address+5], al
    mov [sender], al
    mov [serial], bl
    ret

find_driver:                ; [there] = 1 for any packet driver, 2 for this program. ES = its segment
    mov al, 60h
.next:
    push ax
    mov ah, 35h
    int 21h
    lea di, [bx+3]
    mov si, entry+3
    mov cx, 9
    repe cmpsb
    pop ax
    je .found
    inc al
    cmp al, 80h
    jb .next
    push cs
    pop es
    ret
.found:
    mov byte [there], 1
    mov cx, 7
    repe cmpsb
    jne .other
    mov byte [there], 2
    mov [its_segment], es
.other:
    push cs
    pop es
    ret

stop:
    cmp byte [there], 2
    mov dx, msg_not_there
    jne fail
    mov ah, 5
    int DRIVER_INT
    mov dx, msg_in_use
    jc fail
    mov es, [its_segment]
    mov ah, 49h
    int 21h
    mov dx, msg_stopped
    call print
    mov ax, 4C00h
    int 21h

blanks:                     ; AL = the next character at SI that is none
    lodsb
    cmp al, ' '
    je blanks
    dec si
    ret

number:                     ; AX = the number at SI. Carry when it is none
    xor bx, bx
.digit:
    lodsb
    cmp al, ' '
    jbe .end
    sub al, '0'
    cmp al, 9
    ja .bad
    cbw
    xchg ax, bx
    mov cx, 10
    mul cx
    add bx, ax
    cmp bx, 1000
    jb .digit
.bad:
    stc
    ret
.end:
    dec si
    mov ax, bx
    clc
    ret

print:
    mov ah, 9
    int 21h
    ret

msg_usage   db 'NETCOM 1 [link 1-250]   the network through a radio modem or a cable at COM1', 13, 10
            db 'NETCOM STOP             gives the port back', 13, 10
            db 'At the other end GATE runs on a computer with a network card.', 13, 10, '$'
msg_no_port db 'This computer has no such serial port.', 13, 10, '$'
msg_used    db 'Another program is using this port.', 13, 10, '$'
msg_running db 'The network is running already.', 13, 10, '$'
msg_nothing db 'There is no network card, and no radio modem or GATE answers at a COM port.', 13, 10, '$'
msg_radio   db 'Radio modem$'
msg_wire    db 'Cable$'
msg_at      db ' at COM'
msg_port    db '1. $'
msg_slow    db 'At 1200 baud it is very slow: TERM, then BAUD 9600', 13, 10, '$'
msg_gate    db 'A GATE answers.', 13, 10, '$'
msg_no_gate db 'No GATE answers yet. The link number, and by radio', 13, 10
            db 'the frequency and the speed, must be the same at both ends.', 13, 10, '$'
msg_not_there db 'NETCOM is not running.', 13, 10, '$'
msg_in_use  db 'A program still uses the network, for example drive F:. Restart instead.', 13, 10, '$'
msg_stopped db 'The port is free again.', 13, 10, '$'

section .bss
handles     resb HANDLES*HANDLE
address     resb 6
sending     resb 1
working     resb 1
gate        resb 1
port        resb 1
there       resb 1
its_segment resw 1
length      resw 1
whose       resw 1
target      resw 2
old_stack   resw 2
outgoing    resb LONGEST
            resb 512
stack_end:
            resb 256
program_end:
