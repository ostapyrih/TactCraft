; PBX: runs a telephone exchange that is connected to a serial port. By Dzvin Systems, 1990.
; The exchange only reports what happens on its lines, see EXCHANGE.TXT. Everything else is decided here,
; so change this program if you want your telephones to work in another way.
;
; Usage: PBX [ports 1-4]. PBX 12 runs two exchanges, at COM1 and COM2, as one: lines 25 to 48 are those of
; the second. When the trunk goes to a mobile network, numbers of four digits that begin with 5 belong to it.
; Otherwise a trunk cable between them carries calls from one to the other. Settings are commands in PBX.CFG,
; finished calls are written to PBX.LOG.
; Build with: nasm -f bin pbx.asm -o PBX.COM, or for Vikna: nasm -dWINDOW -f bin pbx.asm -o VPBX.COM

cpu 8086
org 100h
%ifdef WINDOW
%include "vikna.inc"
%endif
%include "pane.inc"

PER         equ 24          ; lines of an exchange
LINES       equ 2 * PER
CHANNELS    equ 8           ; of the trunk
DIGITS      equ 8           ; room for a number: up to 7 digits and a zero

; What a line is doing
IDLE        equ 0
DIALLING    equ 1
CALLING     equ 2           ; hears that the other telephone rings
RUNG        equ 3           ; rings itself
TALKING     equ 4
MOBILE      equ 6           ; with a mobile telephone: waits for it, or talks
MOBILE_RUNG equ 7           ; rings, because a mobile telephone calls
MOBILE_DIGITS equ 4
DEAD        equ 5           ; hears busy or error until the handset goes down

%include "strings.inc"
%macro TX 1                 ; to the exchange
    STRING si, %1
    call tx_string          ; to the one that has line BX
%endmacro
section .text
start:
    cld
    push cs
    pop es
    mov di, bss_start       ; memory is not empty when a program starts
    mov cx, bss_end - bss_start
    xor al, al
    rep stosb
    mov byte [lines], PER
    mov si, 81h
%ifdef WINDOW
    mov si, ask_ports
    call ask_port
    mov al, FIELD_ROW+1
    call pane_open
%endif
    xor di, di
.argument:
    lodsb
    cmp al, ' '
    je .argument
    cmp al, 13
    je .end
    sub al, '1'
    mov dx, msg_usage
    cmp al, 4
    jae fail
    cmp di, 4
    jae fail
    mov bl, al
    call .find
    jmp .argument
.find:
    mov al, bl
    add al, '1'
    mov [digits+di], al
    call find_port
    mov dx, msg_missing
    jc fail
    inc di
    inc di
    ret
.end:
    test di, di
    jnz .found
    xor bl, bl
    call .find
.found:
    mov [slots], di
    cmp di, 4
    jne .one
    mov byte [lines], LINES
    mov ax, [irq]
    cmp ax, [irq+2]
    mov dx, msg_shared
    je fail
.one:
    mov dx, disk_error       ; DOS must not stop everything to ask about a protected disk
    mov ax, 2524h
    int 21h
    call find_files
    call load
    MSG 'Dzvin PBX 1.2: exchange at'
    xor di, di
.open:
    call open_port
    mov [target], di
    mov al, 13              ; ends whatever was typed there before
    call tx
    STRING si, 'RESET'
    call tx_plain
    call tx_end
    MSG ' COM'
    mov al, [digits+di]
    call m_char
    inc di
    inc di
    cmp di, [slots]
    jb .open
    MSG '. HELP lists the commands.'
    call m_show
    call ticks
    mov [asked], ax
    jmp main
fail:
%ifdef WINDOW
    jmp pane_fail
%endif
    mov ah, 9
    int 21h
    mov ax, 4C01h
    int 21h

main:
    xor bp, bp              ; whether something came
    xor di, di
.exchange:
    mov [slot], di
    call receive
    jc .no_input
    inc bp
%ifdef WINDOW
    mov byte [pane_new], 1
%endif
    push bp
    call from_exchange
    pop bp
.no_input:
    mov di, [slot]
    inc di
    inc di
    cmp di, [slots]
    jb .exchange
    test bp, bp
    jnz main
    LOOK
    jnz .key
    call ticks
    sub ax, [asked]
    cmp ax, 55              ; three seconds
    jb .wait
    xor di, di
.silent:
    cmp byte [ready+di], 0
    jne .next
    mov byte [ready+di], 1  ; say it once
    MSG 'No answer. Is the exchange connected and switched on? COM'
    mov al, [digits+di]
    call m_char
    call m_show
.next:
    inc di
    inc di
    cmp di, [slots]
    jb .silent
.wait:
    REST                    ; until something happens
    jmp main
.key:
    TAKE
    call typed
    jmp main

find_files:
    mov si, config_name
    mov di, config_path
    call find_settings
    mov si, log_name
    mov bx, config_path
    mov di, log_path
    jmp settings_beside

%ifdef WINDOW
%include "pbxwin.inc"
%endif

; ---- Messages from the exchange ----

from_exchange:              ; AL = character
    cmp al, 13
    je .done
    mov si, [slot]
    mov bx, [in_length+si]
    mov di, in_line
    test si, si
    jz .first
    mov di, in_line + 80
.first:
    cmp al, 10
    je .line
    cmp bx, 78
    jae .done
    mov [di+bx], al
    inc word [in_length+si]
.done:
    ret
.line:
    mov byte [di+bx], 0
    mov word [in_length+si], 0
    mov [news], di
    mov si, di
    call word_
    jc .done
    IS 'OK'
    je .done
    IS 'DIGIT'
    je digit
    IS 'OFFHOOK'
    je off_hook
    IS 'ONHOOK'
    je on_hook
    IS 'READY'
    je is_ready
    IS 'ERR'
    je error
    IS 'MOBILE'
    je mobile_news
    IS 'INCOMING'
    je mobile_calls
    IS 'GONE'
    je mobile_gone
    IS 'TRUNK'
    jne .news
    call word_
    mov di, [slot]
    mov byte [mobile+di], 0
    IS 'MOBILE'
    jne .exchange
    mov di, [slot]
    mov byte [mobile+di], 1
    call trunk_lost
    xor al, al
    jmp .trunk
.exchange:
    IS 'ON'
    mov al, 1
    je .trunk
    call trunk_lost
    xor al, al
.trunk:
    mov di, [slot]
    mov [trunk+di], al
.news:                      ; power, broken cables and the like
    call m_time
    cmp word [slots], 2
    je .text
    MSG 'COM'
    mov di, [slot]
    mov al, [digits+di]
    call m_char
    MSG ' '
.text:
    mov si, [news]
    call m_string
    call log
    jmp m_show

exchange_of:                ; DI = the slot of the exchange that has line BX
    xor di, di
    cmp bl, PER
    jb .done
    mov di, 2
.done:
    ret

is_ready:                   ; it has just been switched on, or we have
    mov di, [slot]
    mov byte [ready+di], 1
    mov byte [trunk+di], 0
    mov byte [mobile+di], 0
    xor bx, bx
.line:
    call exchange_of
    cmp di, [slot]
    je .own
    mov al, [state+bx]      ; a line of the other one that has to do with this one?
    cmp al, CALLING
    jb .next
    cmp al, TALKING
    ja .next
    push bx
    mov bl, [peer+bx]
    call exchange_of
    pop bx
    cmp di, [slot]
    jne .next
    cmp al, RUNG
    je .stop
    call busy
    jmp .forget
.stop:
    call stop_ringing
.forget:
    xor ax, ax
    jmp .since
.own:
    xor ax, ax
    mov [state+bx], al
    mov [channel+bx], al
.since:
    push bx
    shl bx, 1
    shl bx, 1
    mov [since+bx], ax
    mov [since+bx+2], ax
    pop bx
.next:
    inc bx
    cmp bx, LINES
    jb .line
    MSG 'The exchange is ready.'
    jmp m_show

trunk_lost:                 ; conversations over it are over
    xor bx, bx
.line:
    mov al, [state+bx]
    cmp al, MOBILE_RUNG
    je .ends
    cmp al, MOBILE
    je .ends
    cmp byte [channel+bx], 0
    je .next
.ends:
    push di
    call exchange_of
    cmp al, MOBILE
    jb .busy
    cmp di, [slot]
    jne .other
    cmp al, MOBILE_RUNG
    jne .busy
    call stop_ringing
    jmp .other
.busy:
    call busy
.other:
    pop di
    push bx
    shl bx, 1
    shl bx, 1
    mov word [since+bx], 0
    mov word [since+bx+2], 0
    pop bx
.next:
    inc bx
    cmp bx, LINES
    jb .line
    ret

stop_ringing:
    mov byte [state+bx], IDLE
    TX 'STOP '
    call tx_line
    jmp tx_end

error:
    call word_
    jc .show
    IS 'LINKS'
    je .links
.show:
    MSG 'The exchange refused: '
    mov si, [news]
    call m_string
    jmp m_show
.links:                     ; all links are in use: nobody to talk through
    mov bl, [joining]
    xor bh, bh
    cmp byte [state+bx], TALKING
    jne .ignore
    MSG 'All links are busy.'
    call m_show
    call other
    mov byte [state+bx], TALKING
    call busy
    call other
    call busy
    call other
    shl bx, 1
    shl bx, 1
    mov word [since+bx], 0  ; there was no conversation
    mov word [since+bx+2], 0
.ignore:
    ret

off_hook:
    call own_line
    jc ignore
    cmp byte [state+bx], RUNG
    je answer
    cmp byte [state+bx], MOBILE_RUNG
    je mobile_answer
    mov byte [state+bx], DIALLING
    mov byte [count+bx], 0
    call number_of
    cmp byte [di], 0
    je wrong                ; a line without a number is of no use
    TX 'TONE '
    call tx_line
    TX ' DIAL'
    jmp tx_end
ignore:
    ret

answer:
    mov byte [state+bx], TALKING
    call m_number
    MSG ' answers'
    call m_show
    mov [joining], bl
    call exchange_of
    mov ax, di
    call other
    mov byte [state+bx], TALKING
    call exchange_of
    cmp ax, di
    jne .far
    call other
    TX 'CONNECT '
    call tx_line
    mov al, ' '
    call tx
    call other
    call tx_line
    call tx_end
    jmp .time
.far:                       ; the same channel of the trunk for both halves
    call free_channel
    call .half
    call other
    call .half
    call other
.time:
    push bx
    shl bx, 1
    shl bx, 1
    push cx
    push dx
    xor ah, ah
    int 1Ah
    mov [since+bx], dx
    mov [since+bx+2], cx
    pop dx
    pop cx
    pop bx
    ret
.half:                      ; AL = channel
    mov [channel+bx], al
    TX 'CONNECT '
    call tx_line
    push ax
    mov al, ' '
    call tx
    mov al, 'T'
    call tx
    pop ax
    push ax
    add al, '0'
    call tx
    pop ax
    jmp tx_end

free_channel:               ; AL = a channel that no call uses. There are as many as links
    mov al, 1
.channel:
    mov si, channel
    mov cx, LINES
.line:
    cmp [si], al
    je .taken
    inc si
    loop .line
    ret
.taken:
    inc al
    cmp al, CHANNELS
    jbe .channel
    mov al, CHANNELS        ; the exchange refuses, and both hear busy
    ret

digit:
    call own_line
    jc ignore
    cmp byte [state+bx], DIALLING
    jne ignore
    call word_
    jc ignore
    mov dl, [token]
    cmp dl, '0'
    jb ignore               ; * and # mean nothing here
    cmp dl, '9'
    ja ignore
    mov al, [count+bx]
    test al, al
    jnz .not_first
    TX 'TONE '              ; the dial tone stops at the first digit
    call tx_line
    TX ' OFF'
    call tx_end
    xor al, al
.not_first:
    cmp al, DIGITS-1
    jae wrong
    mov di, dialled
    call entry
    push bx
    mov bl, al
    mov [di+bx], dl
    mov byte [di+bx+1], 0
    pop bx
    inc byte [count+bx]
    mov si, di
    call find
    cmp al, 0FEh            ; the beginning of some number
    je ignore
    jb call_line
    push di
    call exchange_of
    cmp byte [mobile+di], 0
    pop di
    je wrong
    mov al, [prefix]
    cmp [di], al
    jne wrong
    cmp byte [count+bx], MOBILE_DIGITS
    jb ignore
    cmp byte [barred+bx], 0
    je call_mobile
wrong:
    mov byte [state+bx], DEAD
    TX 'TONE '
    call tx_line
    TX ' ERROR'
    jmp tx_end

busy:                       ; BX = line
    mov byte [state+bx], DEAD
    cmp byte [channel+bx], 0
    je .tone
    mov byte [channel+bx], 0
    TX 'RELEASE '
    call tx_line
    call tx_end
.tone:
    TX 'TONE '
    call tx_line
    TX ' BUSY'
    jmp tx_end

call_line:                  ; from BX to AL
    cmp byte [barred+bx], 0
    jne wrong
    push bx
    mov bl, al
    mov si, forwards
    xchg si, di
    call entry
    xchg si, di
    pop bx
    cmp byte [si], 0
    je .direct
    mov ah, al
    call find
    cmp al, 0FEh
    jb .direct
    mov al, ah              ; forwarded to nobody
.direct:
    push bx                 ; two exchanges need a trunk between them
    call exchange_of
    mov cx, di
    mov bl, al
    call exchange_of
    pop bx
    cmp cx, di
    je .same
    push di
    mov di, cx
    mov ch, [trunk+di]
    pop di
    and ch, [trunk+di]
    jnz .same
    MSG 'No trunk between the exchanges.'
    call m_show
    jmp busy
.same:
    push bx
    mov ah, bl
    mov bl, al
    cmp byte [state+bx], IDLE
    je .free
    pop bx
    call m_number
    MSG ' calls '
    push bx
    mov bl, al
    call m_number
    pop bx
    MSG ', busy'
    call m_show
    jmp busy
.free:
    mov [peer+bx], ah
    mov byte [state+bx], RUNG
    TX 'RING '
    call tx_line
    call tx_end
    pop bx
    mov [peer+bx], al
    mov byte [state+bx], CALLING
    TX 'TONE '
    call tx_line
    TX ' RINGING'
    call tx_end
    call m_number
    MSG ' calls '
    push bx
    mov bl, [peer+bx]
    call m_number
    pop bx
    jmp m_show

on_hook:
    call own_line
    jc .done
    mov byte [channel+bx], 0
    mov al, [state+bx]
    mov byte [state+bx], IDLE
    cmp al, TALKING
    je .talked
    cmp al, MOBILE
    je mobile_over
    cmp al, CALLING
    jne .done
    call other              ; gave up
    call stop_ringing
    call other
    call m_time
    call m_number
    MSG ' -> '
    call other
    call m_number
    MSG ' no answer'
    call log
    jmp m_show
.talked:
    call other
    call busy
    push bx                 ; who called? The caller has the time of the start
    shl bx, 1
    shl bx, 1
    mov ax, [since+bx]
    or ax, [since+bx+2]
    pop bx
    jnz .caller
    call other
.caller:
    call m_time
    call m_number
    MSG ' -> '
    push bx
    call other
    call m_number
    pop bx
    push bx
    shl bx, 1
    shl bx, 1
    add bx, since
    call m_duration
    pop bx
    call log
    call m_show
.done:
    ret

other:                      ; BX = the line that BX is connected with
    mov bl, [peer+bx]
    ret

; ---- Calls to and from a mobile network ----

m_distant:                  ; adds the mobile number that line BX talks to
    push si
    push di
    mov di, distant
    call entry
    mov si, di
    call m_string
    pop di
    pop si
    ret

call_mobile:                ; SI = DI = what line BX has dialled
    mov byte [state+bx], MOBILE
    mov byte [peer+bx], 0
    push si
    mov si, di
    call word_              ; to token
    mov di, distant
    call store
    pop si
    TX 'DIAL '
    call tx_line
    mov al, ' '
    call tx
    mov si, token
    call tx_plain
    mov al, ' '
    call tx
    call number_of
    mov si, di
    call tx_plain
    call tx_end
    call m_number
    MSG ' calls '
    call m_distant
    jmp m_show

mobile_news:                ; MOBILE line RINGING, ANSWER, BUSY, ERROR, PAGED or END
    call own_line
    jc .done
    cmp byte [state+bx], MOBILE
    jne .done
    call word_
    IS 'RINGING'
    je .rings
    IS 'ANSWER'
    je .answers
    IS 'ERROR'
    je wrong
    IS 'PAGED'
    jne .ends
    call m_distant
    MSG ' is a pager and has your number now'
    call m_show
.ends:
    call mobile_over
    jmp busy
.rings:
    TX 'TONE '
    call tx_line
    TX ' RINGING'
    jmp tx_end
.answers:
    TX 'TONE '
    call tx_line
    TX ' OFF'
    call tx_end
    call m_distant
    MSG ' answers'
    call m_show
mobile_begins:
    push bx
    shl bx, 1
    shl bx, 1
    push cx
    push dx
    xor ah, ah
    int 1Ah
    mov [since+bx], dx
    mov [since+bx+2], cx
    pop dx
    pop cx
    pop bx
mobile_news.done:
    ret

mobile_calls:               ; INCOMING channel number caller
    call line_word
    jc .done
    mov [joining], bl
    call known_word
    mov dl, 'E'             ; error
    jc .refuse
    push bx                 ; it has to be a line of this exchange
    call exchange_of
    pop bx
    cmp di, [slot]
    jne .refuse
    mov dl, 'B'             ; busy
    cmp byte [state+bx], IDLE
    jne .refuse
    call number_word
    jc .refuse
    mov di, distant
    call store
    mov byte [state+bx], MOBILE_RUNG
    mov al, [joining]
    inc al
    mov [peer+bx], al
    TX 'RING '
    call tx_line
    call tx_end
    call m_distant
    MSG ' calls '
    call m_number
    jmp m_show
.refuse:
    mov di, [slot]
    mov [target], di
    STRING si, 'REFUSE '
    call tx_plain
    mov al, [joining]
    add al, '1'
    call tx
    STRING si, ' ERROR'
    cmp dl, 'E'
    je .why
    STRING si, ' BUSY'
.why:
    call tx_plain
    call tx_end
.done:
    ret

mobile_answer:              ; the telephone at line BX was lifted
    mov byte [state+bx], MOBILE
    TX 'CONNECT '
    call tx_line
    mov al, ' '
    call tx
    mov al, 'T'
    call tx
    mov al, [peer+bx]
    add al, '0'
    call tx
    call tx_end
    call m_number
    MSG ' answers'
    call m_show
    jmp mobile_begins

mobile_gone:                ; GONE channel: the mobile telephone gave up
    call line_word
    jc .done
    mov al, bl
    inc al
    xor bx, bx
.line:
    cmp byte [state+bx], MOBILE_RUNG
    jne .next
    cmp [peer+bx], al
    jne .next
    call exchange_of
    cmp di, [slot]
    jne .next
    call stop_ringing
    call m_time
    call m_distant
    MSG ' -> '
    call m_number
    MSG ' no answer'
    call log
    call m_show
.next:
    inc bx
    cmp bx, LINES
    jb .line
.done:
    ret

mobile_over:                ; the call of line BX has ended: to the log
    call m_time
    cmp byte [peer+bx], 0
    jne .came
    call m_number
    MSG ' -> '
    call m_distant
    jmp .length
.came:
    call m_distant
    MSG ' -> '
    call m_number
.length:
    push bx
    shl bx, 1
    shl bx, 1
    add bx, since
    mov ax, [bx]
    or ax, [bx+2]
    jz .silent
    call m_duration
    pop bx
    call log
    jmp m_show
.silent:
    pop bx
    MSG ' no answer'
    call log
    jmp m_show

; ---- Numbers ----

entry:                      ; DI = table of numbers, BX = line. DI = its number
    push bx
    shl bx, 1
    shl bx, 1
    shl bx, 1
    add di, bx
    pop bx
    ret

number_of:
    mov di, numbers
    jmp entry

find:                       ; SI = number. AL = its line, 0FEh if some number begins so, 0FFh if none does
    push bx
    push cx
    push dx
    push di
    mov dl, 0FFh
    xor bx, bx
.line:
    call number_of
    cmp byte [di], 0
    je .next
    push si
.compare:
    lodsb
    cmp al, [di]
    jne .differs
    inc di
    test al, al
    jnz .compare
    pop si
    mov dl, bl
    jmp .done
.differs:
    pop si
    test al, al
    jnz .next
    mov dl, 0FEh
.next:
    inc bx
    cmp bl, [lines]
    jb .line
.done:
    mov al, dl
    pop di
    pop dx
    pop cx
    pop bx
    ret

own_line:                   ; the same for the exchange that speaks, which counts its lines from 1
    call line_word
    jc .done
    cmp bl, PER
    cmc
    jc .done
    cmp word [slot], 0
    je .done
    add bl, PER
    clc
.done:
    ret

line_word:                  ; BX = line from the next word. Carry if it is not one
    call word_
    jc .done
    push ax
    push si
    mov si, token
    xor bx, bx
.digit:
    lodsb
    test al, al
    jz .end
    sub al, '0'
    cmp al, 9
    ja .bad
    cmp bl, 9
    ja .bad                 ; three digits are too many
    mov ah, al
    mov al, 10
    push ax
    mul bl
    mov bl, al
    pop ax
    add bl, ah
    cmp bl, LINES
    ja .bad
    jmp .digit
.end:
    dec bx
    cmp bx, LINES
    cmc
    pop si
    pop ax
.done:
    ret
.bad:
    pop si
    pop ax
    stc
    ret

number_word:                ; reads a word that must be a number, or - for none (token is empty then). Carry if bad
    call word_
    jc .done
    push ax
    push si
    mov si, token
    cmp word [si], '-'
    jne .digit
    mov byte [si], 0
    jmp .good
.digit:
    lodsb
    test al, al
    jz .end
    sub al, '0'
    cmp al, 9
    ja .bad
    jmp .digit
.end:
    cmp si, token + DIGITS
    ja .bad
.good:
    clc
    jmp .out
.bad:
    stc
.out:
    pop si
    pop ax
.done:
    ret

known_word:                 ; BX = the line whose number is the next word. Carry if nobody has it
    call number_word
    jc .done
    push ax
    push si
    mov si, token
    call find
    xor bh, bh
    mov bl, al
    cmp al, LINES
    cmc
    pop si
    pop ax
.done:
    ret

conflicts:                  ; carry if token and the number of a line other than BX begin alike: 10 and 101
    push ax                 ; cannot both work, because 10 always answers first
    push cx
    push si
    push di
    mov cx, bx
    xor bx, bx
.line:
    cmp bx, cx
    je .next
    call number_of
    cmp byte [di], 0
    je .next
    mov si, token
.compare:
    lodsb
    test al, al
    jz .yes
    cmp byte [di], 0
    je .yes
    cmp al, [di]
    jne .next
    inc di
    jmp .compare
.next:
    inc bx
    cmp bx, LINES
    jb .line
    clc
    jmp .done
.yes:
    stc
.done:
    mov bx, cx
    pop di
    pop si
    pop cx
    pop ax
    ret

store:                      ; token to the table at DI, line BX
    push si
    push cx
    call entry
    mov si, token
    mov cx, DIGITS/2
    rep movsw
    pop cx
    pop si
    ret

; ---- Commands ----

command:                    ; SI = text
    call word_
    jc .done
    cmp byte [token], ';'
    je .done
    IS 'NUM'
    je .num
    IS 'FWD'
    je .fwd
    IS 'BAR'
    je .bar
    IS 'UNBAR'
    je .unbar
    IS 'MOB'
    je .mob
    IS 'LIST'
    je list
    IS 'SAVE'
    je save
    IS 'EXIT'
    je exit
    mov si, msg_help
    jmp say
.done:
    ret
.num:
    call line_word
    jc .bad
    call number_word
    jc .bad
    cmp byte [token], 0
    je .set
    call conflicts
    jc .taken
.set:
    mov di, numbers
    call store
    mov di, forwards        ; belonged to the old number
    mov byte [token], 0
    call store
    mov byte [barred+bx], 0
    jmp .ok
.taken:
    mov si, msg_taken
    jmp say
.fwd:
    call known_word
    jc .unknown
    call number_word
    jc .bad
    mov di, forwards
    call store
    jmp .ok
.bar:
    call known_word
    jc .unknown
    mov byte [barred+bx], 1
    jmp .ok
.unbar:
    call known_word
    jc .unknown
    mov byte [barred+bx], 0
    jmp .ok
.mob:
    call number_word
    jc .bad
    mov al, [token]
    mov [prefix], al
.ok:
    mov si, msg_ok
    jmp say
.bad:
    mov si, msg_help
    jmp say
.unknown:
    mov si, msg_unknown

exit:
    xor di, di
.close:
    call close_port
    inc di
    inc di
    cmp di, [slots]
    jb .close
    mov ax, 4C00h
    int 21h

list:                       ; of one exchange, or else the first lines leave the screen
    xor bx, bx
    call word_
    jc .start
    IS '2'
    jne .start
    mov bl, PER
.start:
    mov si, msg_table
    call print
    mov cl, bl
    add cl, PER
.line:
    call number_of
    cmp byte [di], 0
    je .next
    mov word [m_end], message
    mov al, bl
    inc al
    call m_two
    MSG '    '
    call m_number
    mov di, message + 14
    call pad
    mov al, [state+bx]
    push bx
    mov bl, al
    shl bx, 1
    mov si, [states+bx]
    pop bx
    call m_string
    mov di, message + 24
    call pad
    cmp byte [barred+bx], 0
    je .not_barred
    MSG 'barred '
.not_barred:
    mov di, forwards
    call entry
    cmp byte [di], 0
    je .not_forwarded
    MSG 'to '
    mov si, di
    call m_string
.not_forwarded:
    call m_close
    mov si, message
    call print
    call newline
.next:
    inc bx
    cmp bl, cl
    jb .line
    mov word [m_end], message
    ret

pad:                        ; spaces up to DI
    cmp [m_end], di
    jae .done
    MSG ' '
    jmp pad
.done:
    ret

; ---- Files ----

load:                       ; settings, or else numbers from 101 on
    mov ax, 3D00h
    mov dx, config_path
    int 21h
    jc .none
    mov bx, ax
.char:
    mov ah, 3Fh
    mov cx, 1
    mov dx, char
    int 21h
    jc .end
    test ax, ax
    jz .end
    mov al, [char]
    cmp al, 10
    je .line
    mov di, [length]
    cmp al, ' '
    jb .char
    cmp di, 40
    jae .char
    mov [line+di], al
    inc word [length]
    jmp .char
.line:
    call .run
    jmp .char
.end:
    call .run               ; the last line may have no end
    mov ah, 3Eh
    int 21h
    mov bx, PER             ; a file from before there was a second exchange?
    cmp byte [lines], PER
    je .loaded
.any:
    call number_of
    cmp byte [di], 0
    jne .loaded
    inc bx
    cmp bx, LINES
    jb .any
    mov bx, PER
    jmp .number
.loaded:
    ret
.run:
    mov di, [length]
    mov byte [line+di], 0
    mov word [length], 0
    push bx
    mov si, line
    call word_              ; SAVE and EXIT have no place in the file
    mov al, [token]
    cmp al, 'N'
    je .good
    cmp al, 'F'
    je .good
    cmp al, 'M'
    je .good
    cmp al, 'B'
    jne .skip
.good:
    mov si, line
    call command
.skip:
    pop bx
    ret
.none:
    xor bx, bx
.number:                    ; 101 to 124 and 201 to 224
    mov dl, '1'
    mov al, bl
    cmp al, PER
    jb .first
    inc dx
    sub al, PER
.first:
    inc al
    aam                     ; AH = tens, AL = ones
    add ax, '00'
    xchg al, ah
    mov [token], dl
    mov [token+1], ax
    mov byte [token+3], 0
    call conflicts
    jc .next
    mov di, numbers
    call store
.next:
    inc bl
    cmp bl, [lines]
    jb .number
    ret

save:
    mov ah, 3Ch
    xor cx, cx
    mov dx, config_path
    int 21h
    jc .failed
    mov [file], ax
    mov byte [failed], 0
    xor bx, bx
.num:
    call number_of
    cmp byte [di], 0
    je .next_num
    MSG 'NUM '
    mov al, bl
    inc al
    call m_two
    MSG ' '
    call m_number
    call m_write
.next_num:
    inc bx
    cmp bx, LINES
    jb .num
    xor bx, bx              ; these need the numbers
.more:
    cmp byte [barred+bx], 0
    je .not_barred
    MSG 'BAR '
    call m_number
    call m_write
.not_barred:
    mov di, forwards
    call entry
    cmp byte [di], 0
    je .next
    MSG 'FWD '
    call m_number
    MSG ' '
    mov si, di
    call m_string
    call m_write
.next:
    inc bx
    cmp bx, LINES
    jb .more
    MSG 'MOB '
    mov al, [prefix]
    test al, al
    jnz .prefix
    mov al, '-'
.prefix:
    call m_char
    call m_write
    mov bx, [file]
    mov ah, 3Eh
    int 21h
    jc .failed
    cmp byte [failed], 0
    jne .failed
    mov si, msg_saved
    jmp print
.failed:
    mov si, msg_failed
    jmp print

m_number:                   ; adds the number of line BX
    push si
    push di
    call number_of
    mov si, di
    call m_string
    pop di
    pop si
    ret

; ---- To the exchange ----

tx:                         ; AL = character
    push ax
    push dx
    push di
    mov di, [target]
    mov dl, al
    call send
    pop di
    pop dx
    pop ax
    ret

tx_string:                  ; SI. What follows goes to the same exchange
    push di
    call exchange_of
    mov [target], di
    pop di
tx_plain:
    push ax
.char:
    lodsb
    test al, al
    jz .done
    call tx
    jmp .char
.done:
    pop ax
    ret

tx_line:                    ; the number of line BX as the exchange counts
    push ax
    mov al, bl
    cmp al, PER
    jb .first
    sub al, PER
.first:
    inc al
    aam
    add ax, '00'
    xchg al, ah
    call tx
    mov al, ah
    call tx
    pop ax
    ret

tx_end:
    push ax
    mov al, 13
    call tx
    pop ax
    ret

%include "settings.inc"
%include "console.inc"
%include "serial2.inc"

section .data
msg_missing db 'This computer has no such port.', 13, 10, '$'
msg_usage   db 'PBX [1-4]: runs a telephone exchange at COM1 to COM4', 13, 10
            db 'PBX 12:    runs two of them as one, at COM1 and COM2', 13, 10, '$'
msg_shared  db 'COM1 and COM3, or COM2 and COM4, cannot work at the same time.', 13, 10, '$'
msg_help    db 'NUM line number    gives a line its number. A dash instead takes it away', 13, 10
            db 'FWD number number  forwards calls. A dash instead of the second one stops it', 13, 10
            db 'BAR number         allows no calls from it. UNBAR number allows them again', 13, 10
            db 'MOB digit          what numbers of the mobile network begin with, 5 by default', 13, 10
            db 'LIST               shows the lines, LIST 2 those of the second exchange', 13, 10
            db 'SAVE               writes PBX.CFG', 13, 10
            db 'EXIT               goes back to DOS. Nobody can call then', 13, 10, 0
msg_table   db 'Line  Number  Now       Calls', 13, 10, 0
msg_ok      db 'Done. SAVE keeps it.', 13, 10, 0
msg_taken   db 'Another number is the same or begins alike.', 13, 10, 0
msg_unknown db 'No line has this number.', 13, 10, 0
msg_saved   db 'Saved.', 13, 10, 0
msg_failed  db 'Cannot write PBX.CFG. Is the disk protected or full?', 13, 10, 0
states      dw s_idle, s_dialling, s_calling, s_rung, s_talking, s_dead, s_mobile, s_rung
s_idle      db '-', 0
s_dialling  db 'dialling', 0
s_calling   db 'calling', 0
s_rung      db 'rings', 0
s_talking   db 'talks', 0
s_dead      db 'off hook', 0
s_mobile    db 'mobile', 0
prefix      db '5'
config_name db 'PBX.CFG', 0
log_name    db 'PBX.LOG', 0
msg_no_log  db 'The disk is protected or full, so there is no PBX.LOG.', 0
m_end       dw message

section .bss
bss_start:
ready       resb 4          ; one in two bytes for each exchange, as are these
trunk       resb 4
mobile      resb 4
digits      resb 4          ; of the port
slot        resw 1          ; 0 or 2: the exchange that speaks
slots       resw 1          ; 2 or 4
target      resw 1          ; the exchange that we speak to
lines       resb 1          ; PER or LINES
news        resw 1          ; where the line from the exchange is
channel     resb LINES      ; of the trunk, from 1, or 0
asked       resw 1
talks       resb 1          ; commands are typed, not read from the file
failed      resb 1
no_log      resb 1
joining     resb 1
file        resw 1
char        resb 1
config_path resb 96
log_path    resb 96
in_length   resw 2
in_line     resb 160
length      resw 1
line        resb 42
token       resb 12
state       resb LINES
peer        resb LINES
count       resb LINES
barred      resb LINES
since       resd LINES      ; when a conversation began, for the one who called
numbers     resb LINES * DIGITS
forwards    resb LINES * DIGITS
dialled     resb LINES * DIGITS
distant     resb LINES * DIGITS
message     resb 120
bss_end:
