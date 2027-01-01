; NETSET: the settings of the network. NET.BAT, CHAT.BAT and the shells use it, but people may, too.
;   NETSET SET 5 [GATE 1] [DNS 10]   this computer is 192.168.1.5. 2.5 is 192.168.2.5, and all four numbers do, too
;   NETSET SET 10.3.0.5/16           the same with another mask than /24
;   NETSET SET AUTO                  a server gives out the address
;   NETSET START                     asks that server, or looks whether somebody else has our address
;   NETSET TEST [who]                looks where the network is broken
;   NETSET TRACE who                shows every router on the way
;   NETSET CHAT|PING|FTP who         starts these programs, which want all four numbers
; The file is the one that MTCPCFG names. NETDIR says where the programs are. Build with emulator/tools/build_dos.sh.
cpu 8086
org 100h

DHCP_SIZE   equ 300
LINE_SIZE   equ 128

start:
    cld
    mov sp, stack_top
    mov di, bss_start               ; DOS leaves garbage there
    mov cx, stack_top-256
    sub cx, di
    xor al, al
    rep stosb
    mov dx, disk_error              ; DOS must not stop everything to ask about a disk
    mov ax, 2524h
    int 21h
    mov dx, on_break
    mov ax, 2523h
    int 21h
    mov si, 81h
    call next_word
    jc usage
    mov bx, commands
.next:
    mov di, [bx]
    call is_word
    je .this
    add bx, 4
    cmp bx, commands.end
    jb .next
    jmp usage
.this:
    mov [words_left], si
    jmp [bx+2]

usage:
    mov dx, msg_usage
fail:
    call print
    mov dx, msg_line
    call print
    mov al, 1
quit:                               ; AL = errorlevel
    push ax
    call tcp_stop
    pop ax
    mov ah, 4Ch
    int 21h

commands    dw text_set, set, text_start, begin, text_test, test_all, text_trace, trace, text_chat, chat, text_ping, ping, text_ftp, ftp
.end:

disk_error:
    mov al, 3
on_break:
    iret

; ---- SET ----

set:
    call next_word
    jc usage
    mov di, text_auto_word
    call is_word
    jne .number
    mov byte [automatic], 1
    jmp .write
.number:
    mov word [own_ip], 192 + (168<<8)
    mov byte [own_ip+2], 1
    mov di, own_ip
    call .address
    call read_mask
.options:
    call next_word
    jc .default
    mov di, text_gate
    call is_word
    mov bx, gateway
    je .value
    mov di, text_dns
    call is_word
    mov bx, name_server
    jne .wrong
.value:
    push bx
    call next_word
    pop di
    jc .wrong
    call .address
    jmp .options
.default:                           ; the router is number 1 as a rule. Nobody asks it as long as all is in one network
    cmp word [gateway], 0
    jne .write
    cmp byte [own_ip+3], 1
    je .write
    mov ax, [own_ip]
    and ax, [net_mask]
    mov [gateway], ax
    mov ax, [own_ip+2]
    and ax, [net_mask+2]
    inc ah
    mov [gateway+2], ax
.write:
    call write_settings
    jmp quit
.address:                           ; `word_` to DI
    push si
    push di
    mov si, word_
    cmp byte [si], '9'
    ja .wrong
    call read_host
    pop di
    pop bx
    jc .wrong
    mov si, remote_ip
    mov al, [si+3]
    dec al
    cmp al, 253
    ja .wrong
    movsw
    movsw
    mov si, bx
    ret
.wrong:
    mov dx, msg_number
    jmp fail

read_mask:                          ; what is behind a / in `word_`
    push si
    mov si, word_
.look:
    lodsb
    cmp al, ' '
    je .done
    cmp al, '/'
    jne .look
    xor bx, bx
.digit:
    lodsb
    cmp al, ' '
    je .end
    sub al, '0'
    cmp al, 9
    ja .bad
    xor ah, ah
    xchg ax, bx
    mov cl, 10
    mul cl
    add bx, ax
    cmp bx, 30
    jbe .digit
.bad:
    mov dx, msg_mask
    jmp fail
.end:
    cmp bx, 8
    jb .bad
    mov ax, 0FFFFh                  ; 32 bits, of which the first BX stay
    mov dx, ax
    mov cx, 32
    sub cx, bx
.shift:
    shl dx, 1
    rcl ax, 1
    loop .shift
    xchg al, ah
    xchg dl, dh
    mov [net_mask], ax
    mov [net_mask+2], dx
.done:
    pop si
    ret

; Everything that is known goes to the file. AL = 0
write_settings:
    mov di, text_mtcpcfg
    call variable
    mov dx, msg_no_file_name
    jc .fail
    push si
    mov di, file
    mov si, line_packet
    call add_text
    cmp byte [automatic], 0
    je .own
    mov si, line_auto
    call add_text
.own:
    mov si, line_ip
    mov bx, own_ip
    call add_setting
    mov si, line_mask
    mov bx, net_mask
    call add_setting
    mov si, line_gate
    mov bx, gateway
    call add_setting
    mov si, line_names
    mov bx, name_server
    call add_setting
    mov si, line_end
    call add_text
    mov byte [di], 0
    push di
    mov di, text_netdir
    call variable
    mov si, share_floppy
    jc .share
    mov si, share_disk
.share:
    pop di
    call add_text
    mov cx, di
    sub cx, file
    pop dx                          ; the name is in the environment
    push cx
    mov ds, [2Ch]
    xor cx, cx
    mov ah, 3Ch
    int 21h
    push cs
    pop ds
    pop cx
    jc .disk
    mov bx, ax
    mov dx, file
    mov ah, 40h
    int 21h
    pushf
    push ax
    mov ah, 3Eh
    int 21h
    pop ax
    popf
    jc .disk
    cmp ax, cx
    jne .disk
    xor al, al
    ret
.disk:
    mov dx, msg_disk
.fail:
    jmp fail

add_setting:                        ; SI = its name, BX = four numbers. Not when they are 0
    cmp word [bx], 0
    je .done
    call add_text
    call add_ip
    mov ax, 0A0Dh
    stosw
.done:
    ret

add_text:                           ; SI up to 0, to DI
    lodsb
    test al, al
    jz .done
    stosb
    jmp add_text
.done:
    ret

add_ip:                             ; the four numbers at BX, to DI
    mov cx, 4
.next:
    mov al, [bx]
    inc bx
    xor ah, ah
    call add_number
    mov al, '.'
    stosb
    loop .next
    dec di
    ret

add_number:                         ; AX to DI
    push bx
    push cx
    push dx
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
    pop ax
    add al, '0'
    stosb
    loop .next
    pop dx
    pop cx
    pop bx
    ret

variable:                           ; DI = name with =. SI = its value in the environment. Carry when it is not there or empty
    push ds
    mov ds, [2Ch]
    xor si, si
.next:
    cmp byte [si], 0
    je .none
    push di
.letter:
    cmp byte [es:di], 0
    je .found
    cmpsb
    je .letter
    dec si
    pop di
.skip:
    lodsb
    test al, al
    jnz .skip
    jmp .next
.found:
    pop di
    cmp byte [si], 0
    je .none
    pop ds
    clc
    ret
.none:
    pop ds
    stc
    ret

; ---- START ----

begin:
    call tcp_start
    jc fail
    call look_at_driver
    cmp byte [automatic], 0
    jne ask_for_address
    cmp word [own_ip], 0
    mov dx, msg_number
    je fail
    call look_for_double
    jnc .alone
    mov dx, msg_double
    call print
    xor al, al
    jmp quit
.alone:
    mov si, own_ip                  ; the server that gives out addresses should know about ours
    mov di, out_frame+28
    movsw
    movsw
    mov cx, 42
    call send_frame
    xor al, al
    jmp quit

ask_for_address:
    mov dx, msg_asking
    call print
    mov si, own_ip                  ; the same as last time, if we can have it
    mov di, wished
    movsw
    movsw
    mov word [attempts], 3
.from_start:
    xor ax, ax
    mov [own_ip], ax
    mov [own_ip+2], ax
    mov byte [say], 1
    mov cx, 3
.discover:
    push cx
    mov byte [heard], 0
    call send_dhcp
    mov al, 2
    call wait_for_dhcp
    pop cx
    jnc .offer
    loop .discover
    mov dx, msg_no_server
    cmp word [wished], 0
    je fail
    mov dx, msg_old_address         ; the old one is as good as it was
    call print
    xor al, al
    jmp quit
.offer:
    mov si, offered
    mov di, wished
    movsw
    movsw
    mov byte [say], 3
    mov cx, 3
.request:
    push cx
    mov byte [heard], 0
    call send_dhcp
    mov al, 5
    call wait_for_dhcp
    pop cx
    jnc .good
    cmp byte [heard], 6
    je .no
    loop .request
.no:
    mov dx, msg_no_server
    jmp fail
.good:
    mov si, offered
    mov di, own_ip
    movsw
    movsw
    mov si, given_mask
    mov di, net_mask
    movsw
    movsw
    mov si, given_gate
    mov di, gateway
    movsw
    movsw
    mov si, given_names
    mov di, name_server
    movsw
    movsw
    call look_for_double            ; somebody may have chosen that number by himself
    jnc .write
    mov si, own_ip
    mov di, wished
    movsw
    movsw
    xor ax, ax
    mov [own_ip], ax
    mov [own_ip+2], ax
    mov byte [say], 4               ; tell the server, and ask for another one
    call send_dhcp
    mov word [wished], 0
    dec word [attempts]
    jnz .from_start
    jmp .no
.write:
    call write_settings
    jmp quit

send_dhcp:                          ; what `say` says, with `wish`
    mov ax, 0FFFFh                  ; to everybody
    mov di, remote_mac
    stosw
    stosw
    stosw
    mov di, remote_ip
    stosw
    stosw
    mov word [udp_port], 4400h
    mov word [udp_handler], got_dhcp
    mov di, udp_data
    mov cx, DHCP_SIZE/2
    xor ax, ax
    rep stosw
    mov word [udp_data], 0101h
    mov byte [udp_data+2], 6
    mov ax, [own_mac+4]             ; any number that others do not use
    mov [udp_data+4], ax
    mov word [udp_data+6], 'TC'
    mov byte [udp_data+10], 80h     ; we cannot hear anything else yet
    mov si, own_mac
    mov di, udp_data+28
    movsw
    movsw
    movsw
    mov di, udp_data+236
    mov ax, 8263h
    stosw
    mov ax, 6353h
    stosw
    mov ax, 0135h
    stosw
    mov al, [say]
    stosb
    cmp word [wished], 0
    je .no_wish
    mov ax, 0432h
    stosw
    mov si, wished
    movsw
    movsw
.no_wish:
    cmp byte [say], 3
    jb .end
    mov ax, 0436h
    stosw
    mov si, server
    movsw
    movsw
.end:
    mov si, dhcp_questions
    mov cx, dhcp_questions.end-dhcp_questions
    rep movsb
    mov cx, DHCP_SIZE
    mov dx, 4300h
    jmp udp_send

wait_for_dhcp:                      ; AL = what we want to hear. Carry when it does not come
    push ax
    call tcp_clock
    mov bx, ax
.wait:
    push bx
    call tcp_poll
    call tcp_idle
    pop bx
    mov dx, msg_stopped
    jc fail
    pop ax
    push ax
    cmp [heard], al
    je .good
    cmp byte [heard], 6
    je .bad
    call tcp_clock
    sub ax, bx
    cmp ax, 40
    jb .wait
.bad:
    pop ax
    stc
    ret
.good:
    pop ax
    clc
    ret

got_dhcp:                           ; CX bytes at SI
    cmp cx, 244
    jb .no
    cmp byte [si], 2
    jne .no
    push cx
    push si
    add si, 28
    mov di, own_mac
    mov cx, 3
    repe cmpsw
    pop si
    pop cx
    jne .no
    mov bx, si
    add bx, cx                      ; the end
    push si
    add si, 16
    mov di, new_offer
    movsw
    movsw
    pop si
    add si, 240
    mov byte [kind], 0
.option:
    cmp si, bx
    jae .end
    lodsb
    test al, al
    jz .option
    cmp al, 255
    je .end
    mov cl, [si]
    inc si
    xor ch, ch
    push cx
    push si
    mov di, kind
    cmp al, 53
    je .kind
    mov di, given_mask
    cmp al, 1
    je .four
    mov di, given_gate
    cmp al, 3
    je .four
    mov di, given_names
    cmp al, 6
    je .four
    mov di, new_server
    cmp al, 54
    jne .skip
.four:
    movsw
    movsw
    jmp .skip
.kind:
    movsb
.skip:
    pop si
    pop cx
    add si, cx
    jmp .option
.end:
    mov al, [kind]
    cmp byte [say], 3
    je .second
    cmp al, 2                       ; the first offer is good enough
    jne .no
    cmp byte [heard], 0
    jne .no
    jmp .take
.second:
    cmp al, 2
    je .no
.take:
    mov [heard], al
    mov si, new_offer
    mov di, offered
    movsw
    movsw
    mov si, new_server
    mov di, server
    movsw
    movsw
.no:
    ret

; ---- TEST ----

test_all:
    call find_driver
    jnc .running
    mov dx, 300h
    in al, dx
    mov dx, msg_no_card
    cmp al, 0FFh
    je fail
    mov dx, msg_net_off
    jmp fail
.running:
    call tcp_start
    jc fail
    call look_at_driver
    mov dx, msg_no_address
    cmp word [own_ip], 0
    je fail
    mov dx, msg_card
    call print
    mov si, own_mac
    mov di, file
    mov cx, 6
.mac:
    lodsb
    mov ah, al
    shr al, 1
    shr al, 1
    shr al, 1
    shr al, 1
    call .digit
    mov al, ah
    and al, 15
    call .digit
    mov al, ':'
    stosb
    loop .mac
    mov byte [di-1], '$'
    mov dx, file
    call print
    mov dx, msg_try
    call print
    call look_for_double
    pushf
    call cable_is_good
    jnc .cable
    popf
    mov dx, msg_no_cable
    jmp fail
.cable:
    mov dx, msg_cable
    call print
    mov bx, own_ip
    call print_ip
    popf
    mov dx, msg_alone
    jnc .alone
    mov dx, msg_double
.alone:
    call print
    mov si, [words_left]
    call next_word
    jnc .who
    mov dx, msg_gate                ; without a name: those that others depend on
    mov bx, gateway
    call test_helper
    mov dx, msg_names
    mov bx, name_server
    call test_helper
    mov dx, msg_fine
    call print
    xor al, al
    jmp quit
.who:
    mov dx, msg_who
    call print
    mov si, word_
    call read_host
    jc fail
    mov bx, remote_ip
    call print_ip
    mov dx, msg_line
    call print
    call is_near
    jz .near
    mov dx, msg_way
    call print
    mov bx, gateway
    call print_ip
    call find_mac
    mov dx, msg_no_router
    jc fail
    mov dx, msg_answers
    call print
    jmp .ping
.near:
    call find_mac
    mov dx, msg_nobody
    jc fail
.ping:
    call send_ping
    jnc .answer
    mov dx, msg_silent
    mov al, [icmp_type]
    cmp al, 11
    je .circle
    cmp al, 3
    jne fail
    mov dx, msg_router
    call print
    mov bx, icmp_from
    call print_ip
    mov dx, msg_no_way
    cmp byte [icmp_code], 0
    je fail
    mov dx, msg_not_there
    jmp fail
.circle:
    mov dx, msg_circle
    jmp fail
.answer:
    push ax
    mov dx, msg_answer
    call print
    pop ax
    mov cx, 55                      ; milliseconds in a tick
    mul cx
    mov di, file
    call add_number
    mov byte [di], '$'
    mov dx, file
    call print
    mov dx, msg_ms
    call print
    xor al, al
    jmp quit

test_all.digit:
    add al, '0'
    cmp al, '9'
    jbe .put
    add al, 'A'-'0'-10
.put:
    stosb
    ret

is_near:                            ; zero when [remote_ip] is in our network
    mov ax, [remote_ip]
    xor ax, [own_ip]
    and ax, [net_mask]
    mov bx, [remote_ip+2]
    xor bx, [own_ip+2]
    and bx, [net_mask+2]
    or ax, bx
    ret

test_helper:                        ; DX = what it is, BX = its address or 0
    cmp word [bx], 0
    je .none
    push bx
    call print
    pop bx
    push bx
    call print_ip
    pop si
    mov di, remote_ip
    movsw
    movsw
    call find_mac
    mov dx, msg_is_silent
    jc .say
    call send_ping
    mov dx, msg_is_silent
    jc .say
    mov dx, msg_answers
.say:
    call print
.none:
    ret

; ---- TRACE ----

trace:
    call next_word
    jc .usage
    call tcp_start
    jc .fail
    cmp word [own_ip], 0
    mov dx, msg_no_address
    je .fail
    mov si, word_
    call read_host
    jc .fail
    mov dx, msg_trace
    call print
    mov bx, remote_ip
    call print_ip
    mov dx, msg_trace_end
    call print
    call find_mac
    mov dx, msg_nobody
    jnc .next
    call is_near
    jz .fail
    mov dx, msg_no_router
.fail:
    jmp fail
.usage:
    jmp usage
.next:
    inc byte [hops]
    mov al, [hops]
    mov di, file
    mov byte [di], ' '
    cmp al, 10
    jae .wide
    inc di
.wide:
    xor ah, ah
    call add_number
    mov ax, '  '
    stosw
    mov byte [di], '$'
    mov dx, file
    call print
    call send_ping
    pushf
    push ax
    cmp byte [icmp_type], 255
    je .silent
    mov byte [quiet_hops], 0
    mov bx, icmp_from
    mov di, file
    call add_ip
.pad:
    mov al, ' '
    stosb
    cmp di, file+18
    jb .pad
    pop ax
    mov cx, 55
    mul cx
    call add_number
    mov byte [di], '$'
    mov dx, file
    call print
    mov dx, msg_trace_ms
    call print
    popf
    mov dx, msg_reached
    jnc .reached
    cmp byte [icmp_type], 11
    je .more
    mov dx, msg_no_way
    cmp byte [icmp_code], 0
    je .bad
    mov dx, msg_not_there
.bad:
    jmp fail
.silent:
    pop ax
    popf
    mov dx, msg_trace_silent
    call print
    inc byte [quiet_hops]
    cmp byte [quiet_hops], 3
    mov dx, msg_trace_lost
    jb .more
    jmp fail
.more:
    cmp byte [hops], 30
    jae .circle
    jmp .next
.circle:
    mov dx, msg_circle
    jmp fail
.reached:
    call print
    xor al, al
    jmp quit

look_at_driver:                     ; NETCOM needs more time
    push es
    les di, [driver]
    add di, 12
    mov si, name_netcom
    mov cx, 7
    repe cmpsb
    pop es
    jne .done
    mov word [patience], 36
.done:
    ret

look_for_double:                    ; carry when somebody else has our address
    mov si, own_ip
    mov di, wanted_ip
    movsw
    movsw
    mov byte [mac_known], 0
    mov cx, 2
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
    movsw
    movsw
    movsw
    xor ax, ax                      ; without a sender, so that nobody remembers us as that address
    mov cx, 5
    rep stosw
    mov si, own_ip
    movsw
    movsw
    mov cx, 42
    call send_frame
    mov cx, [patience]
    call listen
    pop cx
    cmp byte [mac_known], 0
    jne .double
    loop .again
    clc
    ret
.double:
    stc
    ret

listen:                             ; for CX ticks
    call tcp_clock
    mov bx, ax
.wait:
    push bx
    push cx
    call tcp_poll
    call tcp_idle
    pop cx
    pop bx
    mov dx, msg_stopped
    jc fail
    call tcp_clock
    sub ax, bx
    cmp ax, cx
    jb .wait
    ret

cable_is_good:                      ; carry when the card could not send the last frame
    mov dx, 300h
    pushf
    cli
    in al, dx
    test al, 0C0h                   ; its first page of registers?
    jnz .good
    add dx, 4
    in al, dx
    popf
    test al, 8                      ; given up after collisions
    jz .fine
    stc
    ret
.good:
    popf
.fine:
    clc
    ret

send_ping:                          ; to [remote_ip], whose [remote_mac] is known. AX = ticks, or carry
    mov cx, 4
.again:
    push cx
    mov byte [icmp_type], 255
    mov di, out_frame+TCP_
    mov ax, 8
    stosw
    xor ax, ax
    stosw
    mov ax, 'TC'
    stosw
    pop ax
    push ax
    mov ah, [hops]                  ; so that late answers to the last question do not count
    stosw
    mov cx, 16
    mov ax, 'NT'
    rep stosw
    mov si, out_frame+TCP_
    mov cx, 40
    xor dx, dx
    call checksum
    mov [out_frame+TCP_+2], ax
    mov al, 1
    mov cx, 40
    call ip_header
    cmp byte [hops], 0
    je .far
    mov al, 64                      ; fewer routers, and the sum grows by as much
    sub al, [hops]
    sub [out_frame+IP_+8], al
    add [out_frame+IP_+10], al
    adc byte [out_frame+IP_+11], 0
    adc byte [out_frame+IP_+10], 0
.far:
    mov cx, TCP_+40
    call send_frame
    call tcp_clock
    mov bx, ax
.wait:
    push bx
    call tcp_poll
    call tcp_idle
    pop bx
    mov dx, msg_stopped
    jc fail
    call tcp_clock
    sub ax, bx
    cmp byte [icmp_type], 255
    jne .heard
    cmp ax, 27
    jb .wait
    pop cx
    dec cx
    jz .silence
    jmp .again
.silence:
    stc
    ret
.heard:
    pop cx
    cmp byte [icmp_type], 0
    jne .bad
    clc
    ret
.bad:
    stc
    ret

icmp_seen:                          ; CX bytes at SI+TCP_
    mov ax, [si+TCP_]
    cmp al, 0
    jne .report
    cmp word [si+TCP_+4], 'TC'
    jne .no
    mov dl, [si+TCP_+7]
    jmp .ours
.report:
    cmp al, 3
    je .take
    cmp al, 11
    jne .no
.take:
    mov dl, [si+TCP_+35]            ; our question is in the report
.ours:
    cmp dl, [hops]
    jne .no
    mov [icmp_type], al
    mov [icmp_code], ah
    add si, IP_+12
    mov di, icmp_from
    movsw
    movsw
.no:
    ret

; ---- Other programs ----

chat:
    mov dx, name_nc
    mov bx, text_nc
    jmp run
ping:
    mov dx, name_ping
    mov bx, text_blank
    jmp run
ftp:
    mov dx, name_ftp
    mov bx, text_blank
run:                                ; DX = program, BX = what goes before the address
    mov [program], dx
    mov [goes_before], bx
    call next_word
    jc usage
    call tcp_start
    jc fail
    cmp word [own_ip], 0
    mov dx, msg_no_address
    je fail
    mov si, word_
    call read_host
    jc fail
    call tcp_stop
    mov di, text_netdir
    call variable
    mov di, file
    jc .here
    push ds
    mov ds, [2Ch]
    call add_text
    pop ds
.here:
    mov si, [program]
    call add_text
    xor al, al
    stosb
    mov di, tail+1
    mov si, [goes_before]
    call add_text
    mov bx, remote_ip
    call add_ip
    cmp word [program], name_nc
    jne .short
    mov si, text_after_nc
    call add_text
.short:
    mov byte [di], 13
    mov ax, di
    sub ax, tail+1
    mov [tail], al
    mov bx, stack_top+15            ; the rest of the memory is for the program
    mov cl, 4
    shr bx, cl
    mov ah, 4Ah
    int 21h
    mov word [parameters+2], tail
    mov [parameters+4], cs
    mov word [parameters+6], 5Ch
    mov [parameters+8], cs
    mov word [parameters+10], 6Ch
    mov [parameters+12], cs
    mov bx, parameters
    mov dx, file
    mov ax, 4B00h
    int 21h
    mov ax, cs
    mov ds, ax
    mov es, ax
    cli
    mov ss, ax
    mov sp, stack_top
    sti
    cld
    mov dx, msg_no_program
    jc fail
    mov ah, 4Dh
    int 21h
    jmp quit

; ---- Text ----

next_word:                          ; the word at SI to `word_`, in capitals and with a blank behind it. Carry when there is none
    lodsb
    cmp al, 13
    je .none
    cmp al, ' '
    jbe next_word
    cmp al, '='
    je next_word
    mov di, word_
.letter:
    cmp al, 'a'
    jb .capital
    cmp al, 'z'
    ja .capital
    sub al, 32
.capital:
    cmp di, word_+70
    jae .next
    stosb
.next:
    lodsb
    cmp al, '='
    je .end
    cmp al, ' '
    ja .letter
.end:
    dec si
    mov byte [di], ' '
    clc
    ret
.none:
    dec si
    stc
    ret

is_word:                            ; zero when `word_` is what is at DI
    push si
    mov si, word_
.letter:
    cmpsb
    jne .done
    cmp byte [di-1], ' '
    jne .letter
.done:
    pop si
    ret

print:                              ; DX
    mov ah, 9
    int 21h
    ret

print_ip:                           ; BX
    mov di, file
    call add_ip
    mov byte [di], '$'
    mov dx, file
    jmp print

tcp_data:
    ret

tcp_idle:                           ; carry when Esc was pressed. Other keys are for DOS: Vikna types there what comes next
    mov ah, 1
    int 16h
    jz .none
    cmp al, 27
    jne .none
    xor ah, ah
    int 16h
    stc
    ret
.none:
    hlt
    clc
    ret

name_netcom db 'NETCOM', 0
patience    dw 7                    ; ticks for somebody who has our address
text_set    db 'SET '
text_start  db 'START '
text_test   db 'TEST '
text_trace  db 'TRACE '
text_chat   db 'CHAT '
text_ping   db 'PING '
text_ftp    db 'FTP '
text_auto_word db 'AUTO '
text_gate   db 'GATE '
text_dns    db 'DNS '
text_mtcpcfg db 'MTCPCFG=', 0
text_netdir db 'NETDIR=', 0
name_nc     db 'NC.EXE', 0
name_ping   db 'PING.EXE', 0
name_ftp    db 'FTP.EXE', 0
text_nc     db ' -target ', 0
text_after_nc db ' 2000 -echo -telnet_nl', 0
text_blank  db ' ', 0
line_packet db 'PACKETINT 0x60', 13, 10, 0
line_auto   db 'NETAUTO 1', 13, 10, 0
line_ip     db 'IPADDR ', 0
line_mask   db 'NETMASK ', 0
line_gate   db 'GATEWAY ', 0
line_names  db 'NAMESERVER ', 0
line_end    db 'MTU 576', 13, 10, 0
share_floppy db 'FTPSRV_PASSWORD_FILE FTPALL.TXT', 13, 10, 0
share_disk  db 'FTPSRV_PASSWORD_FILE C:\NET\FTPSHARE.TXT', 13, 10, 0
dhcp_questions db 55, 3, 1, 3, 6, 255
.end:

msg_line    db 13, 10, '$'
msg_usage   db 'NET 5                this computer is number 5, 192.168.1.5', 13, 10
            db 'NET 2.5 GATE 1       number 5 in network 2, whose router is number 1', 13, 10
            db 'NET 5 DNS 10         number 10 knows the names of the others', 13, 10
            db 'NET 10.3.0.5/16      a whole address and another mask than /24', 13, 10
            db 'NET AUTO             a server gives out the address', 13, 10
            db 'NET                  the same as last time', 13, 10
            db 'NET TEST [who]       looks where the network is broken', 13, 10
            db 'TRACERT who          shows every router on the way$'
msg_number  db 'Give this computer a number from 1 to 254 that no other one has, for example:', 13, 10
            db 'NET 5, or NET 2.5 for network 2, or NET AUTO when a server gives out addresses.$'
msg_mask    db 'The mask behind / is a number from 8 to 30, for example NET 10.3.0.5/16$'
msg_no_file_name db 'NET.BAT starts this program.$'
msg_disk    db 'The settings cannot be written. Is the disk full or protected?$'
msg_double  db 13, 10, 'ANOTHER COMPUTER HAS THIS ADDRESS, TOO. Give one of them another number.', 13, 10, '$'
msg_asking  db 'Looking for a server that gives out addresses...', 13, 10, '$'
msg_no_server db 'No server gives out addresses here. Choose a number, for example: NET 5$'
msg_old_address db 'No server answers. The address stays as it was.', 13, 10, '$'
msg_no_address db 'This computer has no address yet. Type NET 5 or NET AUTO$'
msg_no_card db 'Card:     there is no network card in this computer.$'
msg_card    db 'Card:     works, $'
msg_try     db 13, 10, 'Cable:    $'
msg_no_cable db 'BROKEN. Nothing gets out of the card.', 13, 10
            db 'Are both ends of the coaxial cable terminated? Has the hub power?', 13, 10
            db 'A click on the card with an empty hand tells more.$'
msg_cable   db 'good', 13, 10, 'Address:  $'
msg_alone   db ', nobody else has it', 13, 10, '$'
msg_gate    db 'Router:   $'
msg_names   db 'Names:    $'
msg_answers db ' answers', 13, 10, '$'
msg_is_silent db ' does not answer', 13, 10, '$'
msg_fine    db 'To look for another computer type its number or name, for example NET TEST 7', 13, 10, '$'
msg_who     db 'Other:    $'
msg_way     db 'Way:      in another network, through the router $'
msg_no_router db 13, 10, 'Router:   DOES NOT ANSWER.', 13, 10
            db 'Is ROUTE running there? NET 2.5 GATE 9 chooses another router.$'
msg_nobody  db 'Answer:   NONE. Nobody has this address here.', 13, 10
            db 'Is that computer on? With DOS it answers only while a network program runs,', 13, 10
            db 'for example SHARE, WEBSRV or CHAT.$'
msg_silent  db 'Answer:   NONE.', 13, 10
            db 'The question went out, but nothing came back. Does the other computer know its', 13, 10
            db 'own router? It needs GATE in its NET command, too.$'
msg_router  db 'Answer:   the router $'
msg_no_way  db ' KNOWS NO WAY to that network.', 13, 10, 'It needs one more line in ROUTE.$'
msg_not_there db ' CANNOT FIND that computer in its network.', 13, 10
            db 'Is it on, with a network program like SHARE, WEBSRV or CHAT?$'
msg_circle  db 'Answer:   NONE. The routers send it round in a circle.$'
msg_trace   db 'The way to $'
msg_trace_end db ', Esc stops:', 13, 10, '$'
msg_trace_ms db ' ms', 13, 10, '$'
msg_trace_silent db 'no answer', 13, 10, '$'
msg_trace_lost db 'Nothing comes back from there on. Look at the last router that answered.$'
msg_reached db 'That is the computer. Everything works.', 13, 10, '$'
msg_answer  db 'Answer:   after about $'
msg_ms      db ' ms. Everything works.', 13, 10, '$'
msg_no_program db 'The program is not there. Go to the drive with the Network floppy.$'

section .bss
bss_start:
section .text
%define NAMES
%define DIAGNOSE
%include "tcp.inc"

section .bss
words_left       resw 1
word_       resb 72
wished      resd 1
offered     resd 1
new_offer   resd 1
server      resd 1
new_server  resd 1
given_mask  resd 1
given_gate  resd 1
given_names resd 1
attempts    resw 1
say         resb 1
heard       resb 1
kind        resb 4
icmp_type   resb 1
icmp_code   resb 1
icmp_from   resd 1
hops        resb 1                  ; 0 without TRACE
quiet_hops  resb 1
program     resw 1
goes_before resw 1
parameters  resw 7
tail        resb LINE_SIZE
file        resb 512
            resb 512
stack_top:
