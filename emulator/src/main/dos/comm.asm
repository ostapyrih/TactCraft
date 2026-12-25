; COMM: calls other computers through a telephone modem.
; Usage: COMM [port 1-4]
; What you type goes to the modem, what it says is shown. The telephone book is HAYCOMM.DIR, see settings.inc:
; a name, a space and a number in each line. Files travel with XFER.
; With WINDOW defined it becomes VCOMM, which runs in Vikna. Build with emulator/tools/build_dos.sh.

cpu 8086
org 100h
%ifdef WINDOW
%include "vikna.inc"
%endif
%include "pane.inc"

LINE_SIZE   equ 64
BOOK_SIZE   equ 2048

start:
    cld
    mov sp, stack_top
    mov si, 81h
%ifdef WINDOW
    mov si, ask_modem
    call ask_port
    mov al, 3
    call pane_open
    mov byte [pane_cursor], VK_INK^VK_PAPER
%endif
.argument:
    lodsb
    cmp al, ' '
    je .argument
    mov bl, 0
    cmp al, 13
    je .port
    sub al, '1'
    cmp al, 4
    mov dx, msg_usage
    jae .fail
    mov bl, al
.port:
    add bl, '1'
    mov [msg_port], bl
    mov [port_digit], bl
    sub bl, '1'
    call find_port
    mov dx, msg_no_port
    jnc .found
.fail:
%ifdef WINDOW
    jmp pane_fail
%endif
    call print
    mov ax, 4C01h
    int 21h
.found:
    call shrink
    call find_xfer
    mov si, book_name
    mov di, book_path
    call find_settings
    mov dx, ignore          ; Ctrl+C must not leave the interrupt behind
    mov ax, 2523h
    int 21h
    mov dx, critical
    mov ax, 2524h
    int 21h
    call open_port
    mov dx, msg_hello
    call print
%ifndef WINDOW
    mov dx, msg_help
    call print
%endif
    call carrier
    jnc main                ; a call goes on
    mov si, at_setup
    call send_text

main:
    call receive
    jc .keyboard
    call show
    jmp main
.keyboard:
%ifdef WINDOW
    call carrier            ; for the title
    sbb al, al
    cmp al, [silent]
    je .same
    mov [silent], al
    mov byte [pane_new], 1
.same:
%endif
    LOOK
    jnz .key
    REST
    jmp main
.key:
    TAKE
%ifdef WINDOW
    cmp al, 27              ; the close button and Esc; modems do not need it
    jne .not_quit
    mov ax, 2D00h
.not_quit:
%endif
    test al, al
    jz .special
    mov dl, al
    call send
    jmp main
.special:
    mov si, keys
.find:
    mov al, [si]
    test al, al
    jz main
    cmp al, ah
    je .do
    add si, 3
    jmp .find
.do:
    call [si+1]
    jmp main

keys:
    db 3Bh
    dw help                 ; F1
    db 20h
    dw dial                 ; Alt+D
    db 1Eh
    dw add_number           ; Alt+A
    db 23h
    dw leave_line           ; Alt+H
    db 1Fh
    dw send_file            ; Alt+S
    db 13h
    dw receive_file         ; Alt+R
    db 2Dh
    dw quit                 ; Alt+X
    db 0

critical:
    mov al, 3
ignore:
    iret

help:
    mov dx, msg_help
    jmp print

quit:
    call close_port
%ifdef WINDOW
    mov ax, 4C00h
    int 21h
%endif
    call carrier
    mov dx, msg_still
    jnc .say
    mov dx, msg_line
.say:
    call print
    mov ax, 4C00h
    int 21h

leave_line:
    mov dx, msg_hanging
    call print
    jmp hang_up

; ---- The telephone book ----

load_book:                  ; ends with a zero
    mov byte [book], 0
    mov dx, book_path
    mov ax, 3D00h
    int 21h
    jc .done
    mov bx, ax
    mov dx, book
    mov cx, BOOK_SIZE-1
    mov ah, 3Fh
    int 21h
    jc .close
    mov si, ax
    mov byte [book+si], 0
.close:
    mov ah, 3Eh
    int 21h
.done:
    ret

dial:
    call load_book
    cmp byte [book], 0
    je .ask
%ifdef WINDOW
    jmp choose
.ask_window:
    jmp .ask
%endif
    mov dx, msg_book
    call print
    mov si, book
.list:
    lodsb
    test al, al
    jz .listed
    call show
    jmp .list
.listed:
    mov dx, msg_line
    call print
.ask:
    mov dx, msg_dial
    call ask
    jc .done
.chosen:
    mov al, [line]
    cmp al, 'A'
    jb .number
    call look_up
    jnc .number
    mov dx, msg_unknown
    jmp print
.number:
    mov si, at_dial
    call send_text
    mov si, line
    call send_text
    mov dl, 13
    jmp send
.done:
    ret

; Replaces the name in `line` by its number. Carry when it is not in the book.
look_up:
    mov si, book
.entry:
    mov di, line
.compare:
    mov al, [di]
    test al, al
    jz .name_ends
    cmp byte [si], 0
    je .missing
    call upper
    mov ah, al
    lodsb
    call upper
    inc di
    cmp al, ah
    je .compare
    dec si
.skip:
    lodsb
    test al, al
    jz .missing
    cmp al, 10
    jne .skip
    jmp .entry
.name_ends:                 ; the beginning of a name is enough
    lodsb
    cmp al, ' '
    ja .name_ends
    jb .bad
.spaces:
    lodsb
    cmp al, ' '
    je .spaces
    mov di, line
.copy:
    cmp al, ' '
    jbe .copied
    cmp di, line+LINE_SIZE-1
    jae .copied
    stosb
    lodsb
    jmp .copy
.copied:
    mov byte [di], 0
    cmp di, line
    je .missing
    clc
    ret
.bad:
    dec si
    jmp .skip
.missing:
    stc
    ret

upper:                      ; AL
    cmp al, 'a'
    jb .done
    cmp al, 'z'
    ja .done
    sub al, 20h
.done:
    ret

add_number:
    mov dx, msg_name
    call ask
    jc .done
    cmp byte [line], 'A'
    mov dx, msg_letter
    jb .say
    mov si, line
    mov di, entry
.name:
    lodsb
    test al, al
    jz .name_done
    cmp al, ' '
    jne .plain
    mov al, '_'
.plain:
    stosb
    jmp .name
.name_done:
    mov al, ' '
    stosb
    push di
    mov dx, msg_number
    call ask
    pop di
    jc .done
    mov si, line
.number:
    lodsb
    test al, al
    jz .number_done
    stosb
    jmp .number
.number_done:
    mov ax, 0A0Dh
    stosw
    mov dx, book_path
    mov ax, 3D01h
    int 21h
    jnc .opened
    mov dx, book_path
    xor cx, cx
    mov ah, 3Ch
    int 21h
    jc .failed
.opened:
    mov bx, ax
    xor cx, cx
    xor dx, dx
    mov ax, 4202h
    int 21h
    mov dx, entry
    mov cx, di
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
    jne .failed
    mov dx, msg_added
.say:
    jmp print
.failed:
    mov dx, msg_disk
    jmp print
.done:
    ret

; ---- Files ----

send_file:
    mov dx, msg_file
    call ask
    jc transfer.done
    mov si, xfer_send
    call begin_line
    mov si, line
    call add_text
    jmp transfer
receive_file:
%ifdef WINDOW
    call here
%endif
    mov dx, msg_where
    call ask
    cmp byte [last_key], 27
    je transfer.done
    mov si, xfer_get
    call begin_line
    mov si, line
    call add_text
transfer:
    mov al, ' '
    stosb
    mov al, [port_digit]
    stosb
    mov si, xfer_carrier
    call add_text
    mov byte [di], 13
    mov ax, di
    sub ax, xfer_line+1
    mov [xfer_line], al
    call run_xfer
%ifdef WINDOW
    mov dx, msg_arrived
    jnc .say
    mov dx, msg_not_arrived
.say:
    call print
%else
    mov dx, msg_back
    call print
%endif
.done:
    ret

begin_line:
    mov di, xfer_line+1
add_text:                   ; without its zero
    lodsb
    test al, al
    jz .done
    stosb
    jmp add_text
.done:
    ret

; ---- Screen and keyboard ----

%ifdef WINDOW
%include "commwin.inc"
%else
print:
    mov ah, 9
    int 21h
    ret

show:                       ; AL
    mov ah, 0Eh
    mov bx, 7
    int 10h
    ret

ask:                        ; DX = question. The answer goes to `line`, with a zero. Carry when it is empty.
    call print
    mov di, line
.key:
    xor ah, ah
    int 16h
    cmp al, 27
    je .none
    cmp al, 13
    je .end
    cmp al, 8
    je .back
    cmp al, ' '
    jb .key
    cmp di, line+LINE_SIZE-1
    jae .key
    stosb
    call show
    jmp .key
.back:
    cmp di, line
    je .key
    dec di
    call show
    mov al, ' '
    call show
    mov al, 8
    call show
    jmp .key
.none:
    mov di, line
.end:
    mov [last_key], al
    mov byte [di], 0
    mov dx, msg_line
    call print
    cmp byte [line], 1      ; carry when zero
    ret

%endif

%include "settings.inc"
%include "serial.inc"
%include "modem.inc"

at_setup    db 'ATE1V1Q0', 13, 0
at_dial     db 'ATDT', 0
book_name   db 'HAYCOMM.DIR', 0
xfer_send   db ' SEND ', 0
xfer_get    db ' GET ', 0
xfer_carrier db ' /C', 0
msg_hello   db 'Hayloft COMM 1.0: modem at COM'
msg_port    db '1, 9600 8N1', 13, 10, '$'
msg_help    db 'Alt+D dial        Alt+H hang up       Alt+A add to the telephone book', 13, 10
            db 'Alt+S send file   Alt+R receive file  Alt+X exit       F1 this help', 13, 10, '$'
msg_usage   db 'COMM [1-4]: calls other computers through a modem at COM1 to COM4', 13, 10, '$'
msg_no_port db 'This computer has no such port.', 13, 10, '$'
msg_book    db 13, 10, 'Telephone book:', 13, 10, '$'
msg_dial    db 13, 10, 'Dial which number or name? $'
msg_unknown db 'Not in the telephone book. Alt+A adds it.', 13, 10, '$'
msg_name    db 13, 10, 'Name for the telephone book: $'
msg_letter  db 'A name has to begin with a letter.', 13, 10, '$'
msg_number  db 'Its number: $'
msg_added   db 'Added.', 13, 10, '$'
msg_disk    db 'Cannot write HAYCOMM.DIR. Is the disk protected or full?', 13, 10, '$'
msg_file    db 13, 10, 'Send which file? $'
msg_where   db 13, 10, 'Where to? A directory, a new name, or just Enter for here: $'
msg_back    db 'Back in COMM. Press Enter if the other computer waits.', 13, 10, '$'
msg_hanging db 13, 10, 'Hanging up...', 13, 10, '$'
msg_still   db 13, 10, 'The call goes on. Start COMM again to return to it.'
msg_line    db 13, 10, '$'

section .bss
port_digit  resb 1
last_key    resb 1
line        resb LINE_SIZE
entry       resb 2*LINE_SIZE+4
book_path   resb 96
book        resb BOOK_SIZE
            resb 512
stack_top:
