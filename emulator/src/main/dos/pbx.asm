; PBX: runs a telephone exchange that is connected to a serial port. By Dzvin Systems, 1990.
; The exchange only reports what happens on its lines, see EXCHANGE.TXT. Everything else is decided here,
; so change this program if you want your telephones to work in another way.
;
; Usage: PBX [port 1-4]. Settings are commands in PBX.CFG, finished calls are written to PBX.LOG.
; Build with: nasm -f bin pbx.asm -o PBX.COM

cpu 8086
org 100h

LINES       equ 24
DIGITS      equ 8           ; room for a number: up to 7 digits and a zero

; What a line is doing
IDLE        equ 0
DIALLING    equ 1
CALLING     equ 2           ; hears that the other telephone rings
RUNG        equ 3           ; rings itself
TALKING     equ 4
DEAD        equ 5           ; hears busy or error until the handset goes down

; A string that the code next to it uses
%macro STRING 2+            ; register, text
    [section .data]
%%s: db %2, 0
    __SECT__
    mov %1, %%s
%endmacro
%macro TX 1                 ; to the exchange
    STRING si, %1
    call tx_string
%endmacro
%macro MSG 1+               ; to the message
    STRING si, %1
    call m_string
%endmacro
%macro IS 1                 ; ZF if the word is this
    STRING di, %1
    call same
%endmacro

section .text
start:
    cld
    mov si, 81h
.argument:
    lodsb
    cmp al, ' '
    je .argument
    cmp al, 13
    je .first
    sub al, '1'
    cmp al, 4
    jb .port
    mov dx, msg_usage
    jmp fail
.first:
    xor al, al
.port:
    mov bl, al
    add al, '1'
    mov [msg_port], al
    call find_port
    jnc found
    mov dx, msg_missing
fail:
    mov ah, 9
    int 21h
    mov ax, 4C01h
    int 21h
found:
    push cs
    pop es
    mov di, bss_start       ; memory is not empty when a program starts
    mov cx, bss_end - bss_start
    xor al, al
    rep stosb
    mov dx, disk_error       ; DOS must not stop everything to ask about a protected disk
    mov ax, 2524h
    int 21h
    mov dx, msg_hello
    mov ah, 9
    int 21h
    call load
    call open_port
    call prompt
    mov al, 13              ; ends whatever was typed there before
    call tx
    TX 'RESET'
    call tx_end
    call ticks
    mov [asked], ax

main:
    call receive
    jc .no_input
    call from_exchange
    jmp main
.no_input:
    mov ah, 1
    int 16h
    jnz .key
    cmp byte [ready], 0
    jne .wait
    call ticks
    sub ax, [asked]
    cmp ax, 55              ; three seconds
    jb .wait
    mov byte [ready], 1     ; say it once
    MSG 'No answer. Is the exchange connected and switched on?'
    call m_show
.wait:
    hlt                     ; until something happens
    jmp main
.key:
    xor ah, ah
    int 16h
    call typed
    jmp main

disk_error:                 ; DOS puts the old handler back when we end
    mov al, 3               ; fail
    iret

ticks:                      ; AX = low word of the BIOS clock
    push cx
    push dx
    xor ah, ah
    int 1Ah
    mov ax, dx
    pop dx
    pop cx
    ret

; ---- Messages from the exchange ----

from_exchange:              ; AL = character
    cmp al, 13
    je .done
    cmp al, 10
    je .line
    mov di, [in_length]
    cmp di, 78
    jae .done
    mov [in_line+di], al
    inc word [in_length]
.done:
    ret
.line:
    mov di, [in_length]
    mov byte [in_line+di], 0
    mov word [in_length], 0
    mov si, in_line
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
    mov si, in_line         ; power and other news
    call m_string
    jmp m_show

is_ready:                   ; it has just been switched on, or we have
    mov byte [ready], 1
    mov cx, LINES
    mov di, state
    xor al, al
    rep stosb
    mov cx, LINES*2
    mov di, since
    xor ax, ax
    rep stosw
    MSG 'The exchange is ready.'
    jmp m_show

error:
    call word_
    jc .show
    IS 'LINKS'
    je .links
.show:
    MSG 'The exchange refused: '
    mov si, in_line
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
    call line_word
    jc ignore
    cmp byte [state+bx], RUNG
    je answer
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
    TX 'CONNECT '
    call tx_line
    mov al, ' '
    call tx
    call other
    mov byte [state+bx], TALKING
    call tx_line
    call tx_end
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

digit:
    call line_word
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
wrong:
    mov byte [state+bx], DEAD
    TX 'TONE '
    call tx_line
    TX ' ERROR'
    jmp tx_end

busy:                       ; BX = line
    mov byte [state+bx], DEAD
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
    call line_word
    jc .done
    mov al, [state+bx]
    mov byte [state+bx], IDLE
    cmp al, TALKING
    je .talked
    cmp al, CALLING
    jne .done
    call other              ; gave up
    mov byte [state+bx], IDLE
    TX 'STOP '
    call tx_line
    call tx_end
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
    call m_duration
    call log
    call m_show
.done:
    ret

other:                      ; BX = the line that BX is connected with
    mov bl, [peer+bx]
    ret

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
    cmp bx, LINES
    jb .line
.done:
    mov al, dl
    pop di
    pop dx
    pop cx
    pop bx
    ret

; ---- Words ----

word_:                      ; the next word at SI, in capitals, in token. Carry if there is none
    push ax
    push cx
    push di
.space:
    lodsb
    cmp al, ' '
    je .space
    cmp al, 9
    je .space
    mov di, token
    mov cx, 11
.letter:
    cmp al, ' '
    jbe .end
    cmp al, 'a'
    jb .capital
    cmp al, 'z'
    ja .capital
    sub al, 32
.capital:
    jcxz .skip
    stosb
    dec cx
.skip:
    lodsb
    jmp .letter
.end:
    dec si                  ; the zero at the end stays
    mov byte [di], 0
    cmp byte [token], 0
    pop di
    pop cx
    pop ax
    jne .some
    stc
    ret
.some:
    clc
    ret

same:                       ; ZF if token is the string at DI
    push ax
    push si
    mov si, token
.compare:
    lodsb
    cmp al, [di]
    jne .done
    inc di
    test al, al
    jnz .compare
.done:
    pop si
    pop ax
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

typed:                      ; AL = character
    mov di, [length]
    cmp al, 8
    je .back
    cmp al, 13
    je .enter
    cmp al, ' '
    jb .done
    cmp di, 40
    jae .done
    mov [line+di], al
    inc word [length]
    jmp put
.back:
    test di, di
    jz .done
    dec word [length]
    call put
    mov al, ' '
    call put
    mov al, 8
    jmp put
.enter:
    mov byte [line+di], 0
    mov word [length], 0
    call newline
    mov si, line
    mov byte [talks], 1
    call command
    mov byte [talks], 0
    jmp prompt
.done:
    ret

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
.ok:
    mov si, msg_ok
    jmp say
.bad:
    mov si, msg_help
    jmp say
.unknown:
    mov si, msg_unknown

say:                        ; prints SI, except while settings are read
    cmp byte [talks], 0
    jne print
    ret
print:
    lodsb
    test al, al
    jz .done
    call put
    jmp print
.done:
    ret

exit:
    call close_port
    mov ax, 4C00h
    int 21h

list:
    mov si, msg_table
    call print
    xor bx, bx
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
    cmp bx, LINES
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
    mov dx, config_name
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
.number:
    mov di, numbers
    call entry
    mov al, bl
    inc al
    aam                     ; AH = tens, AL = ones
    add ax, '00'
    mov byte [di], '1'
    mov [di+1], ah
    mov [di+2], al
    inc bx
    cmp bx, LINES
    jb .number
    ret

save:
    mov ah, 3Ch
    xor cx, cx
    mov dx, config_name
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

m_write:                    ; the message as a line of the file
    push si
    MSG {13, 10}
    pop si
    call m_close
    push bx
    push cx
    push dx
    mov dx, message
    mov cx, [m_end]
    sub cx, dx
    mov bx, [file]
    mov ah, 40h
    int 21h
    jc .bad
    cmp ax, cx
    je .good
.bad:
    mov byte [failed], 1
.good:
    pop dx
    pop cx
    pop bx
    mov word [m_end], message
    ret

log:                        ; adds the message to the log and keeps it
    push ax
    push bx
    push cx
    push dx
    mov ax, 3D01h
    mov dx, log_name
    int 21h
    jnc .open
    mov ah, 3Ch
    xor cx, cx
    mov dx, log_name
    int 21h
    jnc .open
    cmp byte [no_log], 0    ; say it once
    jne .done
    mov byte [no_log], 1
    call m_show
    MSG 'The disk is protected or full, so there is no PBX.LOG.'
    jmp .done
.open:
    mov bx, ax
    mov [file], ax
    mov ax, 4202h           ; to the end
    xor cx, cx
    xor dx, dx
    int 21h
    mov dx, [m_end]
    call m_write
    mov [m_end], dx
    mov ah, 3Eh
    int 21h
.done:
    pop dx
    pop cx
    pop bx
    pop ax
    ret

; ---- A message is put together first and shown as a whole ----

m_string:                   ; adds SI
    push ax
    push si
    push di
    mov di, [m_end]
.char:
    lodsb
    test al, al
    jz .done
    stosb
    jmp .char
.done:
    mov [m_end], di
    pop di
    pop si
    pop ax
    ret

m_number:                   ; adds the number of line BX
    push si
    push di
    call number_of
    mov si, di
    call m_string
    pop di
    pop si
    ret

m_two:                      ; adds AL as two digits
    push ax
    push di
    aam
    add ax, '00'
    xchg al, ah
    mov di, [m_end]
    stosw
    mov [m_end], di
    pop di
    pop ax
    ret

m_time:                     ; adds month, day and time
    push ax
    push cx
    push dx
    mov ah, 2Ah
    int 21h
    mov al, dh
    call m_two
    MSG '-'
    mov al, dl
    call m_two
    MSG ' '
    mov ah, 2Ch
    int 21h
    mov al, ch
    call m_two
    MSG ':'
    mov al, cl
    call m_two
    MSG '  '
    pop dx
    pop cx
    pop ax
    ret

m_duration:                 ; adds the length of the call that line BX made, and forgets when it began
    push ax
    push bx
    push cx
    push dx
    shl bx, 1
    shl bx, 1
    xor ah, ah
    int 1Ah
    sub dx, [since+bx]
    sbb cx, [since+bx+2]
    jnc .same_day
    add dx, 00B0h           ; 1800B0h ticks in a day
    adc cx, 0018h
.same_day:
    mov word [since+bx], 0
    mov word [since+bx+2], 0
    mov ax, dx
    mov dx, cx
    mov bx, 1092            ; ticks in a minute
    div bx
    push dx
    MSG '  '
    cmp ax, 99
    jbe .minutes
    mov ax, 99
.minutes:
    call m_two
    MSG ':'
    pop ax
    mov bx, 10
    mul bx
    mov bx, 183
    div bx
    call m_two
    pop dx
    pop cx
    pop bx
    pop ax
    ret

m_close:
    push di
    mov di, [m_end]
    mov byte [di], 0
    pop di
    ret

m_show:                     ; prints the message above the command that is being typed
    push ax
    push cx
    push si
    call m_close
    mov al, 13
    call put
    mov cx, [length]
    add cx, 2
.clear:
    mov al, ' '
    call put
    loop .clear
    mov al, 13
    call put
    mov si, message
    call print
    call newline
    mov word [m_end], message
    call prompt
    pop si
    pop cx
    pop ax
    ret

prompt:
    push ax
    push si
    push di
    mov al, '>'
    call put
    mov al, ' '
    call put
    mov di, [length]
    mov byte [line+di], 0
    mov si, line
    call print
    pop di
    pop si
    pop ax
    ret

newline:
    mov al, 13
    call put
    mov al, 10
put:                        ; AL = character
    push ax
    push bx
    push bp
    mov ah, 0Eh
    mov bx, 7
    int 10h
    pop bp
    pop bx
    pop ax
    ret

; ---- To the exchange ----

tx:                         ; AL = character
    push ax
    push dx
    mov dl, al
    call send
    pop dx
    pop ax
    ret

tx_string:                  ; SI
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

%include "serial.inc"

section .data
msg_hello   db 'Dzvin PBX 1.0: exchange at COM'
msg_port    db '1. HELP lists the commands.', 13, 10, '$'
msg_missing db 'This computer has no such port.', 13, 10, '$'
msg_usage   db 'PBX [1-4]: runs a telephone exchange at COM1 to COM4', 13, 10, '$'
msg_help    db 'NUM line number    gives a line its number. A dash instead takes it away', 13, 10
            db 'FWD number number  forwards calls. A dash instead of the second one stops it', 13, 10
            db 'BAR number         allows no calls from it. UNBAR number allows them again', 13, 10
            db 'LIST               shows the lines', 13, 10
            db 'SAVE               writes PBX.CFG', 13, 10
            db 'EXIT               goes back to DOS. Nobody can call then', 13, 10, 0
msg_table   db 'Line  Number  Now       Calls', 13, 10, 0
msg_ok      db 'Done. SAVE keeps it.', 13, 10, 0
msg_taken   db 'Another number is the same or begins alike.', 13, 10, 0
msg_unknown db 'No line has this number.', 13, 10, 0
msg_saved   db 'Saved.', 13, 10, 0
msg_failed  db 'Cannot write PBX.CFG. Is the disk protected or full?', 13, 10, 0
states      dw s_idle, s_dialling, s_calling, s_rung, s_talking, s_dead
s_idle      db '-', 0
s_dialling  db 'dialling', 0
s_calling   db 'calling', 0
s_rung      db 'rings', 0
s_talking   db 'talks', 0
s_dead      db 'off hook', 0
config_name db 'PBX.CFG', 0
log_name    db 'PBX.LOG', 0
m_end       dw message

section .bss
bss_start:
ready       resb 1
asked       resw 1
talks       resb 1          ; commands are typed, not read from the file
failed      resb 1
no_log      resb 1
joining     resb 1
file        resw 1
char        resb 1
in_length   resw 1
in_line     resb 80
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
message     resb 120
bss_end:
