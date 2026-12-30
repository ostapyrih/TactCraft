; WEBSRV: shows the pages in a directory to the browsers of the network. Usage: WEBSRV [directory] [port]
; Without a directory it is C:\WEB. The network has to run, see NET. Esc ends it.
; One browser after the other: a second one waits a moment. Build with emulator/tools/build_dos.sh.
cpu 8086
org 100h

REQUEST_MOST equ 256

start:
    cld
    mov sp, stack_top
    mov di, bss_start               ; DOS leaves garbage there
    mov cx, stack_top-256
    sub cx, di
    xor al, al
    rep stosb
    mov si, 81h
    call word_to
    jc .default
    mov di, directory
    call copy_word
    call word_to
    jc .prepared
    xor bx, bx
.digit:
    lodsb
    sub al, '0'
    cmp al, 9
    ja .port
    xor ah, ah
    xchg ax, bx
    mov dx, 10
    mul dx
    add bx, ax
    jmp .digit
.port:
    test bx, bx
    jz usage
    mov [web_port], bx
    jmp .prepared
.default:
    mov si, text_web
    mov di, directory
    call copy_text
.prepared:
    mov di, directory               ; without a \ at its end
.end:
    inc di
    cmp byte [di], 0
    jne .end
    cmp byte [di-1], '\'
    jne .clean
    dec di
    mov byte [di], 0
.clean:
    mov [directory_end], di
    cmp byte [di-1], ':'            ; the whole disk?
    je .there
    mov dx, directory
    mov ax, 4300h
    int 21h
    jc no_directory
    test cl, 10h
    jz no_directory
.there:
    mov dx, disk_error              ; DOS must not stop everything to ask about a disk
    mov ax, 2524h
    int 21h
    mov dx, on_break
    mov ax, 2523h
    int 21h
    call tcp_start
    jc fail
    mov dx, msg_hello
    call say
    mov si, own_ip
    call say_ip
    cmp word [web_port], 80
    je .plain
    mov dl, ':'
    call say_char
    mov ax, [web_port]
    call say_number
.plain:
    mov dx, msg_help
    call say

again:                              ; the next browser
    mov ax, [web_port]
    mov [local_port], ax
    call tcp_listen
    xor ax, ax
    mov [request_size], ax
    mov [line_size], ax
    mov [lines], al
    mov [request_done], al
.wait:
    call tcp_poll
    call tcp_idle
    jc quit
    cmp byte [tcp_state], T_CLOSED
    je again
    cmp byte [tcp_state], T_OPEN
    jne .wait
    cmp byte [request_done], 1
    je .answer
    cmp byte [tcp_ended], 1
    je .drop
    call tcp_clock
    sub ax, [sent_at]
    cmp ax, 18*15                   ; who says nothing keeps the others waiting
    jb .wait
.drop:
    call tcp_abort
    jmp again
.answer:
    call answer
    jmp again

quit:
    call tcp_abort
    call tcp_stop
    mov ax, 4C00h
    int 21h

usage:
    mov dx, msg_usage
    jmp fail
no_directory:
    mov dx, msg_no_directory
fail:
    call say
    mov ax, 4C01h
    int 21h

on_break:                           ; Ctrl+C would leave the packet driver with a program that is gone
    iret
disk_error:
    mov al, 3
    iret

tcp_idle:                           ; carry when Esc was pressed
    mov ah, 1
    int 16h
    jz .none
    xor ah, ah
    int 16h
    cmp al, 27
    jne tcp_idle
    stc
    ret
.none:
    hlt
    clc
    ret

tcp_data:                           ; only the first line matters, and where the request ends
    cmp byte [request_done], 0
    jne .done
    lodsb
    cmp al, 13
    je .next
    cmp al, 10
    je .line
    inc word [line_size]
    cmp byte [lines], 0
    jne .next
    mov bx, [request_size]
    cmp bx, REQUEST_MOST-1
    jae .next
    mov [request+bx], al
    inc word [request_size]
    jmp .next
.line:
    cmp byte [lines], 0
    jne .later
    push si
    push cx
    mov si, request                 ; the oldest browsers send one line only
    mov cx, [request_size]
    call find_version
    pop cx
    pop si
    jne .end
    jmp .counted
.later:
    cmp word [line_size], 0
    je .end
.counted:
    mov byte [lines], 1
    mov word [line_size], 0
.next:
    loop tcp_data
.done:
    ret
.end:
    mov byte [request_done], 1
    ret

find_version:                       ; zero flag when ' HTTP/' is among the CX bytes at SI. DI = there
    sub cx, 6
    jbe .no
.next:
    push si
    push cx
    mov di, text_version
    mov cx, 6
    repe cmpsb
    pop cx
    pop si
    je .found
    inc si
    loop .next
.no:
    or al, 1
    ret
.found:
    mov di, si
    ret

; ---- The answer ----

answer:
    mov si, remote_ip
    call say_ip
    mov dl, ' '
    call say_char
    mov bx, [request_size]
    mov byte [request+bx], 0
    mov byte [brief], 1
    mov si, request
    mov cx, bx
    call find_version
    jne .cut
    mov byte [brief], 0
    mov byte [di], 0
.cut:
    mov si, request
.shown:
    lodsb
    test al, al
    jz .method
    cmp al, ' '
    jb .shown
    mov dl, al
    call say_char
    jmp .shown
.method:
    mov byte [head_only], 0
    mov si, request
    mov di, text_get
    mov cx, 4
    repe cmpsb
    je .path
    mov si, request
    mov di, text_head
    mov cx, 5
    repe cmpsb
    mov dx, answer_method
    jne .short_answer
    mov byte [head_only], 1
.path:
    cmp byte [si], '/'
    jne .missing
    mov [path], si
    mov di, [directory_end]
.letter:
    lodsb
    test al, al
    jz .complete
    cmp al, '?'
    je .complete
    cmp al, '/'
    jne .plain
    mov al, '\'
    cmp byte [di-1], al             ; also no names that begin with a dot
    je .missing
    cmp byte [si], '.'
    je .missing
.plain:
    cmp al, ':'
    je .missing
    cmp al, ' '
    jbe .missing
    cmp di, full+REQUEST_MOST
    jae .missing
    stosb
    jmp .letter
.missing:
    mov dx, answer_missing
.short_answer:
    mov [status], dx
    jmp send_message
.complete:
    mov byte [di], 0
    cmp byte [di-1], '\'
    jne .file
    mov si, text_index
    call copy_text
.file:
    mov dx, full
    mov ax, 4300h
    int 21h
    jc .missing
    test cl, 10h
    jz .open
    mov si, [path]                  ; a directory: the browser has to know, or its links go wrong
    mov di, output
    push si
    mov si, answer_moved
    call copy_text
    pop si
.where:
    lodsb
    test al, al
    jz .ends
    cmp al, '?'
    je .ends
    stosb
    jmp .where
.ends:
    mov si, answer_moved_end
    call copy_text
    mov dx, output
    jmp .short_answer
.open:
    mov dx, full
    mov ax, 3D00h
    int 21h
    jc .missing
    mov [file], ax
    mov bx, ax
    mov ax, 4400h                   ; CON would wait for keys
    int 21h
    test dl, 80h
    jz .good
    call close_file
    jmp .missing
.good:
    mov ax, 4202h
    xor cx, cx
    xor dx, dx
    int 21h
    mov [file_size], ax
    mov [file_size+2], dx
    mov ax, 4200h
    xor cx, cx
    xor dx, dx
    int 21h
    mov dx, msg_sent
    call say
    mov di, output
    cmp byte [brief], 1
    je .headed
    mov si, answer_good
    call copy_text
    call kind_of
    call copy_text
    mov si, answer_length
    call copy_text
    call add_size
    mov si, answer_end
    call copy_text
.headed:
    cmp byte [head_only], 1
    je .last
.part:                              ; DI = behind what is in `output`
    mov dx, di
    mov cx, output+TCP_BUFFER
    sub cx, di
    mov bx, [file]
    mov ah, 3Fh
    int 21h
    jc .last
    test ax, ax
    jz .last
    add di, ax
    call send_output
    jc .closed
    mov di, output
    jmp .part
.last:
    cmp di, output
    je .closed
    call send_output
.closed:
    call close_file
    jmp finish

close_file:
    mov bx, [file]
    mov ah, 3Eh
    int 21h
    ret

send_message:                       ; [status] = a whole answer: its first line, others and a text for people
    mov dl, ' '
    call say_char
    mov si, [status]
    add si, 9
    mov cx, 3
.number:
    lodsb
    mov dl, al
    call say_char
    loop .number
    mov dx, msg_line
    call say
    mov si, [status]
    mov di, output+1000
    call copy_text
    cmp byte [brief], 1
    mov si, output+1000
    jne .all
.skip:                              ; an old browser wants only the text
    lodsb
    cmp al, '<'
    jne .skip
    dec si
.all:
    mov di, output
    call copy_text
    call send_output
finish:
    call tcp_close
.wait:
    cmp byte [tcp_state], T_CLOSED
    je .done
    cmp byte [tcp_state], T_CLOSED_US   ; it only has to end now, others may go on
    je .linger
.poll:
    call tcp_poll
    hlt
    jmp .wait
.linger:
    call tcp_clock
    sub ax, [sent_at]
    cmp ax, 36
    jb .poll
    call tcp_abort
.done:
    ret

send_output:                        ; from `output` to DI. Carry when the browser is gone
    mov si, output
    mov cx, di
    sub cx, si
    call tcp_send
.wait:
    call tcp_poll
    cmp byte [tcp_state], T_OPEN
    jne .gone
    cmp word [tcp_unsent], 0
    je .good
    hlt
    jmp .wait
.gone:
    stc
    ret
.good:
    clc
    ret

kind_of:                            ; SI = what the file is, from the end of its name
    push di
    mov si, full
    xor dx, dx
.next:
    lodsb
    cmp al, '\'
    jne .dot
    xor dx, dx
.dot:
    cmp al, '.'
    jne .same
    mov dx, si
.same:
    test al, al
    jnz .next
    mov bx, kinds
    test dx, dx
    jz .unknown
.kind:
    cmp bx, kinds.end
    jae .unknown
    mov si, dx
    mov di, bx
    mov cx, 3
.letter:
    lodsb
    cmp al, 'a'
    jb .big
    sub al, 32
.big:
    scasb
    jne .other
    loop .letter
    mov si, [bx+3]
    pop di
    ret
.other:
    add bx, 5
    jmp .kind
.unknown:
    mov si, kind_binary
    pop di
    ret

add_size:                           ; [file_size] to DI
    mov si, digits_end
.next:
    mov cx, 10
    xor dx, dx
    mov ax, [file_size+2]
    div cx
    mov [file_size+2], ax
    mov ax, [file_size]
    div cx
    mov [file_size], ax
    add dl, '0'
    dec si
    mov [si], dl
    or ax, [file_size+2]
    jnz .next
    jmp copy_text

; ---- Texts ----

copy_text:                          ; SI to DI, which is at the zero then
    lodsb
    stosb
    test al, al
    jnz copy_text
    dec di
    ret

copy_word:
    lodsb
    cmp al, ' '
    jbe .end
    cmp al, '/'
    jne .plain
    mov al, '\'
.plain:
    stosb
    cmp di, directory+80
    jb copy_word
.end:
    dec si
    mov byte [di], 0
    ret

word_to:                            ; SI = the next word of the command. Carry when there is none
    lodsb
    cmp al, 13
    je .none
    cmp al, ' '
    jbe word_to
    dec si
    clc
    ret
.none:
    dec si
    stc
    ret

say:
    mov ah, 9
    int 21h
    ret
say_char:
    push ax
    mov ah, 2
    int 21h
    pop ax
    ret
say_ip:                             ; of four bytes at SI
    mov cx, 4
.next:
    lodsb
    xor ah, ah
    push cx
    call say_number
    pop cx
    cmp cx, 1
    je .last
    mov dl, '.'
    call say_char
.last:
    loop .next
    ret
say_number:                         ; AX
    mov bx, 10
    xor cx, cx
.digit:
    xor dx, dx
    div bx
    push dx
    inc cx
    test ax, ax
    jnz .digit
.show:
    pop dx
    add dl, '0'
    call say_char
    loop .show
    ret

%include "tcp.inc"

web_port    dw 80
text_web    db 'C:\WEB', 0
text_index  db 'INDEX.HTM', 0
text_get    db 'GET '
text_head   db 'HEAD '
text_version db ' HTTP/'
kinds       db 'HTM'
            dw kind_page
            db 'TXT'
            dw kind_text
            db 'ASM'
            dw kind_text
            db 'BAS'
            dw kind_text
            db 'GIF'
            dw kind_gif
.end:
kind_page   db 'text/html', 0
kind_text   db 'text/plain', 0
kind_gif    db 'image/gif', 0
kind_binary db 'application/octet-stream', 0
answer_good db 'HTTP/1.0 200 OK', 13, 10, 'Server: WEBSRV/1.0', 13, 10, 'Content-Type: ', 0
answer_length db 13, 10, 'Content-Length: ', 0
answer_end  db 13, 10, 13, 10, 0
answer_moved db 'HTTP/1.0 302 Moved', 13, 10, 'Content-Type: text/html', 13, 10, 'Location: ', 0
answer_moved_end db '/', 13, 10, 13, 10, '<P>This is a directory.', 13, 10, 0
answer_missing db 'HTTP/1.0 404 Not found', 13, 10, 'Content-Type: text/html', 13, 10, 13, 10
            db '<TITLE>Not found</TITLE><H1>Not found</H1><P>There is no such page here.', 13, 10, 0
answer_method db 'HTTP/1.0 501 Not possible', 13, 10, 'Content-Type: text/html', 13, 10, 13, 10
            db '<TITLE>Not possible</TITLE><H1>Not possible</H1><P>This server only shows pages. Forms need Novak NetWork.', 13, 10, 0
msg_usage   db 'WEBSRV shows the pages in a directory to the network: WEBSRV C:\WEB', 13, 10
            db 'or with another port than 80: WEBSRV C:\WEB 8080', 13, 10, '$'
msg_no_directory db 'There is no such directory. Make it and put a page INDEX.HTM there:', 13, 10
            db '  MD C:\WEB', 13, 10, '  EDIT C:\WEB\INDEX.HTM', 13, 10, '$'
msg_hello   db 'The others see your pages with: MOZAIKA $'
msg_help    db 13, 10, 'Esc ends it.', 13, 10, 13, 10, '$'
msg_sent    db ' 200'
msg_line    db 13, 10, '$'

section .bss
bss_start:
directory_end resw 1
path        resw 1
status      resw 1
file        resw 1
file_size   resd 1
request_size resw 1
line_size   resw 1
lines       resb 1
request_done resb 1
brief       resb 1
head_only   resb 1
            resb 10
digits_end  resb 1
request     resb REQUEST_MOST
directory:
full        resb REQUEST_MOST+100
output      resb TCP_BUFFER+1
            resb 512
stack_top:
