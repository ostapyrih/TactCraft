; GATE: joins two Ethernet networks through a serial port, over a radio modem or a null modem cable.
; Usage: GATE [port 1-4] [link 1-250]
; Both networks need one computer with GATE. Gates with the same link number on one frequency form one network, so
; there can be more than two. Esc stops it. Build with emulator/tools/build_dos.sh.
;
; It is a bridge: it reads everything on the cable through a packet driver, remembers the addresses it sees there and
; passes on only IP and ARP frames for others. Never let two gates join the same two networks.
; On the link a frame travels in pieces. Each is a KISS frame, as in XFER, with an AX.25 header and then
;     'G', link, sender, frame number, piece number (+80h in the last one), up to PIECE bytes, CRC (2)
; Lost pieces are not repeated: TCP notices and sends again.

cpu 8086
org 100h

PIECE       equ 300
HEADER      equ 16          ; AX.25
TYPE        equ HEADER
LINK        equ HEADER+1
SENDER      equ HEADER+2
SERIAL      equ HEADER+3
INDEX       equ HEADER+4
DATA        equ HEADER+5
FRAME_SIZE  equ DATA+PIECE+2
LONGEST     equ 1514
SLOTS       equ 8           ; a power of two
SLOT_SIZE   equ LONGEST+4
STATIONS    equ 64
STATION     equ 8           ; address (6), side (1)
SIDE_LAN    equ 1
SIDE_LINK   equ 2
FEND        equ 0C0h
FESC        equ 0DBh
TFEND       equ 0DCh
TFESC       equ 0DDh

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

greet:                      ; asks a radio modem for its speed and tells it to pass frames
    mov si, msg_ask
    call send_text
    call clock
    mov bx, ax
.wait:
    call receive
    jnc .character
    hlt
    call clock
    sub ax, bx
    cmp ax, 18
    jb .wait
    jmp .kiss
.character:
    mov ah, [answer+1]      ; the last four characters
    mov [answer], ah
    mov ah, [answer+2]
    mov [answer+1], ah
    mov ah, [answer+3]
    mov [answer+2], ah
    mov [answer+3], al
    cmp word [answer], '12'
    jne .not_slow
    cmp word [answer+2], '00'
    jne .not_slow
    mov byte [speed], 3     ; 1200 baud: eight bytes in each clock tick
.not_slow:
    cmp word [answer], '96'
    jne .wait
    cmp word [answer+2], '00'
    jne .wait
    mov byte [speed], 6
    jmp .wait
.kiss:
    mov si, msg_kiss

send_text:                  ; at SI, up to a zero
    lodsb
    test al, al
    jz .done
    mov dl, al
    call send
    jmp send_text
.done:
    ret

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
    inc byte [serial]
    xor bl, bl              ; piece
.piece:
    push cx
    push si
    mov di, output
    mov si, ax25_header
    mov dx, cx
    mov cx, HEADER/2
    rep movsw
    mov al, 'G'
    stosb
    mov al, [link]
    stosb
    mov al, [sender]
    stosb
    mov al, [serial]
    stosb
    mov al, bl
    cmp dx, PIECE
    ja .more
    or al, 80h
    jmp .index
.more:
    mov dx, PIECE
.index:
    stosb
    pop si
    mov cx, dx
    rep movsb
    push si
    push dx
    call finish
    pop dx
    pop si
    pop cx
    inc bl
    sub cx, dx
    jnz .piece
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

finish:                     ; adds the CRC to `output` and sends it. DI = end of data
    push bx
    mov cx, di
    sub cx, output+HEADER
    mov si, output+HEADER
    call checksum
    mov ax, dx
    stosw
    mov dl, FEND
    call send
    xor dl, dl
    call send
    mov si, output
.next:
    lodsb
    mov dl, al
    cmp al, FEND
    mov ah, TFEND
    je .escape
    cmp al, FESC
    mov ah, TFESC
    jne .plain
.escape:
    mov dl, FESC
    push ax
    call send
    pop ax
    mov dl, ah
.plain:
    call send
    cmp si, di
    jb .next
    mov dl, FEND
    call send
    pop bx
    ret

checksum:                   ; of CX bytes at SI: DX = CRC-16/CCITT
    mov dx, 0FFFFh
.byte:
    lodsb
    xor dh, al
    mov ah, 8
.bit:
    shl dx, 1
    jnc .zero
    xor dx, 1021h
.zero:
    dec ah
    jnz .bit
    loop .byte
    ret

; ---- From the link to the cable ----

from_link:
.next:
    call receive
    jnc .character
    ret
.character:
    cmp al, FEND
    je .end
    cmp byte [escaped], 0
    jne .unescape
    cmp al, FESC
    jne .store
    mov byte [escaped], 1
    jmp .next
.unescape:
    mov byte [escaped], 0
    cmp al, TFEND
    jne .not_fend
    mov al, FEND
    jmp .store
.not_fend:
    cmp al, TFESC
    jne .store
    mov al, FESC
.store:
    mov di, [filled]
    cmp di, FRAME_SIZE+1
    jae .next
    mov [frame-1+di], al    ; the KISS command goes before the frame
    inc word [filled]
    jmp .next
.end:
    mov byte [escaped], 0
    mov cx, [filled]
    mov word [filled], 0
    sub cx, 1+DATA+2
    jbe .next
    cmp byte [frame-1], 0
    jne .next
    push cx
    add cx, DATA-HEADER
    mov si, frame+HEADER
    call checksum
    pop cx
    cmp dx, [si]
    je .whole
    inc word [damaged]
    mov byte [changed], 1
    jmp .next
.whole:
    cmp byte [frame+TYPE], 'G'
    jne .next
    mov al, [link]
    cmp al, [frame+LINK]
    jne .next
    call assemble
    jmp .next

assemble:                   ; a good piece with CX bytes
    mov ax, [frame+SENDER]  ; and the number of the frame
    mov bl, [frame+INDEX]
    and bl, 7Fh
    jnz .goes_on
    mov [origin], ax
    mov byte [expected], 0
    mov word [joined], 0
.goes_on:
    cmp ax, [origin]
    jne .missing
    cmp bl, [expected]
    jne .missing
    inc byte [expected]
    mov di, [joined]
    mov ax, di
    add ax, cx
    cmp ax, LONGEST
    ja .missing
    mov [joined], ax
    add di, whole
    mov si, frame+DATA
    rep movsb
    test byte [frame+INDEX], 80h
    jz .done
    mov byte [expected], 0FFh
    mov cx, [joined]
    cmp cx, 42
    jb .done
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
.missing:
    mov byte [expected], 0FFh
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
; To GATE-0 from GATE-0, an unnumbered frame without a protocol
ax25_header     db 'G'*2, 'A'*2, 'T'*2, 'E'*2, ' '*2, ' '*2, 60h, 'G'*2, 'A'*2, 'T'*2, 'E'*2, ' '*2, ' '*2, 61h, 3, 0F0h
msg_ask         db FEND, 0FFh, FEND, 3, 'BAUD', 13, 0
msg_kiss        db 3, 'KISS ON', 13, 'RESTART', 13, 0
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

section .bss
driver          resw 2
handle          resw 1
sender          resb 1
link            resb 1
serial          resb 1
speed           resb 1
answer          resb 4
ring_in         resb 1
ring_out        resb 1
sent            resw 1
received        resw 1
lost            resw 1
damaged         resw 1
changed         resb 1
shown_at        resw 1
sent_at         resw 1
pace            resw 1
escaped         resb 1
filled          resw 1
origin          resw 1
expected        resb 1
joined          resw 1
next_station    resw 1
stations        resb STATIONS*STATION
output          resb FRAME_SIZE
                resb 2
frame           resb FRAME_SIZE+2
whole           resb LONGEST
ring            resb SLOTS*SLOT_SIZE
bss_end:
