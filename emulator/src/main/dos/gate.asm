; GATE: joins two Ethernet networks through a serial port, over a radio modem or a null modem cable.
; Usage: GATE [port 1-4] [link 1-250]
; Both networks need one computer with GATE. Gates with the same link number on one frequency form one network, so
; there can be more than two. Esc stops it. Build with emulator/tools/build_dos.sh.
;
; It is a bridge: it reads everything on the cable through a packet driver, remembers the addresses it sees there and
; passes on only IP, ARP and Novak frames for others. Never let two gates join the same two networks.
; link.inc says how frames travel on the link. NETCOM speaks that language, too.

cpu 8086
org 100h

%include "linkdef.inc"
SLOTS       equ 8           ; a power of two
SLOT_SIZE   equ LONGEST+4
STATIONS    equ 64
STATION     equ 8           ; address (6), side (1)
SIDE_LAN    equ 1
SIDE_LINK   equ 2
%macro packet_driver 0
    pushf
    cli
    call far [driver]
%endmacro

start:
    cld
    mov di, bss_start       ; DOS leaves garbage there
    mov cx, bss_end
    sub cx, di
    xor al, al
    rep stosb
    mov byte [link], 1
    mov si, 81h
    xor bl, bl
    call number
    jc .chosen
    cmp ax, 1
    jb usage
    cmp ax, 4
    ja usage
    mov bl, al
    dec bl
    push bx
    call number
    pop bx
    jc .chosen
    cmp ax, 1
    jb usage
    cmp ax, 250
    ja usage
    mov [link], al
.chosen:
    call find_port
    mov dx, msg_no_port
    jc fail
    call find_driver
    mov dx, msg_no_driver
    jc fail
    mov dx, ignore          ; Ctrl+C must not leave interrupts behind
    mov ax, 2523h
    int 21h
    xor ah, ah
    int 1Ah
    mov [sender], dl

    mov ax, 0201h           ; receive every type of frame, for any card
    mov bx, 0FFFFh
    xor dl, dl
    xor cx, cx
    mov si, start
    push cs
    pop es
    mov di, receiver
    packet_driver
    push cs
    pop ds
    push cs
    pop es
    mov dx, msg_busy
    jc fail
    mov [handle], ax
    mov bx, ax
    mov ah, 20
    mov cx, 6               ; not only those for this computer
    packet_driver
    push cs
    pop ds
    jnc .listening
    mov dx, msg_deaf
    jmp release
.listening:
    call open_port
    call greet
    mov dx, msg_running
    call print
    call show

main:
    call from_link
    call from_lan
    call clock
    sub ax, [shown_at]
    cmp ax, 9
    jb .shown
    call clock
    mov [shown_at], ax
    cmp byte [changed], 0
    je .shown
    call show
.shown:
    mov ah, 1
    int 16h
    jz .no_key
    xor ah, ah
    int 16h
    cmp al, 27
    je stop
.no_key:
    mov ax, [head]
    cmp ax, [tail]
    jne main
    hlt
    jmp main

stop:
    mov dl, FEND            ; the modem goes back to commands
    call send
    mov dl, 0FFh
    call send
    mov dl, FEND
    call send
    mov dx, [base]
    add dx, 5
.wait:
    in al, dx
    test al, 40h
    jz .wait
    call close_port
    mov bx, [handle]
    mov ah, 20
    mov cx, 3               ; as usual: own frames and broadcasts
    packet_driver
    push cs
    pop ds
    mov dx, msg_stopped
release:
    push dx
    mov bx, [handle]
    mov ah, 3
    packet_driver
    push cs
    pop ds
    pop dx
    call print
    mov ax, 4C00h
    int 21h

usage:
    mov dx, msg_usage
fail:
    call print
    mov ax, 4C01h
    int 21h

ignore:
    iret

number:                     ; the next number at SI in AX. Carry when there is none.
.space:
    lodsb
    cmp al, ' '
    je .space
    cmp al, 13
    je .none
    xor cx, cx
.digit:
    sub al, '0'
    cmp al, 9
    ja .bad
    xor ah, ah
    xchg ax, cx
    mov dx, 10
    mul dx
    add cx, ax
    cmp cx, 1000
    ja .bad
    lodsb
    cmp al, ' '
    ja .digit
    dec si
    mov ax, cx
    clc
    ret
.bad:
    jmp usage
.none:
    dec si
    stc
    ret

find_driver:                ; looks for the signature behind the interrupts 60h to 7Fh
    mov al, 60h
.next:
    push ax
    mov ah, 35h
    int 21h
    lea di, [bx+3]
    mov si, signature
    mov cx, 8
    repe cmpsb
    pop ax
    je .found
    inc al
    cmp al, 80h
    jb .next
    push cs
    pop es
    stc
    ret
.found:
    mov [driver], bx
    mov [driver+2], es
    push cs
    pop es
    clc
    ret

; ---- The modem ----

; ---- From the cable to the link ----

receiver:                   ; called by the packet driver, also inside an interrupt
    test ax, ax
    jnz .stored
    cmp cx, LONGEST
    ja .refuse
    push ax
    push bx
    push dx
    mov bl, [cs:ring_in]
    mov al, bl
    inc al
    and al, SLOTS-1
    cmp al, [cs:ring_out]
    je .full
    xor bh, bh
    mov ax, SLOT_SIZE
    mul bx
    add ax, ring
    mov di, ax
    mov [cs:di], cx
    inc di
    inc di
    push cs
    pop es
    pop dx
    pop bx
    pop ax
    retf
.full:
    inc word [cs:lost]
    mov byte [cs:changed], 1
    pop dx
    pop bx
    pop ax
.refuse:
    xor di, di
    mov es, di
    retf
.stored:
    push ax
    mov al, [cs:ring_in]
    inc al
    and al, SLOTS-1
    mov [cs:ring_in], al
    pop ax
    retf

hello:                      ; a computer without a card looks for a gate. AL = 0 for the question, 1 for the answer
    test al, al
    jnz .done
    mov al, 1
    jmp say_hello
.done:
    ret

from_lan:
    mov bl, [ring_out]
    cmp bl, [ring_in]
    je .nothing
    xor bh, bh
    mov ax, SLOT_SIZE
    mul bx
    add ax, ring
    mov si, ax
    lodsw
    mov cx, ax
    call wanted             ; first of all, so that a full link does not hold up what it need not carry
    jc .remove
    call clock
    sub ax, [sent_at]
    cmp ax, [pace]
    jb .nothing
    call forward
.remove:
    mov al, [ring_out]
    inc al
    and al, SLOTS-1
    mov [ring_out], al
.nothing:
    ret

wanted:                     ; frame at SI, CX bytes: shortens CX to what matters. Carry when it stays here.
    cmp cx, 42
    jb .no
    mov ax, [si+12]
    cmp ax, 0608h           ; ARP
    jne .not_arp
    mov cx, 42
    jmp .type_ok
.not_arp:
    cmp ax, 0B588h          ; the files of a Novak server
    je .type_ok
    cmp ax, 0008h           ; IP
    jne .no
    mov ax, [si+16]
    xchg al, ah
    add ax, 14
    cmp ax, cx
    ja .no
    mov cx, ax
.type_ok:
    lea di, [si+6]
    mov al, SIDE_LAN
    call learn
    jc .no                  ; it lives on the other side: this came through another gate
    test byte [si], 1
    jnz .yes
    mov di, si
    call find
    jc .yes
    cmp al, SIDE_LAN
    je .no
.yes:
    clc
    ret
.no:
    stc
    ret

forward:                    ; frame at SI, CX bytes
    inc word [sent]
    mov byte [changed], 1
    push cx
    call send_pieces
    pop ax
    ; Give a radio modem the time to send it, or its queue would grow without end
    mov cl, [speed]
    test cl, cl
    jz .no_pause
    shr ax, cl
    add ax, 11
.set_pause:
    mov [pace], ax
    call clock
    mov [sent_at], ax
    ret
.no_pause:
    xor ax, ax
    jmp .set_pause

; ---- From the link to the cable ----

arrived:                    ; a frame of CX bytes in `whole`
    mov di, whole+6
    mov al, SIDE_LINK
    call learn
    jc .done                ; our own frame came back
    test byte [whole], 1
    jnz .deliver
    mov di, whole
    call find
    jc .deliver
    cmp al, SIDE_LINK       ; for the network of a third gate
    je .done
.deliver:
    mov cx, [joined]
.fill:
    cmp cx, 60              ; Ethernet has no shorter frames
    jae .long
    mov di, whole
    add di, cx
    mov byte [di], 0
    inc cx
    jmp .fill
.long:
    mov si, whole
    mov ah, 4
    packet_driver
    push cs
    pop ds
    push cs
    pop es
    cld
    inc word [received]
    mov byte [changed], 1
.done:
    ret

; ---- Who lives where ----

find:                       ; the side of the address at DI in AL. Carry when nobody has heard of it. BX = its entry.
    push cx
    push si
    mov bx, stations
    mov cx, STATIONS
.next:
    mov si, bx
    mov al, [si+6]
    test al, al
    jz .other
    mov ax, [si]
    cmp ax, [di]
    jne .other
    mov ax, [si+2]
    cmp ax, [di+2]
    jne .other
    mov ax, [si+4]
    cmp ax, [di+4]
    jne .other
    mov al, [si+6]
    clc
    jmp .done
.other:
    add bx, STATION
    loop .next
    stc
.done:
    pop si
    pop cx
    ret

learn:                      ; the address at DI is on side AL. Carry when it is known to be on the other one.
    push cx
    push si
    push ax
    call find
    pop dx
    jc .new
    cmp al, dl
    je .same
    stc
    jmp .done
.new:
    mov bx, [next_station]
    add bx, STATION
    and bx, STATIONS*STATION-1
    xchg bx, [next_station]
    add bx, stations
    mov ax, [di]
    mov [bx], ax
    mov ax, [di+2]
    mov [bx+2], ax
    mov ax, [di+4]
    mov [bx+4], ax
    mov [bx+6], dl
.same:
    clc
.done:
    pop si
    pop cx
    ret

; ---- Text ----

clock:                      ; AX = clock ticks
    push ds
    mov ax, 40h
    mov ds, ax
    mov ax, [6Ch]
    pop ds
    ret

print:
    mov ah, 9
    int 21h
    ret

show:
    mov byte [changed], 0
    mov dx, msg_sent
    call print
    mov ax, [sent]
    call print_number
    mov dx, msg_received
    call print
    mov ax, [received]
    call print_number
    mov dx, msg_damaged
    call print
    mov ax, [damaged]
    call print_number
    mov dx, msg_lost
    call print
    mov ax, [lost]
    call print_number
    mov dx, msg_spaces
    jmp print

print_number:               ; AX
    mov bx, 10
    xor cx, cx
.digit:
    xor dx, dx
    div bx
    push dx
    inc cx
    test ax, ax
    jnz .digit
.next:
    pop dx
    add dl, '0'
    mov ah, 2
    int 21h
    loop .next
    ret

signature       db 'PKT DRVR'
msg_running     db 'GATE joins this network with the one behind the modem. Esc stops it.', 13, 10, '$'
msg_sent        db 13, 'Frames sent: $'
msg_received    db '   received: $'
msg_damaged     db '   damaged: $'
msg_lost        db '   too many at once: $'
msg_spaces      db '  $'
msg_stopped     db 13, 10, 'Stopped.', 13, 10, '$'
msg_no_port     db 'This computer has no such serial port.', 13, 10, '$'
msg_no_driver   db 'The network is not running. Start it first, for example: NET 5', 13, 10, '$'
msg_busy        db 'Another program is using the network card.', 13, 10, '$'
msg_deaf        db 'This network driver cannot listen to everybody.', 13, 10, '$'
msg_usage       db 'GATE [port 1-4] [link 1-250]', 13, 10
                db 'Joins two networks through a radio modem or a serial cable. Run it on one', 13, 10
                db 'computer of each network, with the same link number.', 13, 10, '$'

section .bss
bss_start:
section .text
%include "serial.inc"
%include "link.inc"

section .bss
driver          resw 2
handle          resw 1
ring_in         resb 1
ring_out        resb 1
sent            resw 1
received        resw 1
lost            resw 1
shown_at        resw 1
sent_at         resw 1
pace            resw 1
next_station    resw 1
stations        resb STATIONS*STATION
ring            resb SLOTS*SLOT_SIZE
bss_end:
