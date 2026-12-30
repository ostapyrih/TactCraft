; BBS with several lines. Every line is a copy of the whole program in memory of its own, with its own caller, and
; whenever one waits, the next one goes on. The first copy, the boss, serves no line: it holds the interrupts,
; the keyboard and the screen, which shows one line at a time.
; XFER is loaded once. A line that transfers a file runs a copy of it that knows its host, see HOST_ there.

LINES_MOST  equ 8
XFER_SIZE   equ 12*1024     ; with its data and its stack
LINE_WAITS  equ 0           ; what `state` says
LINE_BUSY   equ 1
LINE_DEAF   equ 2           ; no modem
LINE_GONE   equ 3
LINE_STARTS equ 4

read_ports:                 ; numbers at SI into `ports`, their count in CX. Carry when they make no sense.
    xor cx, cx
.next:
    lodsb
    cmp al, ' '
    je .next
    cmp al, 13
    je .done
    sub al, '1'
    cmp al, 9
    jae .bad
    cmp al, 0
    jne .single
    mov ah, [si]            ; 10 to 12
    sub ah, '0'
    cmp ah, 2
    ja .single
    inc si
    mov al, ah
    add al, 9
.single:
    cmp byte [si], ' '
    ja .bad
    cmp cx, LINES_MOST
    jae .bad
    mov di, ports
.same:                      ; twice?
    mov bx, di
    sub bx, ports
    cmp bx, cx
    jae .new
    cmp [di], al
    je .bad
    inc di
    jmp .same
.new:
    mov [di], al
    inc cx
    jmp .next
.done:
    clc
    ret
.bad:
    stc
    ret

find_any_port:              ; AL = port, 0 to 11. Sets [base] and [irq]; carry when the computer does not have it.
    cmp al, 4
    jae .card
    mov bl, al
    jmp find_port
.card:                      ; COM5 to COM12 are on cards with four sockets
    sub al, 4
    mov cl, 3
    shl al, cl
    xor ah, ah
    add ax, 100h
    mov [base], ax
    mov byte [irq], 7
    mov dx, ax
    add dx, 7               ; a register that only remembers
    mov al, 5Ah
    out dx, al
    in al, dx
    cmp al, 5Ah
    jne .none
    clc
    ret
.none:
    stc
    ret

; ---- The boss ----

lines:                      ; CX = how many there are in `ports`
    mov [line_count], cx
    call shrink
    call find_xfer
    mov dx, ignore
    mov ax, 2523h
    int 21h
    mov dx, critical
    mov ax, 2524h
    int 21h
    call load_xfer
    jnc .loaded
    jmp fail
.loaded:
    call go_there
    call prepare_files
    mov si, msg_no_files
    jnc .files
    jmp fail
.files:
    mov [boss_rest+2], cs
    mov [boss_share+2], cs
    xor bx, bx
.line:
    mov al, [ports+bx]
    push bx
    call show_port
    call find_any_port
    pop bx
    mov si, msg_no_line
    jnc .port
    jmp fail
.port:
    shl bx, 1
    mov ax, [base]
    mov [line_base+bx], ax
    mov al, [irq]
    mov [line_irq+bx], al
    push bx
    mov bx, stack_top+15
    mov cl, 4
    shr bx, cl
    mov ah, 48h
    int 21h
    mov dx, ax
    jc .memory
    mov bx, XFER_SIZE/16
    mov ah, 48h
    int 21h
.memory:
    pop bx
    mov si, msg_memory
    jnc .room
    jmp fail
.room:
    mov [line_seg+bx], dx
    mov [line_ss+bx], dx
    mov word [line_sp+bx], stack_top-LINE_FRAME
    mov [xfer_seg], ax
    mov es, dx
    xor si, si
    xor di, di
    mov cx, stack_top
    shr cx, 1
    rep movsw
    mov byte [es:multi], 1
    mov byte [es:visible], 0
    mov byte [es:state], LINE_STARTS
    mov di, stack_top-LINE_FRAME
    mov ax, dx              ; ES and DS, as `switch` takes them from the stack
    stosw
    stosw
    xor ax, ax
    mov cx, 7
    rep stosw
    mov ax, 0200h
    stosw                   ; flags
    mov ax, line_entry
    stosw
    mov ax, dx
    stosw
    push ds
    pop es
    shr bx, 1
    inc bx
    cmp bx, [line_count]
    jae .ready
    jmp .line
.ready:
    call hook_lines
    mov byte [local], 1
    SAY msg_lines
    xor bx, bx
    call show_line
    mov word [current], 0
    jmp switch.resume

show_port:                  ; AL = port from 0, into the messages. Keeps it.
    push ax
    inc al
    aam
    add ax, '00'
    xchg al, ah
    cmp al, '0'
    jne .two
    mov al, ah
    mov ah, ' '
.two:
    mov [port_text], ax
    pop ax
    ret

load_xfer:                  ; carry and a message in SI when it does not work
    mov bx, XFER_SIZE/16
    mov ah, 48h
    int 21h
    mov si, msg_memory
    jc .done
    mov [xfer_image], ax
    mov dx, xfer_path
    mov ax, 3D00h
    int 21h
    mov si, msg_no_xfer
    jc .done
    mov bx, ax
    mov cx, XFER_SIZE-100h
    mov dx, 100h
    push ds
    mov ds, [xfer_image]
    mov ah, 3Fh
    int 21h
    pop ds
    pushf
    mov ah, 3Eh
    int 21h
    popf
.done:
    ret

hook_lines:
    in al, 21h
    mov [mask], al
    xor bx, bx
.line:                      ; every port first, then the interrupts
    mov ax, [line_base+bx]
    mov [base], ax
    call set_line
    mov cl, [line_irq+bx]
    mov ax, 1
    shl ax, cl
    or [irqs], al
    inc bx
    inc bx
    mov ax, bx
    shr ax, 1
    cmp ax, [line_count]
    jb .line
    xor bx, bx
.irq:
    mov cl, bl
    mov al, 1
    shl al, cl
    test [irqs], al
    jz .next
    push bx
    mov ax, 3508h
    add al, bl
    int 21h
    mov dx, es
    push ds
    pop es
    mov ax, bx
    pop bx
    mov di, bx
    shl di, 1
    shl di, 1
    mov [old_vectors+di], ax
    mov [old_vectors+di+2], dx
    mov dx, lines_handler
    mov ax, 2508h
    add al, bl
    int 21h
.next:
    inc bx
    cmp bx, 8
    jb .irq
    mov al, [irqs]
    not al
    and al, [mask]
    out 21h, al
    ret

unhook_lines:
    mov al, [mask]
    out 21h, al
    xor bx, bx
.line:
    mov dx, [line_base+bx]
    inc dx
    xor al, al
    out dx, al
    inc dx
    out dx, al
    inc dx
    inc dx
    out dx, al
    inc bx
    inc bx
    mov ax, bx
    shr ax, 1
    cmp ax, [line_count]
    jb .line
    xor bx, bx
.irq:
    mov cl, bl
    mov al, 1
    shl al, cl
    test [irqs], al
    jz .next
    mov di, bx
    shl di, 1
    shl di, 1
    push ds
    lds dx, [old_vectors+di]
    mov ax, 2508h
    add al, bl
    int 21h
    pop ds
.next:
    inc bx
    cmp bx, 8
    jb .irq
    ret

; One for all ports. Those on a card share an interrupt that comes only when all of them have been quiet, so this
; looks until there is nothing left.
lines_handler:
    push ax
    push bx
    push cx
    push dx
    push di
    push ds
    push es
    push cs
    pop ds
.again:
    xor bx, bx
    xor ch, ch
    mov cl, [line_count]
.line:
    mov dx, [line_base+bx]
    add dx, 5
.more:
    in al, dx
    test al, 1
    jz .quiet
    mov ch, 1
    sub dx, 5
    in al, dx
    add dx, 5
    mov es, [line_seg+bx]
    mov di, [es:tail]
    mov [es:buffer+di], al
    inc di
    and di, BUFFER_SIZE-1
    cmp di, [es:head]
    je .more                ; full: the character is lost
    mov [es:tail], di
    jmp .more
.quiet:
    inc bx
    inc bx
    dec cl
    jnz .line
    test ch, ch
    jnz .again
    mov al, 20h
    out 20h, al
    pop es
    pop ds
    pop di
    pop dx
    pop cx
    pop bx
    pop ax
    iret

; Lines and their XFER call these two far away in the boss. All registers and flags stay as they are.
LINE_FRAME equ 24

switch:
.rest:                      ; nothing to do until something happens
    pushf
    inc word [cs:idle]
    jmp .go
.share:                     ; this one has more to do, but others may go first
    pushf
    mov word [cs:idle], 0
.go:
    push ax
    push bx
    push cx
    push dx
    push si
    push di
    push bp
    push ds
    push es
    push cs
    pop ds
    cld
    mov bx, [current]
    mov [line_sp+bx], sp
    mov [line_ss+bx], ss
    mov ax, cs
    mov ss, ax
    mov sp, stack_top
    sti
    inc bx
    inc bx
    mov ax, bx
    shr ax, 1
    cmp ax, [line_count]
    jb .same_round
    push ds
    pop es
    call watch
    xor bx, bx
.same_round:
    mov [current], bx
    mov ax, [idle]
    cmp ax, [line_count]
    jb .resume
    mov word [idle], 0
    hlt
.resume:
    mov bx, [current]
    mov ss, [line_ss+bx]
    mov sp, [line_sp+bx]
    pop es
    pop ds
    pop bp
    pop di
    pop si
    pop dx
    pop cx
    pop bx
    pop ax
    popf
    retf

watch:                      ; once in a round: function keys, and whether all lines are done
    mov ah, 1
    int 16h
    jz .no_key
    test al, al
    jnz .no_key
    sub ah, 3Bh             ; F1
    cmp ah, LINES_MOST
    jae .no_key
    mov bl, ah
    xor ah, ah
    int 16h
    xor bh, bh
    cmp bx, [line_count]
    jae .no_key
    call show_line
.no_key:
    xor bx, bx
    mov cx, [line_count]
.line:
    mov es, [line_seg+bx]
    cmp byte [es:state], LINE_GONE
    jne .done
    inc bx
    inc bx
    loop .line
    push ds
    pop es
    call unhook_lines
    call go_back
    SAY msg_line
    mov ax, 4C00h
    int 21h
.done:
    ret

show_line:                  ; BX = its number from 0
    push bx
    mov di, [shown]
    shl di, 1
    mov es, [line_seg+di]
    mov byte [es:visible], 0
    mov [shown], bx
    mov di, bx
    shl di, 1
    mov es, [line_seg+di]
    mov byte [es:visible], 1
    mov al, bl
    add al, '1'
    mov [line_digit], al
    push bx
    SAY msg_this_line
    pop bx
    mov al, [ports+bx]
    inc al
    xor ah, ah
    call say_number
    SAY msg_colon
    mov si, msg_is_starting
    cmp byte [es:state], LINE_STARTS
    je .say
    mov si, msg_is_waiting
    cmp byte [es:state], LINE_WAITS
    je .say
    mov si, msg_is_deaf
    cmp byte [es:state], LINE_DEAF
    je .say
    mov si, msg_is_new
    cmp byte [es:user], 0
    je .say
    mov si, user
.name:
    mov al, [es:si]
    inc si
    test al, al
    jz .named
    call put
    jmp .name
.named:
    mov si, msg_line
.say:
    call say
    push ds
    pop es
    pop bx
    ret

; ---- A line ----

line_entry:                 ; its registers come from the boss
    mov ax, cs
    mov ds, ax
    mov es, ax
    cld
    mov byte [local], 1
.try:
    call set_up_modem
    jc .deaf
    jmp wait_for_call
.deaf:
    mov byte [state], LINE_DEAF
    mov cx, 10
.pause:
    push cx
    mov cx, SECOND
    call pause
    pop cx
    call check_leaving
    LOOK
    jz .no_key
    TAKE
    cmp al, 27
    jne .no_key
    call leave_all
.no_key:
    loop .pause
    jmp .try

leave_all:                  ; Esc at a line that waits ends the program, unless somebody is calling
    push es
    mov es, [boss_rest+2]
    mov cx, [es:line_count]
    xor bx, bx
.line:
    mov ds, [es:line_seg+bx]
    cmp byte [state], LINE_BUSY
    push cs
    pop ds
    je .busy
    inc bx
    inc bx
    loop .line
    mov cx, [es:line_count]
    xor bx, bx
.tell:
    mov ds, [es:line_seg+bx]
    mov byte [leaving], 1
    inc bx
    inc bx
    loop .tell
    push cs
    pop ds
    pop es
    ret
.busy:
    pop es
    SAY msg_busy
    ret

check_leaving:              ; does not return when the program ends
    cmp byte [leaving], 0
    jne .leave
    ret
.leave:
    mov si, at_leave
    call send_text
    mov cx, 6
    call pause
    mov byte [state], LINE_GONE
.gone:
    call rest
    jmp .gone

; ---- What BBS uses instead of its own way when there are several lines ----

look:                       ; is there a key for us? Zero flag when not
    cmp byte [visible], 0
    je .none
    mov ah, 1
    int 16h
    jz .none
    cmp byte [multi], 0
    je .ours
    cmp ax, 3B00h           ; F1 to F8 are for the boss
    jb .ours
    cmp ax, 4200h
    ja .ours
    test al, al
    ret
.ours:
    or ah, 1                ; there is one
.none:
    ret

rest:                       ; until something happens
    cmp byte [multi], 0
    jne .others
    hlt
    ret
.others:
    call far [boss_rest]
    ret

share:                      ; the port is not ready yet
    cmp byte [multi], 0
    je .done
    call far [boss_share]
.done:
    ret

host_receive:               ; for XFER, from far away
    push ds
    push cs
    pop ds
    call receive
    pop ds
    retf

run_hosted:                 ; as run_xfer
    mov es, [xfer_seg]
    push ds
    mov ax, [boss_rest+2]
    mov ds, ax
    mov ds, [xfer_image]
    xor si, si
    xor di, di
    mov cx, XFER_SIZE/2
    rep movsw
    pop ds
    mov si, xfer_line
    mov di, 80h
    mov cx, 64
    rep movsw
    mov di, 50h             ; HOST_ in xfer.asm
    mov ax, 'HB'
    stosw
    mov ax, host_receive
    stosw
    mov ax, cs
    stosw
    mov si, boss_share
    movsw
    movsw
    mov si, boss_rest
    movsw
    movsw
    mov ax, host_quit
    stosw
    mov ax, cs
    stosw
    mov ax, [base]
    stosw
    mov [xfer_stack], sp
    mov ax, es
    mov ds, ax
    mov ss, ax
    mov sp, XFER_SIZE
    push ax
    mov ax, 100h
    push ax
    retf
host_quit:                  ; AL = 0 when the file got through
    mov bx, cs
    mov ds, bx
    mov es, bx
    mov ss, bx
    mov sp, [cs:xfer_stack]
    cld
    cmp al, 1
    cmc                     ; carry for 1 and more
    ret

boss_rest    dw switch.rest, 0
boss_share   dw switch.share, 0
multi        db 0
visible      db 1
state        db LINE_WAITS
leaving      db 0
idle         dw 0
shown        dw 0
irqs         db 0

msg_no_line  db 'This computer has no COM'
port_text    db '5 : COM5 to COM12 are on the cards with four sockets.', 13, 10, 0
msg_memory   db 'There is not enough memory for so many lines.', 13, 10, 0
msg_no_xfer  db 'XFER.COM has to be next to BBS.COM.', 13, 10, 0
msg_lines    db 13, 10, 'Hayloft BBS 1.1 with several lines. F1 to F8 show another one.', 13, 10, 0
msg_this_line db 13, 10, '--- Line '
line_digit   db '1, COM', 0
msg_is_starting db 'looks for its modem', 13, 10, 0
msg_is_waiting db 'waits for a call.  L log in here   Esc quit', 13, 10, 0
msg_is_deaf  db 'no telephone modem answers. Is it switched on?  Esc quit', 13, 10, 0
msg_is_new   db 'somebody is calling', 13, 10, 0
msg_busy     db 'Somebody is on another line. Wait, or end the call there with Esc.', 13, 10, 0

section .bss
ports        resb LINES_MOST
line_count   resw 1
current      resw 1
line_seg     resw LINES_MOST
line_ss      resw LINES_MOST
line_sp      resw LINES_MOST
line_base    resw LINES_MOST
line_irq     resw LINES_MOST
old_vectors  resd 8
xfer_image   resw 1
xfer_seg     resw 1
section .text
