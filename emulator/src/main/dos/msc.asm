; MSC: runs the switching centre of a mobile network at a serial port. By Sota Telecom, 1992.
; The centre only reports who calls whom, see MSC.TXT. Everything else is decided here, so change this
; program if you want your network to work in another way. The numbers are kept by the subscriber register;
; MSC asks for them and never sees who owns one.
;
; Usage: MSC [port 1-4]. Settings are commands in MSC.CFG, calls and messages are written to MSC.LOG.
; Build with: nasm -f bin msc.asm -o MSC.COM, or for Vikna: nasm -dWINDOW -f bin msc.asm -o VMSC.COM

cpu 8086
org 100h
%ifdef WINDOW
%include "vikna.inc"
%endif
%include "pane.inc"

NUMBER      equ 10          ; room for a number: up to 9 characters and a zero
FORWARDS    equ 24
QUEUE       equ 64          ; commands that wait for OK or ERR; a power of two

; A call
struc CALL_
.from       resb 12
.to         resb 12         ; what was dialled, or where it was forwarded to
.since      resd 1          ; when somebody answered, or 0
.used       resb 1
            resb 3
endstruc                    ; 32 bytes

; What a command in the queue was for
Q_OTHER     equ 0
Q_RING      equ 1
Q_OUT       equ 2
Q_SMS       equ 3

%include "strings.inc"
%macro TX 1                 ; to the centre
    STRING si, %1
    call tx_string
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
    mov si, 81h
%ifdef WINDOW
    mov si, ask_ports
    call ask_port
    mov al, FIELD_ROW+1
    call pane_open
%endif
    xor bl, bl
.argument:
    lodsb
    cmp al, ' '
    je .argument
    cmp al, 13
    je .port
    sub al, '1'
    mov dx, msg_usage
    cmp al, 4
    jae fail
    mov bl, al
.port:
    xor di, di
    mov al, bl
    add al, '1'
    mov [digit], al
    call find_port
    mov dx, msg_missing
    jc fail
    mov dx, disk_error      ; DOS must not stop everything to ask about a protected disk
    mov ax, 2524h
    int 21h
    call find_files
    call load
    xor di, di
    call open_port
    mov al, 13              ; ends whatever was typed there before
    call tx
    TX 'RESET'
    call tx_end
    MSG 'Sota MSC 1.0: switching centre at COM'
    mov al, [digit]
    call m_char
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
    xor di, di
    call receive
    jc .no_input
%ifdef WINDOW
    mov byte [pane_new], 1
%endif
    call from_centre
    jmp main
.no_input:
    LOOK
    jnz .key
    cmp byte [ready], 0
    jne .wait
    call ticks
    sub ax, [asked]
    cmp ax, 55              ; three seconds
    jb .wait
    mov byte [ready], 1     ; say it once
    MSG 'No answer. Is the switching centre connected and switched on?'
    call m_show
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
%include "mscwin.inc"
%endif

; ---- Messages from the centre ----

from_centre:                ; AL = character
    cmp al, 13
    je .done
    mov bx, [in_length]
    cmp al, 10
    je .line
    cmp bx, 78
    jae .done
    mov [in_line+bx], al
    inc word [in_length]
.done:
    ret
.line:
    mov byte [in_line+bx], 0
    mov word [in_length], 0
    mov si, in_line
    call word_
    jc .done
    IS 'OK'
    je is_ok
    IS 'ERR'
    je is_error
    IS 'CALL'
    je new_call
    IS 'ANSWER'
    je answered
    IS 'END'
    je ended
    IS 'SMS'
    je new_sms
    IS 'READY'
    jne show_line           ; links, answers to FIND
    mov byte [ready], 1
    mov di, calls           ; nobody is connected
    mov cx, 100 * CALL__size / 2
    xor ax, ax
    rep stosw
    mov [q_in], ax
    mov [q_out], ax
    MSG 'The switching centre is ready.'
    jmp m_show
show_line:
    mov si, in_line
    call m_string
    jmp m_show

; ---- Commands to the centre are answered one after the other ----

queue:                      ; AL = what for, [id] = which call
    push bx
    mov bx, [q_in]
    mov [q_what+bx], al
    mov al, [id]
    mov [q_id+bx], al
    inc bx
    and bx, QUEUE-1
    mov [q_in], bx
    pop bx
    ret

unqueue:                    ; AL = what the answer is for, [id] and BX = the call. AL = Q_OTHER if nothing waits
    mov bx, [q_out]
    mov al, Q_OTHER
    cmp bx, [q_in]
    je .done
    mov al, [q_id+bx]
    mov [id], al
    mov al, [q_what+bx]
    inc bx
    and bx, QUEUE-1
    mov [q_out], bx
    call call_of
.done:
    ret

is_ok:
    call unqueue
    ret

is_error:
    push si
    call unqueue
    pop si
    cmp al, Q_SMS
    je .sms
    cmp al, Q_OTHER
    je show_line
    cmp byte [bx+CALL_.used], 0
    je .ignore              ; the caller gave up meanwhile
    push ax
    call word_
    pop ax
    cmp al, Q_OUT
    je .out
    IS 'NUMBER'
    je .outside
    IS 'ABSENT'
    je .absent
    IS 'PAGER'
    je .pager
    IS 'BUSY'
    je .busy
    IS 'CELL'
    je .cell
    IS 'HLR'
    jne .wrong
    MSG 'The subscriber register does not answer.'
    call m_show
.wrong:
    STRING di, 'ERROR'
    STRING dx, 'wrong number'
    jmp refuse
.outside:                   ; not a subscriber: perhaps a landline
    cmp byte [bx+CALL_.from], 'T'
    je .wrong
    mov al, Q_OUT
    call queue
    TX 'OUT '
    jmp tx_call
.out:
    IS 'TRUNK'
    je .wrong
.busy:
    STRING di, 'BUSY'
    STRING dx, 'busy'
    jmp refuse
.cell:
    STRING di, 'BUSY'
    STRING dx, 'no free channel at the tower'
    jmp refuse
.absent:
    STRING di, 'ABSENT'
    STRING dx, 'not reachable'
    jmp refuse
.pager:
    STRING di, 'PAGED'
    STRING dx, 'pager notified'
    jmp refuse
.sms:
    MSG 'Message not delivered: '
    mov si, in_line + 4
    call m_string
    jmp m_show
.ignore:
    ret

refuse:                     ; DI = tone, DX = why, BX = call
    mov al, Q_OTHER
    call queue
    TX 'TONE '
    call tx_id
    mov al, ' '
    call tx
    mov si, di
    call tx_string
    call tx_end
    call m_time
    call m_parties
    MSG ' '
    mov si, dx
    call m_string
    mov byte [bx+CALL_.used], 0
    call log
    jmp m_show

new_call:                   ; CALL id from dialled
    call id_word
    jc .done
    call word_
    jc .done
    lea di, [bx+CALL_.from]
    call keep
    call word_
    jc .done
    lea di, [bx+CALL_.to]
    call keep
    call word_              ; the answer to STATUS has one word more
    jnc show_line
    mov byte [bx+CALL_.used], 1
    mov word [bx+CALL_.since], 0
    mov word [bx+CALL_.since+2], 0
    lea si, [bx+CALL_.to]
    call forward
    jc .direct
    mov si, di
    lea di, [bx+CALL_.to]
    mov cx, NUMBER / 2
    rep movsw
.direct:
    mov al, Q_RING
    call queue
    TX 'RING '
    call tx_call
    call m_parties
    MSG ' calls'
    jmp m_show
.done:
    ret

answered:
    call id_word
    jc .done
    cmp byte [bx+CALL_.used], 0
    je .done
    xor ah, ah
    int 1Ah
    mov [bx+CALL_.since], dx
    mov [bx+CALL_.since+2], cx
    lea si, [bx+CALL_.to]
    call m_string
    MSG ' answers'
    jmp m_show
.done:
    ret

ended:
    call id_word
    jc .done
    cmp byte [bx+CALL_.used], 0
    je .done
    mov byte [bx+CALL_.used], 0
    call m_time
    call m_parties
    mov ax, [bx+CALL_.since]
    or ax, [bx+CALL_.since+2]
    jz .silent
    push bx
    add bx, CALL_.since
    call m_duration
    pop bx
    jmp .log
.silent:
    MSG ' no answer'
.log:
    call log
    jmp m_show
.done:
    ret

new_sms:                    ; SMS id from to
    call id_word
    jc .done
    push si
    mov al, Q_SMS
    call queue
    TX 'SEND '
    call tx_id
    call tx_end
    pop si
    call word_
    jc .done
    push si
    call m_time
    mov si, token
    call m_string
    pop si
    call word_
    MSG ' -> '
    mov si, token
    call m_string
    MSG ' message'
    call log
    jmp m_show
.done:
    ret

; ---- Calls ----

call_of:                    ; BX = the call [id]
    mov bl, [id]
    xor bh, bh
    push cx
    mov cl, 5
    shl bx, cl
    pop cx
    add bx, calls
    ret

id_word:                    ; [id] and BX from the next word. Carry if it is none
    call word_
    jc .done
    mov ax, [token]
    sub al, '0'
    cmp al, 9
    ja .bad
    test ah, ah
    jz .one
    cmp byte [token+2], 0
    jne .bad
    sub ah, '0'
    cmp ah, 9
    ja .bad
    xchg al, ah             ; AL = ones, AH = tens
    aad
.one:
    mov [id], al
    call call_of
    clc
.done:
    ret
.bad:
    stc
    ret

keep:                       ; token to DI, as much as fits
    push cx
    push si
    mov si, token
    mov cx, NUMBER / 2
    rep movsw
    mov byte [di-1], 0
    pop si
    pop cx
    ret

m_parties:                  ; adds "5001 -> 5002" of the call BX
    push si
    lea si, [bx+CALL_.from]
    call m_string
    MSG ' -> '
    lea si, [bx+CALL_.to]
    call m_string
    pop si
    ret

; ---- Forwarding ----

forward:                    ; SI = number. DI = where its calls go, or carry
    push ax
    push cx
    mov di, forwards
    mov cx, FORWARDS
.entry:
    push si
    push di
.compare:
    lodsb
    cmp al, [di]
    jne .differs
    inc di
    test al, al
    jnz .compare
    pop di
    pop si
    add di, NUMBER
    clc
    jmp .done
.differs:
    pop di
    pop si
    add di, 2 * NUMBER
    loop .entry
    stc
.done:
    pop cx
    pop ax
    ret

number_word:                ; the next word has to be a number, or - alone. Carry if not
    call word_
    jc .done
    push si
    mov si, token
    cmp word [si], '-'
    je .good
.digit:
    lodsb
    test al, al
    jz .end
    sub al, '0'
    cmp al, 9
    jbe .digit
.bad:
    stc
    jmp .out
.end:
    cmp si, token + NUMBER
    ja .bad
.good:
    clc
.out:
    pop si
.done:
    ret

; ---- Commands ----

command:                    ; SI = text
    call word_
    jc .done
    cmp byte [token], ';'
    je .done
    IS 'FWD'
    je .fwd
    IS 'LIST'
    je list
    IS 'STATUS'
    je .status
    IS 'FIND'
    je .find
    IS 'SAVE'
    je save
    IS 'EXIT'
    je exit
.bad:
    mov si, msg_help
    jmp say
.done:
    ret
.status:
    mov al, Q_OTHER
    call queue
    TX 'STATUS'
    jmp tx_end
.find:
    call number_word
    jc .bad
    mov al, Q_OTHER
    call queue
    TX 'FIND '
    mov si, token
    call tx_string
    jmp tx_end
.fwd:
    call number_word
    jc .bad
    cmp byte [token], '-'
    je .bad
    mov di, who
    call keep
    call number_word
    jc .bad
    mov si, who
    call forward            ; the old one goes
    jc .new
    sub di, NUMBER
    mov byte [di], 0FFh     ; begins like no number
    mov byte [di+NUMBER], 0
.new:
    cmp byte [token], '-'
    je .ok
    mov di, forwards
    mov cx, FORWARDS
.free:
    cmp byte [di], '0'
    jb .here
    cmp byte [di], 0FFh
    je .here
    add di, 2 * NUMBER
    loop .free
    mov si, msg_many
    jmp say
.here:
    mov si, who
    mov cx, NUMBER / 2
    rep movsw
    call keep
.ok:
    mov si, msg_ok
    jmp say

list:                       ; calls now, and forwarded numbers
    mov byte [any], 0
    mov bx, calls
    mov cx, 100
.call:
    cmp byte [bx+CALL_.used], 0
    je .next
    call m_parties
    mov ax, [bx+CALL_.since]
    or ax, [bx+CALL_.since+2]
    STRING si, '  talk'
    jnz .state
    STRING si, '  ringing'
.state:
    call m_string
    call .print
.next:
    add bx, CALL__size
    loop .call
    mov bx, forwards
    mov cx, FORWARDS
.forward:
    cmp byte [bx], '0'
    jb .none
    cmp byte [bx], '9'
    ja .none
    mov si, bx
    call m_string
    MSG ' goes to '
    lea si, [bx+NUMBER]
    call m_string
    call .print
.none:
    add bx, 2 * NUMBER
    loop .forward
    cmp byte [any], 0
    jne .done
    mov si, msg_nothing
    jmp print
.print:
    mov byte [any], 1
    call m_close
    mov si, message
    call print
    call newline
    mov word [m_end], message
.done:
    ret

exit:
    xor di, di
    call close_port
    mov ax, 4C00h
    int 21h

save:
    mov ah, 3Ch
    xor cx, cx
    mov dx, config_path
    int 21h
    jc .failed
    mov [file], ax
    mov byte [failed], 0
    mov bx, forwards
    mov cx, FORWARDS
.forward:
    cmp byte [bx], '0'
    jb .none
    cmp byte [bx], '9'
    ja .none
    MSG 'FWD '
    mov si, bx
    call m_string
    MSG ' '
    lea si, [bx+NUMBER]
    call m_string
    call m_write
.none:
    add bx, 2 * NUMBER
    loop .forward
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

load:                       ; runs the FWD lines of MSC.CFG
    mov ax, 3D00h
    mov dx, config_path
    int 21h
    jc .done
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
.done:
    ret
.run:
    mov di, [length]
    mov byte [line+di], 0
    mov word [length], 0
    push bx
    mov si, line
    call word_              ; other commands have no place in the file
    IS 'FWD'
    jne .skip
    mov si, line
    call command
.skip:
    pop bx
    ret

; ---- To the centre ----

tx:                         ; AL = character
    push ax
    push dx
    push di
    xor di, di
    mov dl, al
    call send
    pop di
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

tx_id:                      ; the number of the call
    push ax
    mov al, [id]
    aam
    add ax, '00'
    xchg al, ah
    call tx
    mov al, ah
    call tx
    pop ax
    ret

tx_call:                    ; the rest of RING or OUT for the call BX
    call tx_id
    mov al, ' '
    call tx
    lea si, [bx+CALL_.to]
    call tx_string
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
msg_usage   db 'MSC [1-4]: runs a mobile switching centre at COM1 to COM4', 13, 10, '$'
msg_help    db 'LIST               calls now, and what is forwarded', 13, 10
            db 'STATUS             what is connected to the centre', 13, 10
            db 'FIND number        asks the subscriber register for a number', 13, 10
            db 'FWD number number  forwards calls. A dash instead of the second one stops it', 13, 10
            db 'SAVE               writes MSC.CFG', 13, 10
            db 'EXIT               goes back to DOS. Nobody can call then', 13, 10
            db 'Numbers and names are in the register: HLR starts a terminal to it', 13, 10, 0
msg_ok      db 'Done. SAVE keeps it.', 13, 10, 0
msg_many    db 'Too many are forwarded.', 13, 10, 0
msg_nothing db 'No calls.', 13, 10, 0
msg_saved   db 'Saved.', 13, 10, 0
msg_failed  db 'Cannot write MSC.CFG. Is the disk protected or full?', 13, 10, 0
config_name db 'MSC.CFG', 0
log_name    db 'MSC.LOG', 0
msg_no_log  db 'The disk is protected or full, so there is no MSC.LOG.', 0
m_end       dw message

section .bss
bss_start:
ready       resb 1
digit       resb 1          ; of the port
asked       resw 1
talks       resb 1          ; commands are typed, not read from the file
failed      resb 1
no_log      resb 1
any         resb 1
file        resw 1
char        resb 1
id          resb 1
config_path resb 96
log_path    resb 96
in_length   resw 1
in_line     resb 80
length      resw 1
line        resb 42
token       resb 12
who         resb NUMBER
q_in        resw 1
q_out       resw 1
q_what      resb QUEUE
q_id        resb QUEUE
forwards    resb FORWARDS * 2 * NUMBER
calls       resb 100 * CALL__size
message     resb 120
bss_end:
