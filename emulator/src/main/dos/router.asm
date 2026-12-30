; ROUTER: passes IP on between two networks. ROUTE.BAT starts it, after a packet driver for each card.
; Usage: ROUTER first_address second_address [network router]... [* router]
;   ROUTER 1.1 2.1              this computer is number 1 in network 1 and in network 2
;   ROUTER 1.1 2.1 3 2.9 * 1.7  network 3 is behind number 9 of network 2, and all others behind number 7 of network 1
; Without anything it is the same as last time: the file ROUTES.CFG in NETDIR. Esc ends it.
; Networks have the mask 255.255.255.0. It also carries questions for an address to servers in other networks.
; Build with emulator/tools/build_dos.sh.
cpu 8086
org 100h

ETH         equ 14
IP_         equ ETH
LONGEST     equ 1514
SLOTS       equ 8                   ; a power of two
SLOT_SIZE   equ LONGEST+4
ROUTES      equ 12
HOSTS       equ 64
HELD        equ 6
ARP_WAIT    equ 36                  ; two seconds

struc CARD_                         ; one for each card
.ip         resb 4
.mac        resb 6
.driver     resw 2
.handles    resw 2
.receiver   resw 1
.in         resw 1
.out        resw 1
.ring       resw 1
.size:
endstruc
struc ROUTE_
.net        resb 3
.via        resb 4
.size:
endstruc
struc HOST_
.ip         resb 4
.mac        resb 6
.card       resw 1                  ; 0 for an unused one
.known      resb 1
.asked      resb 1
.time       resw 1
.size:
endstruc
struc HELD_                         ; a frame that waits for the address of its receiver
.host       resw 1                  ; 0 for an unused one
.length     resw 1
.data       resb LONGEST
.size:
endstruc

start:
    cld
    mov sp, stack_top
    mov di, bss_start
    mov cx, stack_top-256
    sub cx, di
    xor al, al
    rep stosb
    mov dx, disk_error
    mov ax, 2524h
    int 21h
    mov dx, on_break
    mov ax, 2523h
    int 21h
    mov word [cards+CARD_.ring], rings
    mov word [cards+CARD_.receiver], receiver_1
    mov word [cards+CARD_.size+CARD_.ring], rings+SLOTS*SLOT_SIZE
    mov word [cards+CARD_.size+CARD_.receiver], receiver_2
    call settings
    mov bx, cards
    mov al, 60h
    call open_card
    mov bx, cards+CARD_.size
    mov al, 61h
    call open_card
    mov dx, msg_running
    call print
    mov bx, cards
    call show_card
    mov dx, msg_and
    call print
    mov bx, cards+CARD_.size
    call show_card
    mov dx, msg_keys
    call print
    call show
main:
    mov bx, cards
    call from_card
    mov bx, cards+CARD_.size
    call from_card
    call look_at_time
    mov ah, 1
    int 16h
    jz .no_key
    xor ah, ah
    int 16h
    cmp al, 27
    je stop
.no_key:
    mov bx, cards
    mov ax, [bx+CARD_.in]
    cmp ax, [bx+CARD_.out]
    jne main
    add bx, CARD_.size
    mov ax, [bx+CARD_.in]
    cmp ax, [bx+CARD_.out]
    jne main
    hlt
    jmp main

stop:
    call close_cards
    mov dx, msg_stopped
    call print
    mov ax, 4C00h
    int 21h
usage:
    mov dx, msg_usage
fail:
    push dx
    call close_cards
    pop dx
    call print
    mov ax, 4C01h
    int 21h

disk_error:
    mov al, 3
on_break:
    iret

; ---- What the command says ----

settings:
    mov di, text_netdir             ; the file is where the programs are
    mov ds, [2Ch]
    xor si, si
.variable:
    cmp byte [si], 0
    je .here
    mov di, text_netdir
    mov cx, 7
    repe cmpsb
    je .directory
    dec si
.skip:
    lodsb
    test al, al
    jnz .skip
    jmp .variable
.here:
    push cs
    pop ds
    mov di, file_name
    jmp .name
.directory:
    mov di, file_name
.copy:
    lodsb
    stosb
    test al, al
    jnz .copy
    dec di
    push cs
    pop ds
.name:
    mov si, text_file
    mov cx, 11
    rep movsb
    mov si, 81h
.blank:
    lodsb
    cmp al, ' '
    je .blank
    cmp al, 13
    je .last_time
    dec si
    push si
    call read_settings
    pop si
    xor cx, cx
    mov dx, file_name
    mov ah, 3Ch
    int 21h
    jc .done                        ; it works without the file, too
    mov bx, ax
    mov dx, si
    mov cl, [80h]
    xor ch, ch
    add cx, 82h
    sub cx, si
    mov ah, 40h
    int 21h
    mov ah, 3Eh
    int 21h
.done:
    ret
.last_time:
    mov dx, file_name
    mov ax, 3D00h
    int 21h
    jc usage
    mov bx, ax
    mov dx, line
    mov cx, 200
    mov ah, 3Fh
    int 21h
    mov di, ax
    mov byte [line+di], 13
    mov ah, 3Eh
    int 21h
    mov si, line

read_settings:                      ; at SI
    mov word [address], 192 + (168<<8)
    mov byte [address+2], 1
    call next_address
    jc usage
    mov di, cards+CARD_.ip
    call copy_address
    call next_address
    jc usage
    mov di, cards+CARD_.size+CARD_.ip
    call copy_address
    mov ax, [cards+CARD_.ip]        ; they must be in different networks
    cmp ax, [cards+CARD_.size+CARD_.ip]
    jne .different
    mov al, [cards+CARD_.ip+2]
    cmp al, [cards+CARD_.size+CARD_.ip+2]
    mov dx, msg_same
    je fail
.different:
    mov bx, routes
.route:
    call skip_blanks
    cmp al, 13
    je .end
    cmp bx, routes+ROUTES*ROUTE_.size
    mov dx, msg_too_many
    jae fail
    cmp al, '*'
    jne .network
    inc si
    mov word [bx+ROUTE_.net], 0     ; nobody has the network 0.0.0
    mov byte [bx+ROUTE_.net+2], 0
    jmp .via
.network:
    push bx
    call numbers                    ; 3, 168.3 or 192.168.3
    pop bx
    jc usage
    cmp dl, 3
    ja usage
    mov ax, 192 + (168<<8)
    mov [bx+ROUTE_.net], ax
    lea di, [bx+ROUTE_.net+3]
    xor dh, dh
    sub di, dx
    push si
    mov si, parts
    mov cx, dx
    rep movsb
    pop si
.via:
    call next_address
    jc usage
    lea di, [bx+ROUTE_.via]
    call copy_address
    add bx, ROUTE_.size
    jmp .route
.end:
    mov [routes_end], bx
    ret

copy_address:
    push si
    mov si, address
    movsw
    movsw
    pop si
    ret

next_address:                       ; at SI to `address`. Carry when it is none
    push bx
    mov word [address], 192 + (168<<8)
    mov byte [address+2], 1
    call skip_blanks
    call numbers
    jc .done
    mov di, address+4
    xor dh, dh
    sub di, dx
    push si
    mov si, parts
    mov cx, dx
    rep movsb
    pop si
    mov al, [address+3]
    dec al
    cmp al, 254
    cmc
.done:
    pop bx
    ret

skip_blanks:                        ; AL = the letter at SI
    mov al, [si]
    cmp al, 13
    je .done
    cmp al, ' '
    jbe .skip
    cmp al, '='
    je .skip
    cmp al, ','
    jne .done
.skip:
    inc si
    jmp skip_blanks
.done:
    ret

numbers:                            ; up to four with dots at SI to `parts`. DL = how many. Carry when there is none
    mov di, parts
    xor dl, dl
.part:
    xor bx, bx
    mov al, [si]
    sub al, '0'
    cmp al, 9
    ja .bad
.digit:
    mov cl, [si]
    sub cl, '0'
    cmp cl, 9
    ja .end
    inc si
    xor ch, ch
    mov al, 10
    mul bl
    add ax, cx
    mov bx, ax
    cmp ax, 255
    jbe .digit
.bad:
    stc
    ret
.end:
    mov al, bl
    stosb
    inc dl
    cmp byte [si], '.'
    jne .good
    inc si
    cmp dl, 4
    jb .part
    jmp .bad
.good:
    clc
    ret

; ---- The cards ----

open_card:                          ; BX, whose driver is at interrupt AL
    mov ah, 35h
    push bx
    int 21h
    mov dx, bx
    pop bx
    mov di, dx
    add di, 3
    mov si, signature
    mov cx, 8
    repe cmpsb
    mov ax, es
    push cs
    pop es
    jne .no_driver
    mov [bx+CARD_.driver], dx
    mov [bx+CARD_.driver+2], ax
    mov si, type_ip
    call .handle
    mov [bx+CARD_.handles], ax
    mov si, type_arp
    call .handle
    mov [bx+CARD_.handles+2], ax
    push bx
    mov di, bx
    add di, CARD_.mac
    mov [active], bx
    mov bx, ax
    mov cx, 6
    mov ah, 6
    call driver
    pop bx
    ret
.handle:
    push bx
    mov [active], bx
    mov di, [bx+CARD_.receiver]
    mov ax, 0201h
    mov bx, 0FFFFh
    xor dl, dl
    mov cx, 2
    call driver
    pop bx
    jc .busy
    ret
.no_driver:
    mov dx, msg_no_driver
    jmp fail
.busy:
    mov dx, msg_busy
    jmp fail

driver:                             ; calls that of the card [active]
    push bp
    mov bp, [active]
    pushf
    cli
    call far [ds:bp+CARD_.driver]
    push cs                         ; drivers do not keep these
    pop ds
    push cs
    pop es
    cld
    pop bp
    ret

close_cards:
    mov bx, cards
    call .card
    mov bx, cards+CARD_.size
.card:
    mov [active], bx
    push bx
    mov bx, [bx+CARD_.handles]
    call .handle
    pop bx
    mov bx, [bx+CARD_.handles+2]
.handle:
    test bx, bx                     ; a handle is an address in the driver, never 0
    jz .done
    mov ah, 3
    call driver
.done:
    ret

receiver_1:                         ; called by the packet drivers, also inside an interrupt
    push bx
    mov bx, cards
    jmp receiver
receiver_2:
    push bx
    mov bx, cards+CARD_.size
receiver:
    test ax, ax
    jnz .stored
    cmp cx, LONGEST
    ja .refuse
    push ax
    push dx
    mov ax, [cs:bx+CARD_.in]
    inc ax
    and ax, SLOTS-1
    cmp ax, [cs:bx+CARD_.out]
    je .full
    mov ax, SLOT_SIZE
    mul word [cs:bx+CARD_.in]
    add ax, [cs:bx+CARD_.ring]
    mov di, ax
    mov [cs:di], cx
    inc di
    inc di
    push cs
    pop es
    pop dx
    pop ax
    pop bx
    retf
.full:
    inc word [cs:lost]
    pop dx
    pop ax
.refuse:
    xor di, di
    mov es, di
    pop bx
    retf
.stored:
    push ax
    mov ax, [cs:bx+CARD_.in]
    inc ax
    and ax, SLOTS-1
    mov [cs:bx+CARD_.in], ax
    pop ax
    pop bx
    retf

send:                               ; CX bytes at SI through the card BX
    push bx
    cmp cx, 60
    jae .long
    mov cx, 60
.long:
    mov [active], bx
    mov ah, 4
    call driver
    pop bx
    ret

from_card:                          ; everything that waits
    mov ax, [bx+CARD_.out]
    cmp ax, [bx+CARD_.in]
    je .done
    mov dx, SLOT_SIZE
    mul dx
    add ax, [bx+CARD_.ring]
    mov si, ax
    lodsw
    mov cx, ax
    push bx
    call handle
    pop bx
    mov ax, [bx+CARD_.out]
    inc ax
    and ax, SLOTS-1
    mov [bx+CARD_.out], ax
    jmp from_card
.done:
    ret

; ---- What comes in: CX bytes at SI from the card BX. DI, too, is that frame ----

handle:
    mov [came_from], bx
    mov di, si
    cmp cx, 42
    jb .no
    cmp word [si+12], 0608h
    je got_arp
    cmp word [si+12], 0008h
    jne .no
    mov al, [si+IP_]
    and al, 0F0h
    cmp al, 40h
    jne .no
    mov ax, [si+IP_+2]              ; without what fills short frames up
    xchg al, ah
    add ax, IP_
    cmp ax, cx
    ja .no
    mov cx, ax
    call learn_sender
    call is_dhcp
    je relay
    test byte [si], 1               ; what goes to everybody stays in its network
    jnz .no
    mov bp, cards                   ; for us?
    call is_ours
    je local
    mov bp, cards+CARD_.size
    call is_ours
    je local
    jmp pass_on
.no:
    ret

is_ours:                            ; zero when the frame SI goes to the address of the card BP
    mov ax, [si+IP_+16]
    cmp ax, [ds:bp+CARD_.ip]
    jne .done
    mov ax, [si+IP_+18]
    cmp ax, [ds:bp+CARD_.ip+2]
.done:
    ret

got_arp:
    push si                         ; whoever speaks is there
    push cx
    mov ax, [si+28]
    or ax, [si+30]
    jz .no_sender
    lea bp, [si+28]
    lea dx, [si+22]
    call learn
.no_sender:
    pop cx
    pop si
    cmp word [si+20], 0100h
    jne .done
    mov ax, [si+38]
    cmp ax, [bx+CARD_.ip]
    jne .done
    mov ax, [si+40]
    cmp ax, [bx+CARD_.ip+2]
    jne .done
    mov di, output
    push si
    add si, 6
    movsw
    movsw
    movsw
    lea si, [bx+CARD_.mac]
    movsw
    movsw
    movsw
    mov si, arp_answer
    mov cx, 5
    rep movsw
    lea si, [bx+CARD_.mac]
    movsw
    movsw
    movsw
    lea si, [bx+CARD_.ip]
    movsw
    movsw
    pop si
    add si, 22
    mov cx, 5
    rep movsw
    mov si, output
    mov cx, 42
    jmp send
.done:
    ret

learn_sender:                       ; from an IP frame out of its own network
    push si
    push cx
    push bx
    call card_of_sender
    jne .no
    lea bp, [si+IP_+12]
    lea dx, [si+6]
    call learn
.no:
    pop bx
    pop cx
    pop si
    ret
card_of_sender:                     ; zero when it is in the network of the card BX
    mov ax, [si+IP_+12]
    cmp ax, [bx+CARD_.ip]
    jne .done
    mov al, [si+IP_+14]
    cmp al, [bx+CARD_.ip+2]
.done:
    ret

learn:                              ; the address BP is at the MAC address DX of the network BX. Sends what waited for that
    call find_host
    jc .new
    mov si, dx
    lea di, [bp+HOST_.mac]
    push cs
    pop es
    movsw
    movsw
    movsw
    mov byte [ds:bp+HOST_.known], 1
    mov byte [ds:bp+HOST_.asked], 0
    call clock
    mov [ds:bp+HOST_.time], ax
    mov si, held
.next:
    cmp [si+HELD_.host], bp
    jne .other
    push si
    push bp
    mov cx, [si+HELD_.length]
    add si, HELD_.data
    call send_to_host
    pop bp
    pop si
    mov word [si+HELD_.host], 0
.other:
    add si, HELD_.size
    cmp si, held+HELD*HELD_.size
    jb .next
    ret
.new:
    call new_host
    jmp learn

find_host:                          ; that with the address at BP, on the card BX. BP = its entry, or carry
    mov si, hosts
.next:
    cmp [si+HOST_.card], bx
    jne .other
    mov ax, [ds:bp]
    cmp ax, [si+HOST_.ip]
    jne .other
    mov ax, [ds:bp+2]
    cmp ax, [si+HOST_.ip+2]
    jne .other
    mov bp, si
    clc
    ret
.other:
    add si, HOST_.size
    cmp si, hosts+HOSTS*HOST_.size
    jb .next
    stc
    ret

new_host:                           ; for the address at BP. An entry that nobody waits for has to go
.again:
    mov di, [next_host]
    add di, HOST_.size
    cmp di, hosts+HOSTS*HOST_.size
    jb .fits
    mov di, hosts
.fits:
    mov [next_host], di
    mov si, held
.held:
    cmp [si+HELD_.host], di
    je .again
    add si, HELD_.size
    cmp si, held+HELD*HELD_.size
    jb .held
    mov ax, [ds:bp]
    mov [di+HOST_.ip], ax
    mov ax, [ds:bp+2]
    mov [di+HOST_.ip+2], ax
    mov [di+HOST_.card], bx
    mov byte [di+HOST_.known], 0
    mov byte [di+HOST_.asked], 0
    ret

; ---- On to others ----

pass_on:                            ; CX bytes at SI
    cmp byte [si+IP_+8], 1
    ja .alive
    mov ax, 11                      ; it has gone round for too long
    jmp complain
.alive:
    call find_way
    jc .no_way
    dec byte [si+IP_+8]
    mov ax, [si+IP_+10]             ; and the sum gets larger by as much
    add al, 1
    adc ah, 0
    adc al, 0
    mov [si+IP_+10], ax
    inc word [passed]
    mov byte [changed], 1
give:                               ; CX bytes at SI to the address at BP, on the card BX
    push si
    push bp
    call find_host
    pop dx
    jnc .there
    mov bp, dx
    call new_host
    mov bp, di
.there:
    pop si
    cmp byte [ds:bp+HOST_.known], 1
    jne .wait
    call clock                      ; ask again after ten minutes
    sub ax, [ds:bp+HOST_.time]
    cmp ax, 10920
    jb send_to_host
.wait:
    mov di, held                    ; room to wait?
.next:
    cmp word [di+HELD_.host], 0
    je .hold
    add di, HELD_.size
    cmp di, held+HELD*HELD_.size
    jb .next
    inc word [lost]
    ret
.hold:
    mov byte [ds:bp+HOST_.known], 0
    mov [di+HELD_.host], bp
    mov [di+HELD_.length], cx
    add di, HELD_.data
    rep movsb
    cmp byte [ds:bp+HOST_.asked], 0
    jne .asked
ask_host:                           ; who is the entry BP on the card BX?
    inc byte [ds:bp+HOST_.asked]
    call clock
    mov [ds:bp+HOST_.time], ax
    mov di, output
    mov ax, 0FFFFh
    stosw
    stosw
    stosw
    lea si, [bx+CARD_.mac]
    movsw
    movsw
    movsw
    mov si, arp_question
    mov cx, 5
    rep movsw
    lea si, [bx+CARD_.mac]
    movsw
    movsw
    movsw
    lea si, [bx+CARD_.ip]
    movsw
    movsw
    xor ax, ax
    stosw
    stosw
    stosw
    mov si, bp
    movsw
    movsw
    mov si, output
    mov cx, 42
    jmp send
give.asked:
    ret
pass_on.no_way:
    inc word [no_way]
    mov byte [changed], 1
    mov ax, 3                       ; unreachable network
    jmp complain

send_to_host:                       ; CX bytes at SI to the entry BP
    push si
    push cx
    mov di, si
    lea si, [bp+HOST_.mac]
    push cs
    pop es
    movsw
    movsw
    movsw
    lea si, [bx+CARD_.mac]
    movsw
    movsw
    movsw
    pop cx
    pop si
    jmp send

find_way:                           ; for the frame at SI: BX = card, BP = the address of the next one. Carry when there is none
    lea bp, [si+IP_+16]
    call .direct
    jnc .done
    mov di, routes
.route:
    cmp di, [routes_end]
    jae .others
    mov ax, [si+IP_+16]
    cmp ax, [di+ROUTE_.net]
    jne .next
    mov al, [si+IP_+18]
    cmp al, [di+ROUTE_.net+2]
    je .this
.next:
    add di, ROUTE_.size
    jmp .route
.others:                            ; the one with *
    mov di, routes
.other:
    cmp di, [routes_end]
    jae .none
    cmp word [di+ROUTE_.net], 0
    je .this
    add di, ROUTE_.size
    jmp .other
.this:
    lea bp, [di+ROUTE_.via]
.direct:                            ; which card is in the network of BP?
    mov bx, cards
    call .in
    je .good
    mov bx, cards+CARD_.size
    call .in
    je .good
.none:
    stc
.done:
    ret
.good:
    clc
    ret
.in:
    mov ax, [ds:bp]
    cmp ax, [bx+CARD_.ip]
    jne .no
    mov al, [ds:bp+2]
    cmp al, [bx+CARD_.ip+2]
.no:
    ret

; ---- For ourselves ----

local:                              ; CX bytes at SI to the address of the card BP
    cmp byte [si+IP_+9], 17
    je from_server
    cmp byte [si+IP_+9], 1
    jne .no
    call header_size                ; DI = the ICMP part
    cmp byte [di], 8
    jne .no
    mov byte [di], 0                ; the answer goes back in the same frame
    mov ax, [di+2]
    add al, 8                       ; and its sum grows by as much
    adc ah, 0
    adc al, 0
    mov [di+2], ax
    mov ax, [si+IP_+12]
    xchg ax, [si+IP_+16]
    mov [si+IP_+12], ax
    mov ax, [si+IP_+14]
    xchg ax, [si+IP_+18]
    mov [si+IP_+14], ax
    call find_way
    jnc give
.no:
    ret

header_size:                        ; DI = behind the header of the IP frame SI
    mov al, [si+IP_]
    and ax, 15
    shl ax, 1
    shl ax, 1
    add ax, IP_
    mov di, si
    add di, ax
    ret

complain:                           ; tells the sender of the frame SI why it goes no further: AL = type, AH = code of ICMP
    cmp byte [si+IP_+9], 1          ; not about complaints
    jne .allowed
    call .is_question
    jne .no
.allowed:
    mov bx, [came_from]
    mov [answer+20], ax
    push si
    lea si, [si+IP_]
    mov di, answer+28
    mov cx, 14                      ; its header and the first eight bytes
    rep movsw
    pop si
    xor ax, ax
    mov [answer+22], ax
    mov [answer+24], ax
    mov [answer+26], ax
    push si
    mov si, answer+20
    mov cx, 18
    call checksum
    mov [answer+22], ax
    pop si
    mov word [answer], 45h
    mov word [answer+2], 56<<8
    inc word [number]
    mov ax, [number]
    mov [answer+4], ax
    mov word [answer+6], 0
    mov word [answer+8], 64+100h
    mov word [answer+10], 0
    mov ax, [bx+CARD_.ip]
    mov [answer+12], ax
    mov ax, [bx+CARD_.ip+2]
    mov [answer+14], ax
    mov ax, [si+IP_+12]
    mov [answer+16], ax
    mov ax, [si+IP_+14]
    mov [answer+18], ax
    mov si, answer
    mov cx, 10
    call checksum
    mov [answer+10], ax
    mov word [answer-2], 0008h
    mov si, answer-ETH
    mov cx, ETH+56
    call find_way
    jnc give
.no:
    ret
.is_question:
    push ax
    push di
    call header_size
    cmp byte [di], 8
    pop di
    pop ax
    ret

checksum:                           ; AX = that of CX words at SI
    xor dx, dx
.next:
    lodsw
    add dx, ax
    adc dx, 0
    loop .next
    mov ax, dx
    not ax
    ret

; ---- Questions for an address: they go to everybody, so they would stay in their network ----

is_dhcp:                            ; zero when the frame SI is one from a computer without an address
    cmp byte [si+IP_+9], 17
    jne .done
    cmp word [si+IP_+16], 0FFFFh
    jne .done
    cmp byte [si+IP_], 45h
    jne .done
    cmp word [si+36], 4300h
    jne .done
    cmp byte [si+42], 1
.done:
    ret

relay:                              ; CX bytes at SI: on to the other network
    cmp cx, 42+240
    jb .no
    cmp byte [si+42+3], 4           ; not in a circle
    jae .no
    inc byte [si+42+3]
    cmp word [si+42+24], 0          ; the first router says where it came from
    jne .known
    mov ax, [bx+CARD_.ip]
    mov [si+42+24], ax
    mov ax, [bx+CARD_.ip+2]
    mov [si+42+26], ax
.known:
    cmp bx, cards                   ; the other card
    mov bx, cards
    jne to_everybody
    add bx, CARD_.size
    jmp to_everybody

from_server:                        ; the answer, for a computer in the network of the card BP
    call header_size
    cmp word [di+2], 4300h
    jne local.no
    cmp byte [di+8], 2
    jne local.no
    cmp byte [si+IP_], 45h
    jne local.no
    cmp cx, 42+240
    jb local.no
    mov bx, bp
    mov word [si+36], 4400h
    mov word [si+IP_+16], 0FFFFh
    mov word [si+IP_+18], 0FFFFh
to_everybody:                       ; the UDP frame SI, CX bytes, on the card BX
    mov word [si+40], 0             ; without a sum
    push cx
    push si
    mov di, si
    mov ax, 0FFFFh
    stosw
    stosw
    stosw
    lea si, [bx+CARD_.mac]
    movsw
    movsw
    movsw
    pop si
    push si
    mov ax, [bx+CARD_.ip]
    mov [si+IP_+12], ax
    mov ax, [bx+CARD_.ip+2]
    mov [si+IP_+14], ax
    mov word [si+IP_+10], 0
    mov di, si
    add si, IP_
    mov cx, 10
    call checksum
    mov [di+IP_+10], ax
    pop si
    pop cx
    inc word [passed]
    mov byte [changed], 1
    jmp send
relay.no:
    ret

; ---- Time and text ----

look_at_time:
    call clock
    cmp ax, [looked_at]
    je .done
    mov [looked_at], ax
    mov si, held                    ; does somebody wait for too long?
.next:
    mov bp, [si+HELD_.host]
    test bp, bp
    jz .other
    call clock
    sub ax, [ds:bp+HOST_.time]
    cmp ax, ARP_WAIT
    jb .other
    push si
    mov bx, [ds:bp+HOST_.card]
    cmp byte [ds:bp+HOST_.asked], 2
    jae .give_up
    call ask_host
    pop si
    jmp .other
.give_up:
    mov word [si+HELD_.host], 0
    inc word [not_there]
    mov byte [changed], 1
    add si, HELD_.data
    mov bx, cards                   ; it goes back to where it came from
    mov ax, 0103h                   ; that computer is not there
    call complain_later
    pop si
    push si
    mov byte [ds:bp+HOST_.asked], 0
    call free_others
    pop si
.other:
    add si, HELD_.size
    cmp si, held+HELD*HELD_.size
    jb .next
    mov ax, [looked_at]
    sub ax, [shown_at]
    cmp ax, 9
    jb .done
    mov ax, [looked_at]
    mov [shown_at], ax
    cmp byte [changed], 0
    jne show
.done:
    ret

free_others:                        ; everything else that waits for the entry BP
    mov si, held
.next:
    cmp [si+HELD_.host], bp
    jne .other
    mov word [si+HELD_.host], 0
.other:
    add si, HELD_.size
    cmp si, held+HELD*HELD_.size
    jb .next
    ret

complain_later:                     ; as `complain`, with the card from which the frame SI must have come
    push bp
    push ax
    push si
    mov [came_from], bx
    push word [si+IP_+16]
    push word [si+IP_+18]
    mov ax, [si+IP_+12]
    mov [si+IP_+16], ax
    mov ax, [si+IP_+14]
    mov [si+IP_+18], ax
    call find_way
    jc .unknown
    mov [came_from], bx
.unknown:
    pop word [si+IP_+18]
    pop word [si+IP_+16]
    pop si
    pop ax
    call complain
    pop bp
    ret

clock:                              ; AX = clock ticks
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
    mov dx, msg_passed
    call print
    mov ax, [passed]
    call print_number
    mov dx, msg_no_way
    call print
    mov ax, [no_way]
    call print_number
    mov dx, msg_not_there
    call print
    mov ax, [not_there]
    call print_number
    mov dx, msg_lost
    call print
    mov ax, [lost]
    call print_number
    mov dx, msg_spaces
    jmp print

show_card:                          ; the address of the card BX
    mov cx, 4
    mov si, bx
.next:
    lodsb
    xor ah, ah
    push cx
    call print_number
    pop cx
    cmp cx, 1
    je .done
    mov dl, '.'
    mov ah, 2
    int 21h
    loop .next
.done:
    ret

print_number:                       ; AX
    push bx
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
    pop bx
    ret

signature   db 'PKT DRVR'
type_ip     db 8, 0
type_arp    db 8, 6
arp_question db 8, 6, 0, 1, 8, 0, 6, 4, 0, 1
arp_answer  db 8, 6, 0, 1, 8, 0, 6, 4, 0, 2
text_netdir db 'NETDIR='
text_file   db 'ROUTES.CFG', 0
next_host   dw hosts
msg_usage   db 'ROUTE 1.1 2.1              joins network 1 and network 2. This computer is', 13, 10
            db '                           number 1 in both and needs a card for each', 13, 10
            db 'ROUTE 1.1 2.1 3 2.9        network 3 is behind number 9 of network 2', 13, 10
            db 'ROUTE 1.1 2.1 * 1.7        everything else is behind number 7 of network 1', 13, 10
            db 'ROUTE                      the same as last time', 13, 10, '$'
msg_same    db 'Both cards would be in the same network. For example: ROUTE 1.1 2.1', 13, 10, '$'
msg_too_many db 'There is room for 12 other networks.', 13, 10, '$'
msg_no_driver db 'A network card has no driver. Start this with ROUTE, and only with two cards.', 13, 10, '$'
msg_busy    db 'Another program is using the network card.', 13, 10, '$'
msg_running db 'This computer is a router now: $'
msg_and     db ' and $'
msg_keys    db '. Esc stops it.', 13, 10, '$'
msg_passed  db 13, 'Passed on: $'
msg_no_way  db '   no way known: $'
msg_not_there db '   nobody there: $'
msg_lost    db '   too many at once: $'
msg_spaces  db '  $'
msg_stopped db 13, 10, 'Stopped.', 13, 10, '$'

section .bss
bss_start:
cards       resb 2*CARD_.size
routes      resb ROUTES*ROUTE_.size
routes_end  resw 1
hosts       resb HOSTS*HOST_.size
held        resb HELD*HELD_.size
active      resw 1
came_from   resw 1
address     resb 4
parts       resb 4
passed      resw 1
no_way      resw 1
not_there   resw 1
lost        resw 1
changed     resb 1
looked_at   resw 1
shown_at    resw 1
number      resw 1
file_name   resb 80
line        resb 202
output      resb 64
            resb ETH
answer      resb 60
rings       resb 2*SLOTS*SLOT_SIZE
            resb 512
stack_top:
