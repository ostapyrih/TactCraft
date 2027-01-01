; ROUTER: passes IP on between two networks. ROUTE.BAT starts it, after a packet driver for each card.
;   ROUTER 1.1 2.1              this computer is number 1 in network 1 and in network 2
;   ROUTER 1.1 2.1 3 2.9 * 1.7  network 3 is behind number 9 of network 2, and all others behind number 7 of network 1
;   ROUTER 10.3.0.1/24 10.4.0.1/24 10.5.0.0/16 10.4.0.9     the same with whole addresses and masks
;   ROUTER LOAD CITY.CFG        all this from a file, on as many lines as it likes, with notes behind ;
;   ROUTER KEEP ...             only looks at it and keeps it, as ROUTES.CFG. RTCARD.BAT gets the command for the first card
;   ROUTER CHECK [CITY.CFG]     shows the table
;   ROUTER WAY 10.5.7.1         shows which line an address takes
; Without anything it is the same as last time: the file ROUTES.CFG in NETDIR. Esc ends it, T shows the table.
; Of all networks that an address is in, the one with the longest mask counts, and that also goes for our own two.
; It also carries questions for an address to servers in other networks.
; Build with emulator/tools/build_dos.sh.
cpu 8086
org 100h

ETH         equ 14
IP_         equ ETH
LONGEST     equ 1514
SLOTS       equ 8                   ; a power of two
SLOT_SIZE   equ LONGEST+4
ROUTES      equ 256                 ; and our own two
FILE_MOST   equ 2*SLOTS*SLOT_SIZE-2
PAGE        equ 20
HOSTS       equ 64
HELD        equ 6
ARP_WAIT    equ 36                  ; two seconds

struc CARD_                         ; one for each card
.ip         resb 4
.mask       resb 4
.bits       resb 1
            resb 1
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
.net        resb 4
.mask       resb 4
.via        resb 4                  ; 0 for our own networks
.card       resw 1
.passed     resw 1
.bits       resb 1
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
    cmp byte [only_look], 0
    jne looked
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
    mov word [table_row], 0FFFFh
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
    and al, 0DFh
    cmp al, 'T'
    jne .no_key
    call next_page
.no_key:
    call table_step                 ; a line at a time, so that nothing gets lost meanwhile
    mov bx, cards
    mov ax, [bx+CARD_.in]
    cmp ax, [bx+CARD_.out]
    jne main
    add bx, CARD_.size
    mov ax, [bx+CARD_.in]
    cmp ax, [bx+CARD_.out]
    jne main
    cmp word [table_row], 0FFFFh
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
    mov dx, msg_syntax
    cmp byte [from_file], 0
    jne fail
    mov dx, msg_usage
fail:
    push dx
    call close_cards
    cmp byte [from_file], 0         ; where in the file?
    je .say
    mov dx, msg_line
    call print
    mov ax, [line_number]
    call print_number
    mov dx, msg_colon
    call print
.say:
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
    mov dx, routes_cfg
    mov si, text_file
    call in_netdir
    mov si, 81h
.word:
    call skip_space
    cmp al, 13
    je .last_time
    mov bx, commands
.next:
    mov di, [bx]
    call is_word
    je .this
    add bx, 4
    cmp bx, commands.end
    jb .next
    mov di, rings                   ; the networks are right here
    mov byte [from_file], 0
.letter:
    lodsb
    cmp al, 13
    je .end
    stosb
    jmp .letter
.end:
    mov byte [di], 0
    call read_settings
    jmp keep
.this:
    jmp [bx+2]
.last_time:
    mov dx, routes_cfg
    call read_file
    mov dx, msg_usage
    jc .fail
    call read_settings
    cmp byte [keeping], 0
    jne write_card
    ret
.fail:
    jmp fail

command_keep:
    mov byte [keeping], 1
    jmp settings.word

command_load:
    call file_word
    cmp byte [file_name], 0
    jne .named
    jmp usage
.named:
    mov dx, file_name
    call read_file
    mov dx, msg_no_file
    jc settings.fail
    call read_settings
    jmp keep

command_check:
    call file_word
    mov byte [only_look], 1
    mov dx, routes_cfg
    cmp byte [file_name], 0
    je .read
    mov dx, file_name
.read:
    call read_file
    mov dx, msg_no_file
    jc settings.fail
    jmp read_settings

command_way:
    mov byte [only_look], 2
    push si
    mov dx, routes_cfg
    call read_file
    mov dx, msg_none_kept
    jc settings.fail
    call read_settings
    mov byte [from_file], 0
    pop si
    call next_address
    jnc .good
    jmp usage
.good:
    mov di, output+IP_+16
    jmp copy_address

keep:                               ; what is at `rings` is for the next time, too
    mov dx, routes_cfg
    mov si, rings
    call write_file
    jnc .kept
    cmp byte [keeping], 0           ; it works without the file, too
    je .done
    mov ax, 4C02h                   ; but ROUTE.BAT has to know
    int 21h
.kept:
    cmp byte [keeping], 0
    jne write_card
.done:
    ret

write_card:                         ; a batch file that starts the first card
    mov dx, file_name
    mov si, text_card_file
    call in_netdir
    mov di, rings
    mov si, text_call
    call add_text
    mov si, cards+CARD_.ip
    call add_ip
    mov al, '/'
    stosb
    mov al, [cards+CARD_.bits]
    xor ah, ah
    call add_number
    mov ax, 0A0Dh
    stosw
    mov byte [di], 0
    mov dx, file_name
    mov si, rings
    call write_file
    mov al, 0
    jnc .end
    mov al, 2
.end:
    mov ah, 4Ch
    int 21h

in_netdir:                          ; the file SI, which is where the programs are, to DX
    push si
    push dx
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
    pop di
    jmp .name
.directory:
    pop di
.copy:
    lodsb
    stosb
    test al, al
    jnz .copy
    dec di
.name:
    push cs
    pop ds
    pop si
    call add_text
    mov byte [di], 0
    ret

read_file:                          ; DX to `rings`, with a 0 behind it. Carry when it is not there
    mov byte [from_file], 1
    mov word [line_number], 1
    mov ax, 3D00h
    int 21h
    jc .done
    mov bx, ax
    mov dx, rings
    mov cx, FILE_MOST
    mov ah, 3Fh
    int 21h
    pushf
    push ax
    mov ah, 3Eh
    int 21h
    pop di
    popf
    jc .done
    cmp di, FILE_MOST
    mov byte [rings+di], 0
    mov dx, msg_long
    jae .long
    clc
    ret
.done:
    mov byte [from_file], 0
    stc
    ret
.long:
    mov byte [from_file], 0
    jmp fail

write_file:                         ; the text SI to DX. Carry when that fails
    push si
    mov di, si
    xor al, al
    mov cx, 0FFFFh
    repne scasb
    not cx
    dec cx
    push cx
    xor cx, cx
    mov ah, 3Ch
    int 21h
    pop cx
    pop dx
    jc .done
    mov bx, ax
    mov ah, 40h
    int 21h
    pushf
    push ax
    mov ah, 3Eh
    int 21h
    pop ax
    popf
    jc .done
    cmp ax, cx                      ; carry when less fitted on the disk
.done:
    ret

file_word:                          ; the next word at SI to `file_name`
    call skip_space
    mov di, file_name
.letter:
    lodsb
    cmp al, ' '
    jbe .end
    cmp di, file_name+78
    jae .letter
    stosb
    jmp .letter
.end:
    mov byte [di], 0
    ret

skip_space:                         ; AL = the letter at SI
    lodsb
    cmp al, ' '
    je skip_space
    dec si
    ret

is_word:                            ; zero when the word at SI is DI, in large letters up to 0. SI is behind it then
    push si
.letter:
    lodsb
    cmp byte [di], 0
    je .end
    cmp al, 'a'
    jb .large
    sub al, 32
.large:
    cmp al, [di]
    jne .no
    inc di
    jmp .letter
.end:
    dec si
    cmp al, ' '
    ja .no
    pop ax
    cmp al, al
    ret
.no:
    pop si
    or al, 1
    ret

read_settings:                      ; the text at `rings`: two addresses of ours, then pairs of network and next router
    mov si, rings
    mov word [routes_end], routes
    mov bx, cards
    call .card
    mov bx, cards+CARD_.size
    call .card
    mov bx, cards                   ; they must be in different networks, also when one mask is shorter
    mov al, [bx+CARD_.bits]
    cmp al, [bx+CARD_.size+CARD_.bits]
    jbe .first
    add bx, CARD_.size
.first:
    mov ax, [cards+CARD_.ip]
    xor ax, [cards+CARD_.size+CARD_.ip]
    and ax, [bx+CARD_.mask]
    mov dx, [cards+CARD_.ip+2]
    xor dx, [cards+CARD_.size+CARD_.ip+2]
    and dx, [bx+CARD_.mask+2]
    or ax, dx
    mov dx, msg_same
    jz .fail
.route:
    call skip_blanks
    jc .end
    cmp al, '*'
    jne .network
    inc si
    mov di, parts
    xor ax, ax
    stosw
    stosw
    xor bx, bx
    jmp .mask
.network:
    call numbers                    ; 3, 168.3 or 192.168.3, or four with a mask
    jc .bad
    cmp byte [si], '/'
    je .with_mask
    cmp dl, 4
    mov bx, 24
    jb .short
    mov dx, msg_no_mask
.fail:
    jmp fail
.bad:
    jmp usage
.with_mask:
    cmp dl, 4
    jne .bad
    call read_bits
    jc .bad
    jmp .mask
.short:
    push si
    mov word [address], 192 + (168<<8)
    mov di, address+3
    xor dh, dh
    sub di, dx
    mov si, parts
    mov cx, dx
    rep movsb
    mov si, address
    mov di, parts
    movsw
    movsb
    xor al, al
    stosb
    pop si
.mask:                              ; the network is at `parts`, with BX bits
    mov [entry+ROUTE_.bits], bl
    mov di, entry+ROUTE_.mask
    call make_mask
    mov ax, [parts]
    mov dx, [parts+2]
    and ax, [entry+ROUTE_.mask]
    and dx, [entry+ROUTE_.mask+2]
    mov [entry+ROUTE_.net], ax
    mov [entry+ROUTE_.net+2], dx
    call next_address
    jc .bad
    mov di, entry+ROUTE_.via
    call copy_address
    mov bx, cards                   ; which card is that router at?
    call .is_there
    je .there
    add bx, CARD_.size
    call .is_there
    mov dx, msg_far
    jne .fail
.there:
    mov [entry+ROUTE_.card], bx
    call add_route
    jmp .route
.end:
    ret
.is_there:
    mov bp, address
    jmp in_network
.card:                              ; the address of the card BX, and the way to its network
    push bx
    call next_address
    pop bx
    jc .bad
    lea di, [bx+CARD_.ip]
    call copy_address
    push bx
    mov bx, 24
    cmp byte [si], '/'
    jne .usual
    call read_bits
    jc .bad
    cmp bl, 8                       ; nobody has a smaller one, or a larger network
    jb .bad
    cmp bl, 30
    ja .bad
.usual:
    mov ax, bx
    pop bx
    mov [bx+CARD_.bits], al
    mov [entry+ROUTE_.bits], al
    push bx
    lea di, [bx+CARD_.mask]
    mov bx, ax
    call make_mask
    pop bx
    mov ax, [bx+CARD_.mask]
    mov [entry+ROUTE_.mask], ax
    and ax, [bx+CARD_.ip]
    mov [entry+ROUTE_.net], ax
    mov ax, [bx+CARD_.mask+2]
    mov [entry+ROUTE_.mask+2], ax
    and ax, [bx+CARD_.ip+2]
    mov [entry+ROUTE_.net+2], ax
    mov [entry+ROUTE_.card], bx
    xor ax, ax
    mov [entry+ROUTE_.via], ax
    mov [entry+ROUTE_.via+2], ax

add_route:                          ; `entry`, behind all that have as long a mask. Keeps SI
    push si
    mov di, routes
    mov al, [entry+ROUTE_.bits]
.next:
    cmp di, [routes_end]
    jae .here
    cmp [di+ROUTE_.bits], al
    jb .here
    ja .other
    mov dx, [di+ROUTE_.net]
    cmp dx, [entry+ROUTE_.net]
    jne .other
    mov dx, [di+ROUTE_.net+2]
    cmp dx, [entry+ROUTE_.net+2]
    mov dx, msg_twice
    je .fail
.other:
    add di, ROUTE_.size
    jmp .next
.fail:
    jmp fail
.here:
    mov si, [routes_end]
    cmp si, routes+(ROUTES+2)*ROUTE_.size
    mov dx, msg_too_many
    jae .fail
    mov cx, si
    sub cx, di
    dec si
    push di
    lea di, [si+ROUTE_.size]
    std
    rep movsb
    cld
    pop di
    mov si, entry
    mov cx, ROUTE_.size
    rep movsb
    add word [routes_end], ROUTE_.size
    pop si
    ret

read_bits:                          ; BX = the number behind the / at SI, up to 32, or carry
    inc si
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
    mov al, 10
    mul bl
    xor ch, ch
    add ax, cx
    mov bx, ax
    cmp ax, 32
    jbe .digit
.bad:
    stc
    ret
.end:
    clc
    ret

make_mask:                          ; of BX bits at DI
    mov cx, 4
.next:
    mov al, 0FFh
    cmp bx, 8
    jae .full
    push cx
    mov cl, bl
    mov ax, 0FF00h
    shr ax, cl                      ; the ones move from AH to AL
    pop cx
    xor bx, bx
    stosb
    loop .next
    ret
.full:
    stosb
    sub bx, 8
    loop .next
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
    jc .done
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

skip_blanks:                        ; AL = the letter at SI, or carry at the end
    mov al, [si]
    cmp al, 0
    je .end
    cmp al, 1Ah
    je .end
    cmp al, 10
    jne .same_line
    inc word [line_number]
.same_line:
    cmp al, ' '
    jbe .skip
    cmp al, '='
    je .skip
    cmp al, ','
    je .skip
    cmp al, ';'
    je .note
    cmp al, '#'
    je .note
    clc
    ret
.skip:
    inc si
    jmp skip_blanks
.note:
    inc si
    cmp byte [si], 10
    je skip_blanks
    cmp byte [si], 0
    jne .note
.end:
    stc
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
    lea bp, [si+IP_+12]
in_network:                         ; zero when the address at BP is in the network of the card BX
    mov ax, [ds:bp]
    xor ax, [bx+CARD_.ip]
    test ax, [bx+CARD_.mask]
    jne .done
    mov ax, [ds:bp+2]
    xor ax, [bx+CARD_.ip+2]
    test ax, [bx+CARD_.mask+2]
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
    inc word [di+ROUTE_.passed]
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

find_way:                           ; for the frame at SI: BX = card, BP = the address of the next one, DI = the line. Carry when there is none
    mov di, routes                  ; the longest masks come first
    mov bx, [routes_end]
    mov bp, [si+IP_+16]
    mov dx, [si+IP_+18]
.route:
    cmp di, bx
    jae .none
    mov ax, bp
    and ax, [di+ROUTE_.mask]
    cmp ax, [di+ROUTE_.net]
    jne .next
    mov ax, dx
    and ax, [di+ROUTE_.mask+2]
    cmp ax, [di+ROUTE_.net+2]
    je .this
.next:
    add di, ROUTE_.size
    jmp .route
.this:
    mov bx, [di+ROUTE_.card]
    lea bp, [si+IP_+16]
    cmp word [di+ROUTE_.via], 0
    je .good
    lea bp, [di+ROUTE_.via]
.good:
    clc
    ret
.none:
    stc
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
    mov byte [si+IP_+8], 64         ; the way back is as long, whatever was left of theirs
    push cx
    push si
    sub di, si
    mov cx, di
    sub cx, IP_
    shr cx, 1
    mov word [si+IP_+10], 0
    lea si, [si+IP_]
    call checksum
    pop si
    mov [si+IP_+10], ax
    pop cx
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

; ---- The table ----

looked:                             ; CHECK and WAY end here
    cmp byte [only_look], 2
    je .way
    mov di, routes
.line:
    mov cx, PAGE
.next:
    cmp di, [routes_end]
    jae .end
    push cx
    push di
    call show_route
    pop di
    pop cx
    add di, ROUTE_.size
    loop .next
    cmp di, [routes_end]
    jae .end
    mov dx, msg_more
    call print
    xor ah, ah
    int 16h
    push ax
    mov dx, msg_line_end
    call print
    pop ax
    cmp al, 27
    jne .line
.end:
    mov ax, [routes_end]
    sub ax, routes+2*ROUTE_.size
    xor dx, dx
    mov bx, ROUTE_.size
    div bx
    call print_number
    mov dx, msg_count
    call print
    jmp .good
.way:
    mov si, output
    call find_way
    mov dx, msg_no_line
    jc fail
    call show_route
.good:
    mov ax, 4C00h
    int 21h

next_page:                          ; the key T: from the start, or on where it stopped
    cmp word [table_left], 0
    jne .done
    mov ax, [table_next]
    cmp ax, [routes_end]
    jb .there
    xor ax, ax
.there:
    test ax, ax
    jnz .on
    mov ax, routes
.on:
    mov [table_row], ax
    mov word [table_left], PAGE
    mov dx, msg_line_end
    jmp print
.done:
    ret

table_step:
    mov di, [table_row]
    cmp di, 0FFFFh
    je .done
    cmp di, [routes_end]
    jae .end
    push di
    call show_route
    pop di
    add di, ROUTE_.size
    mov [table_row], di
    mov [table_next], di
    dec word [table_left]
    jnz .done
    cmp di, [routes_end]
    jae .end
    mov dx, msg_press_t
    call print
    jmp .stop
.end:
    mov word [table_next], 0
.stop:
    mov word [table_left], 0
    mov word [table_row], 0FFFFh
    mov byte [changed], 1
.done:
    ret

show_route:                         ; the line DI
    mov bx, di
    mov di, text
    lea si, [bx+ROUTE_.net]
    call add_ip
    mov al, '/'
    stosb
    mov al, [bx+ROUTE_.bits]
    xor ah, ah
    call add_number
    mov cx, text+20
    call pad
    mov si, text_own
    cmp word [bx+ROUTE_.via], 0
    jne .router
    call add_text
    mov si, [bx+ROUTE_.card]        ; its address comes first there
    call add_ip
    jmp .passed
.router:
    mov si, text_behind
    call add_text
    lea si, [bx+ROUTE_.via]
    call add_ip
.passed:
    cmp byte [only_look], 0
    jne .end
    mov cx, text+45
    call pad
    mov ax, [bx+ROUTE_.passed]
    call add_number
    cmp word [bx+ROUTE_.via], 0
    je .end
    lea bp, [bx+ROUTE_.via]         ; does that router answer?
    push bx
    mov bx, [bx+ROUTE_.card]
    call find_host
    pop bx
    jc .end
    cmp byte [ds:bp+HOST_.known], 0
    jne .end
    mov cx, text+52
    call pad
    mov si, text_silent
    call add_text
.end:
    mov ax, 0A0Dh
    stosw
    mov byte [di], '$'
    mov dx, text
    jmp print

pad:                                ; blanks up to CX
    mov al, ' '
    stosb
    cmp di, cx
    jb pad
    ret

add_text:                           ; SI up to 0, to DI
    lodsb
    test al, al
    jz .done
    stosb
    jmp add_text
.done:
    ret

add_ip:                             ; the four numbers at SI, to DI
    mov cx, 4
.next:
    lodsb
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
text_card_file db 'RTCARD.BAT', 0
text_call   db '@CALL NET ', 0
text_keep   db 'KEEP', 0
text_load   db 'LOAD', 0
text_check  db 'CHECK', 0
text_way    db 'WAY', 0
commands    dw text_keep, command_keep, text_load, command_load, text_check, command_check, text_way, command_way
.end:
text_own    db 'here, as ', 0
text_behind db 'behind ', 0
text_silent db 'DOES NOT ANSWER', 0
next_host   dw hosts
msg_usage   db 'ROUTE 1.1 2.1              joins network 1 and network 2. This computer is', 13, 10
            db '                           number 1 in both and needs a card for each', 13, 10
            db 'ROUTE 1.1 2.1 3 2.9        network 3 is behind number 9 of network 2', 13, 10
            db 'ROUTE 1.1 2.1 * 1.7        everything else is behind number 7 of network 1', 13, 10
            db 'ROUTE LOAD CITY.CFG        takes all that from a file, up to 256 networks', 13, 10
            db 'ROUTE CHECK [CITY.CFG]     looks for mistakes and shows the table', 13, 10
            db 'ROUTE WAY 10.3.7.5         shows which line of the table an address takes', 13, 10
            db 'ROUTE                      the same as last time', 13, 10
            db 'Networks with a mask: 10.3.0.0/16. Own addresses, too: 10.3.0.1/24', 13, 10, '$'
msg_syntax  db 'this is no address or network. First come the two addresses of this', 13, 10
            db 'computer, then always a network and the router it is behind.', 13, 10, '$'
msg_line    db 'Line $'
msg_colon   db ': $'
msg_no_mask db 'the network needs its mask, for example 10.3.0.0/16', 13, 10, '$'
msg_far     db 'the next router has to be in one of the two networks of this computer.', 13, 10, '$'
msg_twice   db 'this network is there twice.', 13, 10, '$'
msg_no_file db 'There is no such file.', 13, 10, '$'
msg_none_kept db 'Nothing to look at yet. Start ROUTE with its networks first.', 13, 10, '$'
msg_long    db 'The file is too long. 24000 letters have room.', 13, 10, '$'
msg_no_line db 'No line of the table fits, and there is none with *', 13, 10, '$'
msg_more    db 'Any key shows more, Esc stops$'
msg_press_t db 'T shows more', 13, 10, '$'
msg_line_end db 13, 10, '$'
msg_count   db ' other networks. Everything is right.', 13, 10, '$'
msg_same    db 'both cards would be in the same network. For example: ROUTE 1.1 2.1', 13, 10, '$'
msg_too_many db 'there is room for 256 other networks.', 13, 10, '$'
msg_no_driver db 'A network card has no driver. Start this with ROUTE, and only with two cards.', 13, 10, '$'
msg_busy    db 'Another program is using the network card.', 13, 10, '$'
msg_running db 'This computer is a router now: $'
msg_and     db ' and $'
msg_keys    db '. Esc stops it, T shows the table.', 13, 10, '$'
msg_passed  db 13, 'Passed on: $'
msg_no_way  db '   no way known: $'
msg_not_there db '   nobody there: $'
msg_lost    db '   too many at once: $'
msg_spaces  db '  $'
msg_stopped db 13, 10, 'Stopped.', 13, 10, '$'

section .bss
bss_start:
cards       resb 2*CARD_.size
routes      resb (ROUTES+2)*ROUTE_.size
entry       resb ROUTE_.size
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
file_name   resb 100
routes_cfg  resb 100
line_number resw 1
from_file   resb 1
keeping     resb 1
only_look   resb 1                  ; 1 for CHECK, 2 for WAY
table_row   resw 1
table_next  resw 1
table_left  resw 1
text        resb 90
output      resb 64
            resb ETH
answer      resb 60
rings       resb 2*SLOTS*SLOT_SIZE
            resb 512
stack_top:
