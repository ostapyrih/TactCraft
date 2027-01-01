; TCP/IP for one connection at a time, over the packet driver that NET starts. MOZAIKA and WEBSRV use it.
;   call tcp_start          finds the driver and the settings of the network. Carry: DX = message
;   call tcp_stop           before the program ends, always
;   call tcp_open           to [remote_ip], [remote_port]. Carry: DX = message
;   call tcp_listen         waits for others at [local_port]
;   call tcp_poll           often: works on what has come and sends again what got lost. The program has a routine
;                           `tcp_data`, which gets CX bytes at SI and may change all registers but DS and ES
;   call tcp_send           CX bytes at SI, only when [tcp_unsent] is 0 and up to TCP_BUFFER
;   call tcp_close          after the last byte
;   call tcp_abort
;   call read_host          with NAMES defined: SI = 192.168.1.5, or only 5 or 2.5, or a name, up to a / : or blank.
;                           [remote_ip] = its address, SI = behind it. Carry: DX = message
; NETSET defines DIAGNOSE, too: it works without an address of its own and gets to see what ICMP says.
; [tcp_state] is below, [tcp_ended] says that the other one has sent everything. DS = ES = CS all the time.

ETH         equ 14
IP_         equ ETH
TCP_        equ 34
MSS         equ 536
TCP_BUFFER  equ 4*MSS
IN_LONGEST  equ 14+20+60+MSS
IN_SLOTS    equ 8                   ; a power of two
IN_SLOT     equ IN_LONGEST+2
FIN         equ 1
SYN         equ 2
RST         equ 4
PSH         equ 8
ACK         equ 16

T_CLOSED    equ 0
T_LISTEN    equ 1
T_CALLING   equ 2                   ; our SYN has no answer yet
T_CALLED    equ 3                   ; theirs has got one
T_OPEN      equ 4
T_CLOSING   equ 5                   ; our FIN is on its way
T_CLOSED_US equ 6                   ; and arrived

%macro driver_call 0
    pushf
    cli
    call far [driver]
    push cs                         ; drivers do not keep these
    pop ds
    push cs
    pop es
    cld
%endmacro

tcp_start:
    call read_settings
%ifndef DIAGNOSE
    mov dx, msg_net_off
    jc .no
%endif
    call find_driver
    mov dx, msg_net_off
    jc .no
    mov ax, 0201h
    mov bx, 0FFFFh
    xor dl, dl
    mov cx, 2
    mov si, type_ip
    mov di, tcp_receiver
    driver_call
    mov dx, msg_net_busy
    jc .no
    mov [handle_ip], ax
    mov ax, 0201h
    mov bx, 0FFFFh
    xor dl, dl
    mov cx, 2
    mov si, type_arp
    mov di, tcp_receiver
    driver_call
    mov dx, msg_net_busy
    jc .half
    mov [handle_arp], ax
    mov bx, ax
    mov ah, 6
    mov cx, 6
    mov di, own_mac
    driver_call
    call tcp_clock
    mov [ip_number], ax
    clc
.no:
    ret
.half:
    push dx
    call tcp_stop
    pop dx
    stc
    ret

tcp_stop:
    mov bx, 0FFFFh
    xchg bx, [handle_ip]
    call .release
    mov bx, 0FFFFh
    xchg bx, [handle_arp]
.release:
    cmp bx, 0FFFFh
    je .done
    mov ah, 3
    driver_call
.done:
    ret

find_driver:                        ; looks for the signature behind the interrupts 60h to 7Fh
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

tcp_clock:                          ; AX = clock ticks
    push ds
    mov ax, 40h
    mov ds, ax
    mov ax, [6Ch]
    pop ds
    ret

; ---- Settings: IPADDR, NETMASK and GATEWAY in the file that MTCPCFG names ----

read_settings:                      ; carry without an address
    push ds
    mov ds, [2Ch]
    xor si, si
.variable:
    cmp byte [si], 0
    je .none
    push si
    mov di, text_mtcp
    mov cx, 8
    repe cmpsb
    pop dx
    je .found
.skip:
    lodsb
    test al, al
    jnz .skip
    jmp .variable
.none:
    pop ds
    stc
    ret
.found:
    mov dx, si
    mov ax, 3D00h
    int 21h
    pop ds
    jc .no
    mov bx, ax
    mov dx, in_ring                 ; nothing else is there yet
    mov cx, 2000
    mov ah, 3Fh
    int 21h
    pushf
    push ax
    mov ah, 3Eh
    int 21h
    pop di
    popf
    jc .no
    add di, in_ring
    mov byte [di], 0
    mov si, in_ring
.line:
    cmp byte [si], 0
    je .end
    mov bx, settings_known
.known:
    push si
    mov di, [bx]
    mov cx, 7
    repe cmpsb
    je .this
    pop si
    add bx, 4
    cmp bx, settings_known.end
    jb .known
.rest:
    lodsb
    test al, al
    jz .end
    cmp al, 10
    jne .rest
    jmp .line
.this:
    pop cx
.value:                             ; the rest of the word
    lodsb
    cmp al, 13
    jbe .line
    cmp al, '9'
    ja .value
    cmp al, '0'
    jb .value
    dec si
    mov di, [bx+2]
    call read_ip
    jmp .rest
.end:
    cmp word [own_ip], 1
    ret                             ; carry when it is 0
.no:
    stc
    ret

read_ip:                            ; four numbers with dots at SI to DI. SI = behind them. Carry when they are none
    push bx
    push cx
    mov cx, 4
.part:
    xor bx, bx
    mov ah, 1                       ; no digit yet
.digit:
    mov al, [si]
    sub al, '0'
    cmp al, 9
    ja .end
    inc si
    push ax
    xor ah, ah
    push dx
    xchg ax, bx
    mov dx, 10
    mul dx
    add bx, ax
    pop dx
    pop ax
    xor ah, ah
    cmp bx, 255
    ja .bad
    jmp .digit
.end:
    test ah, ah
    jnz .bad
    mov al, bl
    stosb
    dec cx
    jz .good
    cmp byte [si], '.'
    jne .bad
    inc si
    jmp .part
.good:
    clc
    jmp .done
.bad:
    stc
.done:
    pop cx
    pop bx
    ret

; ---- Frames ----

tcp_receiver:                       ; called by the packet driver, also inside an interrupt
    test ax, ax
    jnz .stored
    cmp cx, IN_LONGEST
    ja .refuse
    push ax
    push bx
    push dx
    mov bl, [cs:in_first]
    mov al, bl
    inc al
    and al, IN_SLOTS-1
    cmp al, [cs:in_last]
    je .full
    xor bh, bh
    mov ax, IN_SLOT
    mul bx
    add ax, in_ring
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
    pop dx
    pop bx
    pop ax
.refuse:
    xor di, di
    mov es, di
    retf
.stored:
    push ax
    mov al, [cs:in_first]
    inc al
    and al, IN_SLOTS-1
    mov [cs:in_first], al
    pop ax
    retf

send_frame:                         ; the CX bytes in `out_frame`
    cmp cx, 60
    jae .long
    mov cx, 60
.long:
    mov si, out_frame
    mov ah, 4
    driver_call
    ret

checksum:                           ; AX = sum of CX bytes at SI and what DX has already, as it goes into a header
    push bx
    push cx
    mov bx, dx
    shr cx, 1
    pushf
    clc
    jcxz .odd
.next:
    lodsw
    adc bx, ax
    loop .next                      ; keeps the carry
.odd:
    adc bx, 0
    adc bx, 0
    popf
    jnc .done
    lodsb
    xor ah, ah
    add bx, ax
    adc bx, 0
.done:
    mov ax, bx
    not ax
    pop cx
    pop bx
    ret

ip_header:                          ; for CX bytes behind it to [remote_ip], AL = protocol. Keeps CX
    push cx
    mov di, out_frame
    mov si, remote_mac
    movsw
    movsw
    movsw
    mov si, own_mac
    movsw
    movsw
    movsw
    mov byte [out_frame+IP_+9], al
    mov ax, 8
    stosw
    mov ax, 45h
    stosw
    mov ax, cx
    add ax, 20
    xchg al, ah
    stosw
    inc word [ip_number]
    mov ax, [ip_number]
    stosw
    xor ax, ax
    stosw
    mov al, 64
    stosb
    inc di
    xor ax, ax
    stosw
    mov si, own_ip
    movsw
    movsw
    mov si, remote_ip
    movsw
    movsw
    mov si, out_frame+IP_
    mov cx, 20
    xor dx, dx
    call checksum
    mov [out_frame+IP_+10], ax
    pop cx
    ret

%ifdef NAMES
udp_send:                           ; CX bytes in `udp_data` to port DX, a number as in the header
    mov ax, [udp_port]
    mov [out_frame+TCP_], ax
    mov [out_frame+TCP_+2], dx
    add cx, 8
    mov ax, cx
    xchg al, ah
    mov [out_frame+TCP_+4], ax
    mov word [out_frame+TCP_+6], 0  ; without a sum
    mov al, 17
    call ip_header
    add cx, TCP_
    jmp send_frame
udp_data    equ out_frame+TCP_+8

; ---- What is meant? ----

read_host:
    mov [host_start], si
    cmp byte [si], '0'
    jb .bad
    cmp byte [si], '9'
    ja .name
    mov di, host_parts
    xor dx, dx                      ; how many parts
.part:
    call .number
    jc .name
    stosb
    inc dx
    cmp byte [si], '.'
    jne .last
    inc si
    cmp dx, 4
    jb .part
    jmp .name
.last:
    call .ends
    jne .name                       ; 3COM
    cmp dx, 3
    je .bad
    push si
    mov si, own_ip                  ; what is missing is as in our own address
    mov di, remote_ip
    mov cx, 4
    sub cx, dx
    rep movsb
    mov si, host_parts
    mov cx, dx
    rep movsb
    pop si
    clc
    ret
.bad:
    mov dx, msg_bad_name
    stc
    ret
.name:
    mov si, [host_start]
    jmp find_name
.ends:                              ; is this the end of a name?
    cmp byte [si], ' '
    jbe .yes
    cmp byte [si], '/'
    je .yes
    cmp byte [si], ':'
    ret
.yes:
    cmp al, al
    ret
.number:                            ; AL. Carry when it is none up to 255
    xor bx, bx
    cmp byte [si], '0'
    jb .none
.digit:
    mov cl, [si]
    sub cl, '0'
    cmp cl, 9
    ja .end
    inc si
    mov al, 10
    mul bl
    xor ch, ch
    add ax, cx
    mov bx, ax
    cmp ax, 255
    jbe .digit
.none:
    stc
    ret
.end:
    cmp byte [si-1], '.'
    je .none
    mov al, bl
    clc
    ret

find_name:                          ; asks the server for names for the address of SI
    mov dx, msg_no_names
    cmp word [name_server], 0
    je .fail
    mov di, host_name               ; labels, each behind its length
    xor cx, cx
.label:
    mov bx, di
    inc di
.letter:
    call read_host.ends
    je .label_end
    lodsb
    cmp al, '.'
    je .dot
    stosb
    cmp di, host_name+HOST_LONGEST
    jb .letter
.bad:
    mov dx, msg_bad_name
.fail:
    stc
    ret
.dot:
    mov cl, 1
.label_end:
    mov ax, di
    sub ax, bx
    dec ax
    jz .bad
    cmp ax, 63
    ja .bad
    mov [bx], al
    jcxz .whole
    dec cx
    jmp .label
.whole:
    xor al, al
    stosb
    mov ax, 0100h                   ; type A, class IN
    stosw
    stosw
    sub di, host_name
    mov [host_size], di
    mov [host_start], si            ; behind it
    mov si, name_server
    mov di, remote_ip
    movsw
    movsw
    call find_mac
    jc .fail
    call tcp_clock
    or ax, 0C000h
    mov [udp_port], ax
    mov word [udp_handler], got_name
    mov byte [name_found], 0
    mov cx, 4
.ask:
    push cx
    mov di, udp_data
    mov ax, [udp_port]              ; as good a number as any
    stosw
    mov ax, 1
    stosw
    mov ax, 0100h
    stosw
    xor ax, ax
    stosw
    stosw
    stosw
    mov si, host_name
    mov cx, [host_size]
    rep movsb
    mov cx, di
    sub cx, udp_data
    mov dx, 3500h
    call udp_send
    call tcp_clock
    mov bx, ax
.wait:
    push bx
    call tcp_poll
    call tcp_idle
    pop bx
    mov dx, msg_stopped
    jc .stop
    cmp byte [name_found], 0
    jne .answered
    call tcp_clock
    sub ax, bx
    cmp ax, 27
    jb .wait
    pop cx
    loop .ask
    mov dx, msg_names_silent
    push cx
.stop:
    pop cx
    mov word [udp_port], 0
    stc
    ret
.answered:
    pop cx
    mov word [udp_port], 0
    mov dx, msg_no_name
    cmp byte [name_found], 1
    jne .unknown
    mov si, name_ip
    mov di, remote_ip
    movsw
    movsw
    mov si, [host_start]
    clc
    ret
.unknown:
    stc
    ret

got_name:                           ; the answer, CX bytes at SI
    cmp cx, 12
    jb .no
    mov ax, [si]
    cmp ax, [udp_port]
    jne .no
    test byte [si+2], 80h
    jz .no
    mov al, 2                       ; no such name
    test byte [si+3], 0Fh
    jnz .set
    mov bx, si
    add bx, cx                      ; the end
    mov dl, [si+7]                  ; answers
    cmp byte [si+5], 1
    jne .no
    add si, 12
    call .skip_name
    add si, 4
.next:
    dec dl
    js .set
    call .skip_name
    lea di, [si+14]
    cmp di, bx
    ja .set
    cmp word [si], 0100h            ; an address?
    jne .other
    cmp word [si+8], 0400h
    jne .other
    add si, 10
    mov di, name_ip
    movsw
    movsw
    mov al, 1
.set:
    mov [name_found], al
.no:
    ret
.other:
    mov ah, [si+8]
    mov cl, [si+9]
    mov ch, ah
    add si, cx
    add si, 10
    jmp .next
.skip_name:
    cmp si, bx
    jae .skipped
    mov cl, [si]
    inc si
    cmp cl, 0C0h
    jae .pointer
    xor ch, ch
    add si, cx
    test cl, cl
    jnz .skip_name
.skipped:
    ret
.pointer:
    inc si
    ret
%endif

; ---- Who has this address? ----

find_mac:                           ; of [remote_ip], or of the gateway when that is in another network. Carry: DX = message
    mov ax, [remote_ip]
    xor ax, [own_ip]
    and ax, [net_mask]
    mov bx, [remote_ip+2]
    xor bx, [own_ip+2]
    and bx, [net_mask+2]
    or ax, bx
    mov si, remote_ip
    jz .near
    mov si, gateway
    mov dx, msg_no_gateway
    cmp word [si], 0
    je .fail
.near:
    mov di, wanted_ip
    movsw
    movsw
    mov byte [mac_known], 0
    mov cx, 4
.again:
    push cx
    mov di, out_frame
    mov ax, 0FFFFh
    stosw
    stosw
    stosw
    mov si, own_mac
    movsw
    movsw
    movsw
    mov si, arp_question
    mov cx, 5
    rep movsw
    mov si, own_mac
    mov cx, 5                       ; own_ip is behind it
    rep movsw
    xor ax, ax
    stosw
    stosw
    stosw
    mov si, wanted_ip
    movsw
    movsw
    mov cx, 42
    call send_frame
    call tcp_clock
    mov bx, ax
.wait:
    push bx
    call tcp_poll
    call tcp_idle
    pop bx
    jc .stopped
    cmp byte [mac_known], 1
    je .found
    call tcp_clock
    sub ax, bx
    cmp ax, 18
    jb .wait
    pop cx
    loop .again
    mov dx, msg_no_computer
.fail:
    stc
    ret
.stopped:
    pop cx
    mov dx, msg_stopped
    stc
    ret
.found:
    pop cx
    clc
    ret

; ---- The connection ----

tcp_open:
    mov byte [tcp_state], T_CLOSED
    call find_mac
    jc .done
    call tcp_clock
    and ax, 3FFFh
    add ax, 1024
    cmp ax, [local_port]            ; not the last one again
    jne .port
    inc ax
.port:
    mov [local_port], ax
    call new_connection
    mov byte [tcp_state], T_CALLING
    call send_syn
.wait:
    call tcp_poll
    call tcp_idle
    mov dx, msg_stopped
    jc .abort
    cmp byte [tcp_state], T_OPEN
    je .good
    cmp byte [tcp_state], T_CALLING
    je .wait
    mov dx, msg_refused
    cmp byte [tcp_failed], 2
    je .fail
    mov dx, msg_no_computer
    jmp .fail
.abort:
    push dx
    call tcp_abort
    pop dx
.fail:
    stc
.done:
    ret
.good:
    clc
    ret

tcp_listen:
    call new_connection
    mov byte [tcp_state], T_LISTEN
    ret

new_connection:
    xor ax, ax
    mov [tcp_unsent], ax
    mov [tcp_ended], al
    mov [tcp_failed], al
    mov [tcp_tries], al
    mov [ack_due], al
    mov [fin_wanted], al
    call tcp_clock
    mov [send_first+2], ax
    mov [send_next+2], ax
    xor ax, ax
    mov [send_first], ax
    mov [send_next], ax
    ret

send_syn:                           ; also the answer to one
    mov word [send_next], 0         ; the numbers of a connection begin at 0 there
    mov al, SYN
    cmp byte [tcp_state], T_CALLING
    je .first
    mov al, SYN+ACK
.first:
    xor cx, cx
    call send_segment
    mov word [send_next], 1
    jmp tcp_touch

tcp_touch:
    call tcp_clock
    mov [sent_at], ax
    ret

tcp_send:                           ; CX bytes at SI
    mov [tcp_unsent], cx
    mov di, send_buffer
    rep movsb
    mov byte [tcp_tries], 0
send_all:                           ; everything in the buffer
    call tcp_touch
    mov ax, [send_first]
    mov [send_next], ax
    mov ax, [send_first+2]
    mov [send_next+2], ax
    mov si, send_buffer
    mov dx, [tcp_unsent]
.next:
    mov cx, dx
    cmp cx, MSS
    jbe .fits
    mov cx, MSS
.fits:
    jcxz .done
    sub dx, cx
    mov al, ACK+PSH
    push dx
    push si
    push cx
    call send_segment
    pop cx
    pop si
    pop dx
    add si, cx
    add [send_next], cx
    adc word [send_next+2], 0
    jmp .next
.done:
    cmp byte [fin_wanted], 1
    jne .open
    mov al, FIN+ACK
    call send_segment
    add word [send_next], 1
    adc word [send_next+2], 0
.open:
    ret

tcp_close:                          ; what is in the buffer goes first
    cmp byte [tcp_state], T_OPEN
    jne tcp_abort
    mov byte [tcp_state], T_CLOSING
    mov byte [fin_wanted], 1
    mov byte [tcp_tries], 0
    jmp send_all

tcp_abort:
    mov al, T_CLOSED
    xchg al, [tcp_state]
    cmp al, T_LISTEN
    jbe .done
    mov al, RST+ACK
    xor cx, cx
    call send_segment
.done:
    ret

send_segment:                       ; AL = flags, CX bytes at SI
    push cx
    mov [out_frame+TCP_+13], al
    mov byte [out_frame+TCP_+12], 50h
    mov di, out_frame+TCP_+20
    mov bx, cx
    test al, SYN
    jz .plain
    mov byte [out_frame+TCP_+12], 60h     ; with the longest segment that we take
    mov ax, 0402h
    stosw
    mov ax, (MSS & 255) << 8 | MSS >> 8
    stosw
    mov bx, 4
.plain:
    rep movsb
    mov di, out_frame+TCP_
    mov ax, [local_port]
    xchg al, ah
    stosw
    mov ax, [remote_port]
    xchg al, ah
    stosw
    mov ax, [send_next+2]
    xchg al, ah
    stosw
    mov ax, [send_next]
    xchg al, ah
    stosw
    xor ax, ax
    test byte [out_frame+TCP_+13], ACK
    jz .no_ack
    mov ax, [expected+2]
    xchg al, ah
.no_ack:
    stosw
    jz .no_ack2
    mov ax, [expected]
    xchg al, ah
.no_ack2:
    stosw
    inc di
    inc di
    mov ax, ((TCP_BUFFER & 255) << 8) | TCP_BUFFER >> 8
    stosw
    xor ax, ax
    stosw
    stosw
    mov byte [ack_due], 0
    lea cx, [bx+20]
    mov al, 6
    call ip_header
    mov dx, cx                      ; the sum has the addresses and the length, too
    add dx, 6
    xchg dl, dh
    mov si, out_frame+IP_+12
    push cx
    add cx, 8
    call checksum
    mov [out_frame+TCP_+16], ax
    pop cx
    add cx, TCP_
    call send_frame
    pop cx
    ret

tcp_poll:
.next:
    mov bl, [in_last]
    cmp bl, [in_first]
    je .empty
    xor bh, bh
    mov ax, IN_SLOT
    mul bx
    add ax, in_ring
    mov si, ax
    lodsw
    mov cx, ax
    call handle_frame
    mov al, [in_last]
    inc al
    and al, IN_SLOTS-1
    mov [in_last], al
    jmp .next
.empty:
    cmp byte [ack_due], 0
    je .answered
    cmp byte [tcp_state], T_CALLED
    jb .answered
    mov al, ACK
    xor cx, cx
    call send_segment
.answered:                          ; is something on its way for too long?
    mov al, [tcp_state]
    cmp al, T_CALLING
    jb .done
    cmp al, T_CLOSED_US
    je .over
    cmp al, T_OPEN
    jne .due
    cmp word [tcp_unsent], 0
    je .done
.due:
    mov cl, [tcp_tries]
    cmp cl, 3
    jbe .shift
    mov cl, 3
.shift:
    mov dx, 14
    shl dx, cl
    call tcp_clock
    sub ax, [sent_at]
    cmp ax, dx
    jb .done
    inc byte [tcp_tries]
    cmp byte [tcp_tries], 9
    jae .give_up
    cmp byte [tcp_state], T_OPEN
    jb .syn
    jmp send_all
.syn:
    jmp send_syn
.give_up:
    call tcp_abort
    mov byte [tcp_failed], 1
.done:
    ret
.over:                              ; the other one has our FIN, but has it ended?
    call tcp_clock
    sub ax, [sent_at]
    cmp ax, 18*20
    ja .give_up
    ret

; ---- What comes in ----

handle_frame:                       ; CX bytes at SI
    cmp cx, 42
    jb .no
    cmp word [si+12], 0608h
    je got_arp
    cmp word [si+12], 0008h
    jne .no
    cmp byte [si+IP_], 45h
    jne .no
%ifdef DIAGNOSE
    cmp word [si+IP_+16], 0FFFFh
    je .ours
%endif
    mov ax, [si+IP_+16]             ; for us?
    cmp ax, [own_ip]
    jne .no
    mov ax, [si+IP_+18]
    cmp ax, [own_ip+2]
    jne .no
.ours:
    test word [si+IP_+6], 0FF3Fh    ; pieces of longer ones
    jnz .no
    mov ax, [si+IP_+2]              ; a short frame has something behind it
    xchg al, ah
    add ax, IP_
    cmp ax, cx
    ja .no
    sub ax, TCP_
    jb .no
    mov cx, ax                      ; bytes behind the header of IP
    cmp byte [si+IP_+9], 6
    je got_segment
    cmp byte [si+IP_+9], 1
    je got_ping
%ifdef NAMES
    cmp byte [si+IP_+9], 17
    je got_udp
%endif
.no:
    ret

%ifdef NAMES
got_udp:
    sub cx, 8
    jb .no
    mov ax, [si+TCP_+2]
    cmp ax, [udp_port]
    jne .no
    test ax, ax
    jz .no
    mov ax, [si+TCP_+4]
    xchg al, ah
    sub ax, 8
    jb .no
    cmp ax, cx
    ja .no
    mov cx, ax
    add si, TCP_+8
    jmp [udp_handler]
.no:
    ret
%endif

got_arp:
%ifdef DIAGNOSE
    cmp word [si+20], 0200h         ; an answer to a question without a sender
    je .answer
%endif
    mov ax, [si+38]                 ; about us?
    cmp ax, [own_ip]
    jne .no
    mov ax, [si+40]
    cmp ax, [own_ip+2]
    jne .no
    cmp word [si+20], 0200h
    je .answer
    push si
    mov di, out_frame                     ; the answer
    add si, 6
    movsw
    movsw
    movsw
    mov si, own_mac
    movsw
    movsw
    movsw
    mov si, arp_answer
    mov cx, 5
    rep movsw
    mov si, own_mac
    mov cx, 5
    rep movsw
    pop si
    add si, 22
    mov cx, 5
    rep movsw
    mov cx, 42
    jmp send_frame
.answer:
    mov ax, [si+28]
    cmp ax, [wanted_ip]
    jne .no
    mov ax, [si+30]
    cmp ax, [wanted_ip+2]
    jne .no
    add si, 22
    mov di, remote_mac
    movsw
    movsw
    movsw
    mov byte [mac_known], 1
.no:
    ret

got_ping:
    cmp byte [si+TCP_], 8
%ifdef DIAGNOSE
    jne icmp_seen                   ; CX bytes at SI+TCP_
%else
    jne got_arp.no
%endif
    push cx
    mov bx, si
    mov di, out_frame
    lea si, [bx+6]
    movsw
    movsw
    movsw
    mov si, own_mac
    movsw
    movsw
    movsw
    lea si, [bx+12]
    add cx, 22
    rep movsb
    mov ax, [bx+IP_+12]             ; the addresses change places
    mov [out_frame+IP_+16], ax
    mov ax, [bx+IP_+14]
    mov [out_frame+IP_+18], ax
    mov ax, [own_ip]
    mov [out_frame+IP_+12], ax
    mov ax, [own_ip+2]
    mov [out_frame+IP_+14], ax
    mov byte [out_frame+IP_+8], 64  ; the way back is as long, whatever was left of theirs
    xor ax, ax
    mov [out_frame+IP_+10], ax
    mov si, out_frame+IP_
    mov cx, 20
    xor dx, dx
    call checksum
    mov [out_frame+IP_+10], ax
    xor ax, ax
    mov [out_frame+TCP_], ax
    mov [out_frame+TCP_+2], ax
    pop cx
    push cx
    mov si, out_frame+TCP_
    xor dx, dx
    call checksum
    mov [out_frame+TCP_+2], ax
    pop cx
    add cx, TCP_
    jmp send_frame

got_segment:
    cmp cx, 20
    jb .no
    mov bx, si
    push cx                         ; is it whole?
    mov dx, cx
    add dx, 6
    xchg dl, dh
    add cx, 8
    lea si, [bx+IP_+12]
    call checksum
    pop cx
    test ax, ax
    jnz .no
    mov ax, [bx+TCP_+2]
    xchg al, ah
    cmp ax, [local_port]
    jne .no
    lea si, [bx+TCP_]               ; the data
    mov al, [si+12]
    push cx
    mov cl, 4
    shr al, cl
    pop cx
    xor ah, ah
    shl ax, 1
    shl ax, 1
    add si, ax
    sub cx, ax
    jb .no
    mov [segment_data], si
    mov [segment_size], cx
    mov ax, [bx+TCP_+4]             ; its numbers
    xchg al, ah
    mov [segment_first+2], ax
    mov ax, [bx+TCP_+6]
    xchg al, ah
    mov [segment_first], ax
    mov dl, [bx+TCP_+13]
    cmp byte [tcp_state], T_LISTEN
    je .new
    cmp byte [tcp_state], T_CLOSED
    je .no
    mov ax, [bx+TCP_]               ; is it from the one we talk with?
    xchg al, ah
    cmp ax, [remote_port]
    jne .no
    mov ax, [bx+IP_+12]
    cmp ax, [remote_ip]
    jne .no
    mov ax, [bx+IP_+14]
    cmp ax, [remote_ip+2]
    jne .no
    test dl, RST
    jnz .reset
    cmp byte [tcp_state], T_CALLING
    je .called
    test dl, SYN
    jz .known
    cmp byte [tcp_state], T_CALLED  ; our answer got lost
    jne .no
    jmp send_syn
.no:
    ret
.reset:
    mov byte [tcp_state], T_CLOSED
    mov byte [tcp_failed], 2
    ret

.new:
    test dl, SYN
    jz .no
    test dl, ACK+RST
    jnz .no
    mov ax, [bx+TCP_]
    xchg al, ah
    mov [remote_port], ax
    lea si, [bx+6]
    mov di, remote_mac
    movsw
    movsw
    movsw
    lea si, [bx+IP_+12]
    mov di, remote_ip
    movsw
    movsw
    call new_connection
    call .begin
    mov byte [tcp_state], T_CALLED
    jmp send_syn

.begin:                             ; their first number is one before the data
    mov ax, [segment_first]
    add ax, 1
    mov [expected], ax
    mov ax, [segment_first+2]
    adc ax, 0
    mov [expected+2], ax
    ret

.called:
    and dl, SYN+ACK
    cmp dl, SYN+ACK
    jne .no
    call .begin
    call .open
    mov byte [ack_due], 1
    ret
.open:
    mov byte [tcp_state], T_OPEN
    mov byte [tcp_tries], 0
    mov word [send_first], 1
    mov word [send_next], 1
    ret

.known:
    test dl, ACK
    jz .no
    push dx
    cmp byte [tcp_state], T_CALLED
    jne .acks
    call .open
.acks:                              ; how much of ours has arrived?
    mov ax, [bx+TCP_+10]
    xchg al, ah
    mov cx, [bx+TCP_+8]
    xchg cl, ch
    sub ax, [send_first]
    sbb cx, [send_first+2]
    jnz .acked                      ; an old one
    test ax, ax
    jz .acked
    mov cx, [tcp_unsent]
    mov dx, cx
    add dl, [fin_wanted]
    adc dh, 0
    cmp ax, dx
    ja .acked                       ; more than we have sent
    add [send_first], ax
    adc word [send_first+2], 0
    mov byte [tcp_tries], 0
    call tcp_touch_keep
    cmp ax, cx
    jbe .data_acked
    mov byte [tcp_state], T_CLOSED_US
    mov byte [fin_wanted], 0
    mov ax, cx
.data_acked:
    sub [tcp_unsent], ax            ; the rest moves to the front
    mov cx, [tcp_unsent]
    jcxz .acked
    mov si, send_buffer
    add si, ax
    mov di, send_buffer
    rep movsb
.acked:
    pop dx
    mov cx, [segment_size]
    test dl, FIN
    jnz .more
    jcxz .end
.more:
    mov byte [ack_due], 1
    mov ax, [segment_first]         ; the next piece? Others come again
    cmp ax, [expected]
    jne .end
    mov ax, [segment_first+2]
    cmp ax, [expected+2]
    jne .end
    add [expected], cx
    adc word [expected+2], 0
    test dl, FIN
    jz .take
    cmp byte [tcp_ended], 1
    je .end
    add word [expected], 1
    adc word [expected+2], 0
    mov byte [tcp_ended], 1
.take:
    jcxz .end
    mov si, [segment_data]
    call tcp_data
.end:
    cmp byte [tcp_state], T_CLOSED_US
    jne .still
    cmp byte [tcp_ended], 1
    jne .still
    mov al, ACK
    xor cx, cx
    call send_segment
    mov byte [tcp_state], T_CLOSED
.still:
    ret

tcp_touch_keep:
    push ax
    call tcp_touch
    pop ax
    ret

signature   db 'PKT DRVR'
type_ip     db 8, 0
type_arp    db 8, 6
arp_question db 8, 6, 0, 1, 8, 0, 6, 4, 0, 1
arp_answer  db 8, 6, 0, 1, 8, 0, 6, 4, 0, 2
text_mtcp   db 'MTCPCFG='
text_ipaddr db 'IPADDR '
text_mask   db 'NETMASK'
text_gateway db 'GATEWAY'
settings_known dw text_ipaddr, own_ip, text_mask, net_mask, text_gateway, gateway
%ifdef NAMES
            dw text_names, name_server
%endif
%ifdef DIAGNOSE
            dw text_auto, automatic
%endif
.end:
%ifdef NAMES
text_names  db 'NAMESER'
name_server dd 0
udp_port    dw 0                    ; ours, as in the header
udp_handler dw 0                    ; gets CX bytes at SI
msg_no_names db 'No server for names is set. Use the address, or start with NET AUTO.$'
msg_names_silent db 'The server for names does not answer.$'
msg_no_name db 'No computer has this name.$'
msg_bad_name db 'This is no address. Good ones are 192.168.1.10, 10 or a name.$'
%endif
%ifdef DIAGNOSE
text_auto   db 'NETAUTO'
automatic   dd 0
%endif
net_mask    db 255, 255, 255, 0
gateway     dd 0
handle_ip   dw 0FFFFh
handle_arp  dw 0FFFFh
own_mac     times 6 db 0            ; these two belong together
own_ip      dd 0
tcp_state   db T_CLOSED
in_first    db 0
in_last     db 0
local_port  dw 0
msg_net_off db 'The network is not running. Start it first, for example: NET 5', 13, 10, '$'
msg_net_busy db 'Another program is using the network card.', 13, 10, '$'
msg_no_gateway db 'That address is in another network, and no GATEWAY is set.$'
msg_no_computer db 'That computer does not answer.$'
%ifndef NO_SERVER_TEXT
%define NO_SERVER_TEXT 'That computer has no web server running.'
%endif
msg_refused db NO_SERVER_TEXT, '$'
msg_stopped db 'Stopped.$'

section .bss
driver      resd 1
ip_number   resw 1
mac_known   resb 1
wanted_ip   resd 1
remote_mac  resb 6
remote_ip   resd 1
remote_port resw 1
tcp_ended   resb 1                  ; the other one has sent everything
tcp_failed  resb 1                  ; 1 no answer, 2 the other one does not want
tcp_unsent  resw 1                  ; bytes that are not acknowledged
tcp_tries   resb 1
ack_due     resb 1
fin_wanted  resb 1
sent_at     resw 1
send_first  resd 1                  ; number of the first byte in the buffer
send_next   resd 1
expected    resd 1                  ; the next one of theirs
segment_first resd 1
segment_data resw 1
segment_size resw 1
send_buffer resb TCP_BUFFER
%ifdef NAMES
HOST_LONGEST equ 100
host_name   resb HOST_LONGEST+6     ; as it goes over the network
host_size   resw 1
host_start  resw 1
host_parts  resb 4
name_ip     resd 1
name_found  resb 1                  ; 1 yes, 2 there is none
%endif
out_frame   resb TCP_+24+MSS+2
in_ring     resb IN_SLOTS*IN_SLOT
section .text
