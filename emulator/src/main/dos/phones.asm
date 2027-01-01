; PHONES for Vikna: a telephone book that writes messages and dials with a mobile telephone in its cradle, or with a modem.
; By MidSoft, 1991. The book is HAYCOMM.DIR, the one of COMM: a name, a space and a number in each line; _ is a space.
; Usage: PHONES [port 1-4]
; Build with: nasm -f bin phones.asm -o PHONES.COM

cpu 8086
org 100h
%include "vikna.inc"

LINE        equ 400h        ; a click on an entry
ROWS        equ 14
BOOK_SIZE   equ 2048
REPLY_SIZE  equ 3072
ENTRY_SIZE  equ 52*2+4
NAME_WIDTH  equ 34

start:
    mov sp, stack_top
    mov byte [port], 0FFh
    mov word [chosen], 0
    mov si, 81h
.argument:
    lodsb
    cmp al, ' '
    je .argument
    sub al, '1'
    cmp al, 4
    jae .no_port
    mov [port], al
.no_port:
    mov si, file_name
    mov di, path
    call find_settings
    call load
main:
    call draw
    call vk_wait
    mov cx, ax
    cmp cx, LINE
    jae .line
    cmp cx, 200h
    jae main
    cmp cx, 'a'
    jb .search
    cmp cx, 'z'
    ja .search
    sub cx, 32
.search:
    mov di, keys
.key:
    cmp word [di], 0
    je main
    cmp cx, [di]
    je .do
    add di, 4
    jmp .key
.do:
    call [di+2]
    jmp main
.line:
    sub cx, LINE
    mov [chosen], cx
    jmp main

keys        dw 27, quit, 148h, up, 150h, down, 149h, page_up, 151h, page_down
            dw 'N', new, 'E', change, 'D', delete, 153h, delete, 'M', message, 13, message, 'C', dial, 'R', read
            dw 0

quit:
    mov ax, 4C00h
    int 21h
up:
    mov ax, -1
    jmp move
down:
    mov ax, 1
    jmp move
page_up:
    mov ax, -ROWS
    jmp move
page_down:
    mov ax, ROWS
move:
    add ax, [chosen]
    jns .not_first
    xor ax, ax
.not_first:
    cmp ax, [count]
    jb .set
    mov ax, [count]
    test ax, ax
    jz .set
    dec ax
.set:
    mov [chosen], ax
    ret

; ---- The book ----

load:
    mov byte [book], 0
    mov dx, path
    mov ax, 3D00h
    int 21h
    jc .count
    mov bx, ax
    mov dx, book
    mov cx, BOOK_SIZE-ENTRY_SIZE-4
    mov ah, 3Fh
    int 21h
    jnc .read
    xor ax, ax
.read:
    mov si, ax
    add si, book
    mov ah, 3Eh
    int 21h
    cmp si, book
    je .end
    cmp byte [si-1], 10
    je .end
    mov word [si], 0A0Dh
    inc si
    inc si
.end:
    mov byte [si], 0
.count:                     ; also sets `book_end`
    mov word [count], 0
    mov si, book
.line:
    cmp byte [si], 0
    je .counted
    inc word [count]
    call skip_line
    jmp .line
.counted:
    mov [book_end], si
    xor ax, ax
    jmp move

save:
    call load.count
    mov dx, path
    xor cx, cx
    mov ah, 3Ch
    int 21h
    jc .failed
    mov bx, ax
    mov dx, book
    mov cx, [book_end]
    sub cx, dx
    mov ah, 40h
    int 21h
    pushf
    push ax
    mov ah, 3Eh
    int 21h
    pop ax
    popf
    jc .failed
    cmp ax, cx
    jae .done
.failed:
    mov si, text_failed
    call vk_message
.done:
    ret

skip_line:                  ; SI = the next line
    push ax
.letter:
    lodsb
    test al, al
    jz .end
    cmp al, 10
    jne .letter
    jmp .done
.end:
    dec si
.done:
    pop ax
    ret

find_chosen:                ; SI = its line. Carry when the book is empty.
    mov cx, [chosen]
    mov si, book
    cmp byte [si], 0
    stc
    je .done
    jcxz .there
.next:
    call skip_line
    loop .next
.there:
    clc
.done:
    ret

take_entry:                 ; SI = a line: `name` with spaces, and `number`. SI = the next line.
    push ax
    push bx
    push di
    mov di, name
    mov bx, name+50
    call .word
    mov di, number
    mov bx, number+50
.skip:
    cmp al, ' '
    jne .number
    lodsb
    jmp .skip
.number:
    cmp al, 13
    jbe .end
    dec si
    call .word
.end:
    mov byte [di], 0
.rest:                      ; AL = what was read last
    cmp al, 10
    je .done
    test al, al
    jz .back
    lodsb
    jmp .rest
.back:
    dec si
.done:
    pop di
    pop bx
    pop ax
    ret
.word:
    lodsb
    cmp al, ' '
    jbe .word_end
    cmp al, '_'
    jne .store
    mov al, ' '
.store:
    cmp di, bx
    jae .word
    stosb
    jmp .word
.word_end:
    mov byte [di], 0
    ret

new:
    mov byte [name], 0
    mov byte [number], 0
    call ask_both
    jc .done
    mov si, text_full
    cmp word [book_end], book+BOOK_SIZE-ENTRY_SIZE-4
    jae .complain
    mov di, [book_end]
    mov cx, [count]
    mov [chosen], cx
    call write_entry
    mov byte [di], 0
    jmp save
.complain:
    call vk_message
.done:
    ret

write_entry:                ; to DI, which goes on behind it
    mov si, name
.name:
    lodsb
    test al, al
    jz .named
    cmp al, ' '
    jne .store
    mov al, '_'
.store:
    stosb
    jmp .name
.named:
    mov al, ' '
    stosb
    mov si, number
.number:
    lodsb
    test al, al
    jz .numbered
    cmp al, ' '
    je .number
    stosb
    jmp .number
.numbered:
    mov ax, 0A0Dh
    stosw
    ret

ask_both:                   ; carry when nothing came of it
    mov si, ask_name
    mov di, name
    call vk_ask
    jc .done
    cmp byte [name], 'A'    ; COMM knows names by this
    mov si, text_letter
    jb .complain
    mov si, ask_number
    mov di, number
    call vk_ask
    jc .done
    cmp byte [number], 0
    mov si, text_letter
    je .complain
    clc
.done:
    ret
.complain:
    call vk_message
    stc
    ret

change:
    call find_chosen
    jc new.done
    push si
    call take_entry
    call ask_both
    pop si
    jc new.done
    push si                 ; the rest waits behind the book
    call skip_line
    mov di, reply
    mov cx, [book_end]
    sub cx, si
    inc cx
    push cx
    rep movsb
    pop cx
    pop di
    push cx
    call write_entry
    pop cx
    mov si, reply
    rep movsb
    jmp save

delete:
    call find_chosen
    jc new.done
    push si
    call take_entry
    mov di, line
    mov si, ask_delete
    call vk_add
    mov si, name
    call vk_add
    mov ax, '?'
    stosw
    mov si, line
    call vk_confirm
    pop si
    cmp al, 'Y'
    jne new.done
    mov di, si
    call skip_line
    mov cx, [book_end]
    sub cx, si
    inc cx
    rep movsb
    jmp save

; ---- The telephone ----

connect:                    ; opens the port. Carry when there is none; that has been said.
    mov bl, [port]
    cmp bl, 4
    jb .known
    push ds                 ; the only one there is?
    mov ax, 40h
    mov ds, ax
    cmp word [2], 0
    pop ds
    mov bl, 0
    je .known
    mov word [answer], '1'
    mov si, ask_port
    mov di, answer
    call vk_ask
    jc .done
    mov bl, [answer]
    sub bl, '1'
    cmp bl, 4
    jae .missing
.known:
    mov [port], bl
    call find_port
    jnc .open
.missing:
    mov byte [port], 0FFh
    mov si, text_no_port
    call vk_message
    stc
.done:
    ret
.open:
    mov dx, ignore          ; an end with Ctrl+C would leave the interrupt behind
    mov ax, 2523h
    int 21h
    call open_port
    mov si, at_setup
    mov cx, 36
    call command
    cmp al, R_OK
    je .ready
    call close_port
    mov si, text_silent
    call vk_message
    stc
    ret
.ready:
    clc
    ret
ignore:
    iret

R_NONE      equ 0           ; results of a command
R_OK        equ 1
R_TEXT      equ 2           ; it waits for the text of a message
R_CONNECT   equ 3
R_BAD       equ 4           ; and more, in the order of `results`

command:                    ; SI = text up to a zero, CX = ticks to wait for an answer. AL = result, what came is in `reply`.
    push cx
    call empty
    call send_text
    mov dl, 13
    call send
    pop cx
await:
    mov [patience], cx
    mov word [reply_end], reply
    mov word [line_at], reply
    call ticks
    mov [since], ax
.look:
    call receive
    jnc .letter
    mov cx, 1
    call vk_event
    jc .no_key
    cmp ax, 27
    je .none
.no_key:
    call ticks
    sub ax, [since]
    cmp ax, [patience]
    jb .look
.none:
    mov al, R_NONE
    ret
.letter:
    mov di, [reply_end]
    cmp al, 10
    je .line
    cmp al, 13
    je .look
    cmp di, reply+REPLY_SIZE-2
    jae .look
    stosb
    mov [reply_end], di
    cmp al, '>'
    jne .look
    dec di
    cmp di, [line_at]
    jne .look
    mov al, R_TEXT
    ret
.line:
    mov al, 0
    stosb                   ; lines end with a zero here
    mov bx, [line_at]
    mov [line_at], di
    mov [reply_end], di
    cmp di, reply+REPLY_SIZE-2
    jb .compare
    dec word [line_at]
    dec word [reply_end]
.compare:
    mov si, results
.result:
    cmp byte [si], 0
    je .look
    mov di, bx
    lodsb
    mov ah, al
    mov dx, si
.same:
    lodsb
    test al, al
    jz .found
    cmp al, [di]
    jne .different
    inc di
    jmp .same
.different:
    dec si
.end:
    lodsb
    test al, al
    jnz .end
    jmp .result
.found:
    mov [result_text], dx
    mov al, ah
    ret

results     db R_OK, 'OK', 0
            db R_CONNECT, 'CONNECT', 0
            db R_BAD, 'BUSY', 0
            db R_BAD, 'NO CARRIER', 0
            db R_BAD, 'NO ANSWER', 0
            db R_BAD, 'NO DIALTONE', 0
            db R_BAD, 'NO DIAL TONE', 0
            db R_BAD, 'ERROR', 0
            db R_BAD, '+CMS ERROR', 0
            db 0

empty:                      ; what still came from before
    call receive
    jnc empty
    ret

send_text:
    lodsb
    test al, al
    jz .done
    mov dl, al
    call send
    jmp send_text
.done:
    ret

ticks:
    push ds
    mov ax, 40h
    mov ds, ax
    mov ax, [6Ch]
    pop ds
    ret

say_working:                ; SI = text; then the name. Shows it while the telephone works.
    push si
    call vk_desk
    mov dx, 9*256+12
    mov bx, 6*256+56
    mov si, title
    call vk_window
    pop si
    mov dx, 11*256+15
    mov al, VK_PAPER
    call vk_print
    mov si, name
    call vk_print
    mov cx, 1               ; now it is on the screen
    jmp vk_event

message:
    call find_chosen
    jc .done
    call take_entry
    mov di, line            ; the question
    mov si, ask_message
    call vk_add
    mov si, name
    call vk_add
    mov si, ask_end
    call vk_add
    mov word [message_end], message_text
    mov cx, 3
.part:
    push cx
    mov byte [answer], 0
    mov si, line
    mov di, answer
    call vk_ask
    pop cx
    jc .asked               ; an empty line, or Esc
    mov di, [message_end]
    cmp di, message_text
    je .first
    mov al, ' '
    stosb
.first:
    mov si, answer
    call vk_add
    mov [message_end], di
    loop .part
.asked:
    jcxz .send
    cmp word [message_end], message_text
    je .done
    mov si, ask_send
    call vk_confirm
    cmp al, 'Y'
    jne .done
.send:
    call connect
    jc .done
    mov si, text_sending
    call say_working
    mov di, line
    mov si, at_message
    call vk_add
    mov si, number
    call vk_add
    mov ax, '"'
    stosw
    mov si, line
    mov cx, 90
    call command
    cmp al, R_TEXT
    jne .bad
    mov si, message_text
    call send_text
    mov dl, 26
    call send
    mov cx, 360
    call await
    cmp al, R_OK
    jne .bad
    call close_port
    mov si, text_sent
    jmp .say
.bad:
    mov dl, 27
    call send
    call close_port
    mov si, text_not_sent
.say:
    call vk_message
.done:
    ret

dial:
    call find_chosen
    jc message.done
    call take_entry
    call connect
    jc message.done
    mov si, text_calling
    call say_working
    mov di, line
    mov si, at_dial
    call vk_add
    mov si, number
    call vk_add
    mov si, line
    mov cx, 1080            ; a minute
    call command
    cmp al, R_CONNECT
    je .connected
    cmp al, R_NONE
    jne .refused
    mov dl, 13              ; a key ends a call that nobody has answered
    call send
    mov cx, 18
    call await
    mov si, at_hang
    mov cx, 36
    call command
    call close_port
    mov si, text_no_answer
    jmp message.say
.refused:
    call close_port
    mov si, [result_text]
    jmp message.say
.connected:
    call leave_port
    mov si, text_connected
    jmp message.say

leave_port:                 ; closes it, but the telephone keeps the line
    mov dx, [base]
    add dx, 4
    in al, dx
    push ax
    call close_port
    pop ax
    and al, 3
    mov dx, [base]
    add dx, 4
    out dx, al
    ret

; ---- Messages that came ----

read:
    call connect
    jc message.done
    mov byte [name], 0
    mov si, text_asking
    call say_working
    mov si, at_list
    mov cx, 180
    call command
    push ax
    call close_port
    pop ax
    cmp al, R_OK
    mov si, text_no_messages
    jne message.say
    mov word [first], 0
.show:
    call vk_desk
    mov si, title_messages
    mov dx, 1*256+4
    mov bx, 23*256+72
    call vk_window
    mov si, reply
    mov cx, [first]
    mov word [shown_lines], 0
    mov dx, 3*256+7
.line:
    cmp si, [reply_end]
    jae .shown
    cmp byte [si], 0
    je .skip
    cmp word [si], 'OK'
    je .skip
    cmp word [si], 'AT'
    je .skip
    test cx, cx
    jz .visible
    dec cx
    jmp .skip
.visible:
    cmp dh, 20
    jae .more
    push si
    push dx
    call show_reply
    pop dx
    pop si
    inc dh
    inc word [shown_lines]
.skip:
    lodsb
    test al, al
    jnz .skip
    jmp .line
.more:
    mov cx, 151h
    push si
    push dx
    mov dx, 21*256+14
    mov si, text_more
    call vk_button
    pop dx
    pop si
.shown:
    cmp word [shown_lines], 0
    jne .some
    cmp word [first], 0
    jne .some
    mov si, text_empty
    mov al, VK_PAPER
    call vk_print
.some:
    mov dx, 21*256+7
    mov si, text_ok
    mov cx, 13
    call vk_button
    call vk_wait
    cmp ax, 27
    je .done
    cmp ax, 13
    je .done
    cmp ax, 151h
    je .forward
    cmp ax, 149h
    jne .show
    sub word [first], 17
    jns .show
    mov word [first], 0
    jmp .show
.forward:
    cmp word [shown_lines], 17
    jb .show
    add word [first], 17
    jmp .show
.done:
    ret

show_reply:                 ; the line at SI, at DX. That of a sender gets a name.
    cmp word [si], '+C'
    jne .text
    cmp word [si+2], 'MG'
    jne .text
    mov bx, si              ; the last text in quotes
.end:
    lodsb
    test al, al
    jnz .end
    sub si, 2               ; at the last quote
.quote:
    dec si
    cmp si, bx
    jbe .text_bx
    cmp byte [si], '"'
    jne .quote
    inc si
    mov di, sender
.copy:
    lodsb
    cmp al, '"'
    je .copied
    stosb
    cmp di, sender+30
    jb .copy
.copied:
    mov byte [di], 0
    push dx
    mov si, text_from
    mov al, VK_INK
    call vk_print
    mov si, book            ; who is that?
.entry:
    cmp byte [si], 0
    je .stranger
    call take_entry
    push si
    mov si, number
    mov di, sender
.compare:
    lodsb
    cmp al, [di]
    jne .other
    inc di
    test al, al
    jnz .compare
    pop si
    mov si, name
    jmp .named
.other:
    pop si
    jmp .entry
.stranger:
    mov si, sender
.named:
    mov al, VK_INK
    call vk_print
    pop dx
    ret
.text_bx:
    mov si, bx
.text:
    mov byte [si+66], 0     ; longer ones are cut
    mov al, VK_PAPER
    jmp vk_print

; ---- The window ----

draw:
    call vk_desk
    mov al, [vk_last_row]
    sub al, 20
    shr al, 1
    mov dh, al
    mov dl, 8
    mov bx, 20*256+64
    mov si, title
    call vk_window
    push dx
    add dx, 2*256+3
    mov ax, [chosen]        ; the page with the chosen one
    push dx
    xor dx, dx
    mov cx, ROWS
    div cx
    mul cx
    pop dx
    mov cx, ax              ; number of the first
    mov si, book
    push cx
    jcxz .there
.skip:
    call skip_line
    loop .skip
.there:
    pop cx
    mov bl, ROWS
.entry:
    cmp byte [si], 0
    je .entries_done
    call take_entry
    push si
    push bx
    push cx
    cmp cx, [chosen]
    mov ax, VK_PAPER
    jne .style
    mov al, VK_INK
.style:
    push dx
    push ax
    mov bx, 1*256+58
    mov ch, al
    mov cl, ' '
    call vk_fill
    pop ax
    mov byte [name+NAME_WIDTH-2], 0
    inc dx
    mov si, name
    push dx
    call vk_print
    pop dx
    add dl, NAME_WIDTH
    mov byte [number+22], 0
    mov si, number
    call vk_print
    pop dx
    pop cx
    push cx
    add cx, LINE
    mov bx, 1*256+58
    call vk_zone
    pop cx
    pop bx
    pop si
    inc cx
    inc dh
    dec bl
    jnz .entry
.entries_done:
    cmp word [count], 0
    jne .some
    mov si, text_nobody
    mov al, VK_PAPER
    call vk_print
.some:
    pop dx
    add dx, 18*256+3
    mov di, buttons
.button:
    mov cx, [di]
    jcxz .done
    lea si, [di+2]
    call vk_button
    inc dx
    mov di, si
.end:
    inc di
    cmp byte [di-1], 0
    jne .end
    jmp .button
.done:
    ret

%include "settings.inc"
%include "serial.inc"

file_name   db 'HAYCOMM.DIR', 0
title       db 'Phone book', 0
title_messages db 'Messages', 0
buttons     dw 'N'
            db ' New ', 0
            dw 'E'
            db ' Edit ', 0
            dw 'D'
            db ' Delete ', 0
            dw 'M'
            db ' Message ', 0
            dw 'C'
            db ' Call ', 0
            dw 'R'
            db ' Read messages ', 0
            dw 0
at_setup    db 'ATE0', 0
at_message  db 'AT+CMGS="', 0
at_list     db 'AT+CMGL', 0
at_dial     db 'ATDT', 0
at_hang     db 'ATH', 0
ask_name    db 'Name, for example Mykola', 0
ask_number  db 'Number', 0
ask_delete  db 'Delete ', 0
ask_port    db 'At which COM port is the telephone, 1 to 4?', 0
ask_message db 'Message to ', 0
ask_end     db '. An empty line ends it.', 0
ask_send    db 'Send this message?', 0
text_nobody db 'Nobody is here yet. N adds somebody.', 0
text_letter db 'It needs a name that begins with a letter, and a number.', 0
text_failed db 'The phone book cannot be written. Is the disk full or', 10, 'protected?', 0
text_full   db 'The phone book is full.', 0
text_no_port db 'This computer has no such port.', 0
text_silent db 'No telephone answers. Put a mobile telephone that is on', 10, 'into its cradle, and join that with the COM port.', 0
text_sending db 'Sending a message to ', 0
text_calling db 'Calling ', 0
text_asking db 'Asking the telephone', 0
text_sent   db 'The message is on its way.', 0
text_not_sent db 'The message was not sent. It needs a GSM telephone', 10, 'with a network.', 0
text_no_answer db 'Nobody has answered.', 0
text_connected db 'Connected. "Modem calls" or Terminal goes on with', 10, 'this line.', 0
text_no_messages db 'This telephone has no messages for a computer.', 0
text_empty  db 'No messages.', 0
text_from   db 'From ', 0
text_more   db ' PgDn More ', 0
text_ok     db ' OK ', 0

section .bss
port        resb 1
chosen      resw 1
count       resw 1
first       resw 1
shown_lines resw 1
book_end    resw 1
patience    resw 1
since       resw 1
reply_end   resw 1
line_at     resw 1
result_text resw 1
message_end resw 1
path        resb 96
name        resb 52
number      resb 52
sender      resb 32
answer      resb 52
line        resb 128
message_text resb 170
book        resb BOOK_SIZE
reply       resb REPLY_SIZE
            resb 1024
stack_top:
