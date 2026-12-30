; BBS: a bulletin board for callers with telephone modems.
; Usage: BBS [port] ...
; With one port, 1 to 4, it takes one caller at a time. With more, up to eight of 1 to 12, see bbslines.inc.
; Everything is in one directory, which has to allow writing. When BBS.USR is not in the current one, see
; settings.inc for where it is looked for:
;     BBS.TXT   what callers see first; write your own
;     BBS.USR   people: 32 bytes each, see USER_
;     BBS.MSG   messages: 512 bytes each, see MSG_
;     FILES     files to download, and where uploads go
; With WINDOW defined it becomes VBBS, which runs in Vikna. Build with emulator/tools/build_dos.sh.

cpu 8086
org 100h
%ifdef WINDOW
%include "vikna.inc"
%endif
%include "pane.inc"
%ifndef WINDOW              ; other lines may work while this one waits
%define SHARES
%unmacro LOOK 0
%unmacro REST 0
%macro LOOK 0
    call look
%endmacro
%macro REST 0
    call rest
%endmacro
%endif

NAME_SIZE    equ 16         ; with a zero at the end
USER_NAME    equ 0
USER_HASH    equ 16         ; of the password; the password itself is not kept
USER_READ    equ 20         ; number of the last message read
USER_CALLS   equ 22
USER_SIZE    equ 32
MSG_FROM     equ 0          ; empty when the message was deleted
MSG_DATE     equ 16         ; 1990-12-24 10:30
MSG_SUBJECT  equ 33
SUBJECT_SIZE equ 40
MSG_TEXT     equ 73
MSG_SIZE     equ 512
LINE_SIZE    equ 71
PATIENCE     equ 5*60*18    ; a silent caller has to go
SECOND       equ 18

%macro SAY 1                ; text up to a zero, to the caller and to our screen
    mov si, %1
    call say
%endmacro

start:
    cld
    mov sp, stack_top
    mov byte [moved], 0
    mov si, 81h
%ifdef WINDOW
    mov si, ask_modem
    call ask_port
    mov al, 3
    call pane_open
    mov byte [pane_cursor], VK_INK^VK_PAPER
    mov byte [where], 0
%else
    call read_ports
    mov si, msg_usage
    jc fail
    cmp cx, 1
    ja lines
    jb .default
    cmp byte [ports], 4
    jae lines
.default:
    mov si, 81h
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
    mov si, msg_usage
    jae fail
    mov bl, al
.port:
    add bl, '1'
    mov [msg_port], bl
    mov [port_digit], bl
    sub bl, '1'
    call find_port
    mov si, msg_no_port
    jc fail
    call shrink
    call find_xfer
    mov dx, ignore
    mov ax, 2523h
    int 21h
    mov dx, critical
    mov ax, 2524h
    int 21h
    mov byte [local], 1     ; until somebody calls, only our screen shows things
    call go_there
    call prepare_files
    mov si, msg_no_files
    jc fail
    call open_port
    call set_up_modem
    jnc wait_for_call
    call close_port
    mov si, msg_no_modem
fail:
    call go_back
%ifdef WINDOW
    mov dx, si
    jmp pane_fail
%endif
    mov byte [local], 1
    call say
    mov ax, 4C01h
    int 21h

critical:
    mov al, 3
ignore:
    iret

go_there:                   ; to the directory with our files
    mov si, users_name
    mov di, path
    call find_settings
    cmp word [path], 'BB'   ; it is here
    je .done
    mov ah, 19h
    int 21h
    mov [old_drive], al
    mov dl, [path]
    sub dl, 'A'
    mov ah, 0Eh
    int 21h
    mov byte [old_path], '\'
    mov si, old_path+1
    xor dl, dl
    mov ah, 47h
    int 21h
    mov byte [moved], 1
    mov si, path+3
    mov di, si
.end:                       ; DI = the last \
    lodsb
    cmp al, '\'
    jne .no_folder
    lea di, [si-1]
.no_folder:
    test al, al
    jnz .end
    mov byte [di], 0
    mov dx, path+2
    mov ah, 3Bh
    int 21h
.done:
    ret

go_back:
    cmp byte [moved], 0
    je .done
    mov dx, old_path
    mov ah, 3Bh
    int 21h
    mov dl, [old_drive]
    mov ah, 0Eh
    int 21h
.done:
    ret

prepare_files:              ; carry when the disk does not let us write
    mov dx, files_name
    mov ah, 39h
    int 21h                 ; it may be there already
    mov dx, users_name
    call .touch
    jc .done
    mov dx, messages_name
.touch:
    push dx
    mov ax, 3D02h
    int 21h
    pop dx
    jnc .close
    xor cx, cx
    mov ah, 3Ch
    int 21h
    jc .done
.close:
    mov bx, ax
    mov ah, 3Eh
    int 21h
    clc
.done:
    ret

set_up_modem:               ; carry when it does not say OK
    mov cx, 3
.try:
    push cx
    call drain
    mov si, at_setup
    call send_text
    mov cx, SECOND
    call pause
    mov byte [last_two+1], 0
.answer:
    call receive
    jc .none
    mov ah, al
    mov al, [last_two+1]
    mov [last_two], ax
    cmp ax, 'OK'
    jne .answer
    pop cx
    clc
    ret
.none:
    pop cx
    loop .try
    stc
    ret

drain:
    call receive
    jnc drain
    ret

; ---- Between calls ----

wait_for_call:
    mov sp, stack_top
%ifdef WINDOW
    mov byte [where], 0
%else
    mov byte [state], LINE_WAITS
%endif
    mov byte [local], 1
    SAY msg_waiting
    mov di, heard
.next:
    call receive
    jc .idle
    cmp al, 13
    je .line
    cmp al, ' '
    jb .next
    cmp di, heard+31
    jae .next
    stosb
    jmp .next
.line:
    mov byte [di], 0
    cmp di, heard
    je .next
    SAY heard
    SAY msg_line
    mov di, heard
    cmp word [heard], 'CO'  ; CONNECT
    jne .next
    mov cx, SECOND/2        ; let the line settle
    call pause
    call carrier
    jc wait_for_call
    mov byte [local], 0
    jmp session
.idle:
%ifndef WINDOW
    call check_leaving
%endif
    LOOK
    jnz .key
    REST
    jmp .next
.key:
    TAKE
    cmp al, 27
%ifdef WINDOW
    je quit
%else
    jne .not_quit
    cmp byte [multi], 0
    je quit
    call leave_all
    jmp .next
.not_quit:
%endif
    or al, 20h
    cmp al, 'l'
    jne .next
    jmp session

quit:
    mov si, at_leave
    call send_text
    mov cx, 6
    call pause
    call close_port
    call go_back
%ifndef WINDOW
    SAY msg_line
%endif
    mov ax, 4C00h
    int 21h

goodbye:
    SAY msg_goodbye
    cmp byte [local], 0
    jne wait_for_call
    mov cx, 2*SECOND        ; until it has arrived
    call pause
    call hang_up
    call drain
    jmp wait_for_call

dropped:                    ; the caller is gone. From anywhere.
    mov sp, stack_top
    call close_file
    mov byte [local], 1
    SAY msg_dropped
    call drain
    jmp wait_for_call

; ---- A session ----

session:
    mov sp, stack_top
    mov byte [user], 0
%ifdef WINDOW
    mov byte [where], 1
%else
    mov byte [state], LINE_BUSY
%endif
    mov word [handle], 0
    SAY msg_line
    call show_banner
.name:
    SAY msg_name
    mov cx, NAME_SIZE-1
    call get_line
    cmp byte [line], 'A'    ; that also refuses an empty one
    jae .good_name
    SAY msg_bad_name
    jmp .name
.good_name:
    mov si, line
    mov di, user
    push di
    mov cx, USER_SIZE/2
    xor ax, ax
    rep stosw
    pop di
.copy:
    lodsb
    call upper
    stosb
    test al, al
    jnz .copy
    call find_user
    jc .new
    mov byte [tries], 3
.password:
    SAY msg_password
    call get_hash
    cmp ax, [user+USER_HASH]
    jne .wrong
    cmp dx, [user+USER_HASH+2]
    je .welcome
.wrong:
    SAY msg_wrong
    dec byte [tries]
    jnz .password
    jmp goodbye
.new:
    SAY msg_new
    call get_key
    push ax
    call echo_key
    pop ax
    cmp al, 'Y'
    jne .name
    SAY msg_choose
    call get_hash
    mov [user+USER_HASH], ax
    mov [user+USER_HASH+2], dx
    SAY msg_again
    call get_hash
    cmp ax, [user+USER_HASH]
    jne .different
    cmp dx, [user+USER_HASH+2]
    je .add
.different:
    SAY msg_wrong
    jmp .name
.add:
    call add_user
    jnc .welcome
    SAY msg_disk
    jmp goodbye
.welcome:
    inc word [user+USER_CALLS]
    call save_user
    SAY msg_welcome
    SAY user
    SAY msg_call
    mov ax, [user+USER_CALLS]
    call say_number
    SAY msg_news
    call count_messages
    sub ax, [user+USER_READ]
    jnc .count
    xor ax, ax
.count:
    call say_number
    SAY msg_dot

menu:
    mov sp, stack_top
    call close_file
    SAY msg_menu
    cmp byte [local], 0
    je .prompt
    SAY msg_local_menu
.prompt:
    SAY msg_prompt
%ifdef WINDOW
    mov byte [where], 2     ; the buttons for the menu
    call get_key
    mov byte [where], 1
%else
    call get_key
%endif
    push ax
    call echo_key
    pop ax
    mov si, commands
.find:
    cmp byte [si], 0
    je menu
    cmp al, [si]
    je .do
    add si, 3
    jmp .find
.do:
    call [si+1]
    jmp menu

commands:
    db 'R'
    dw read_messages
    db 'L'
    dw list_messages
    db 'P'
    dw post_message
    db 'F'
    dw list_files
    db 'D'
    dw download
    db 'U'
    dw upload
    db 'W'
    dw list_users
    db 'K'
    dw delete_message
    db 'G'
    dw goodbye
    db 0

show_banner:
    mov dx, banner_name
    mov ax, 3D00h
    int 21h
    jc .own
    mov [handle], ax
.more:
    mov bx, [handle]
    mov dx, record
    mov cx, MSG_SIZE-1
    mov ah, 3Fh
    int 21h
    jc .end
    test ax, ax
    jz .end
    mov bx, ax
    mov byte [record+bx], 0
    SAY record
    jmp .more
.end:
    call close_file
    SAY msg_line
    ret
.own:
    SAY msg_banner
    ret

; ---- People ----

find_user:                  ; by the name in `user`; fills in the rest. Carry when there is no such person.
    mov dx, users_name
    call open_file
    jc .none
    mov word [user_number], -1
.next:
    inc word [user_number]
    mov dx, record
    mov cx, USER_SIZE
    call read_file
    jc .none
    mov si, record
    mov di, user
    mov cx, NAME_SIZE
    repe cmpsb
    jne .next
    mov si, record
    mov di, user
    mov cx, USER_SIZE/2
    rep movsw
    call close_file
    clc
    ret
.none:
    call close_file
    stc
    ret

add_user:                   ; carry when it does not work
    mov dx, users_name
    call open_file
    jnc .opened
    ret
.opened:
    call end_of_file
    mov cx, USER_SIZE
    div cx
    mov [user_number], ax
    call close_file
save_user:
    mov dx, users_name
    call open_file
    jc .done
    mov ax, [user_number]
    mov cx, USER_SIZE
    call seek_record
    mov dx, user
    call write_file
    pushf
    call close_file
    popf
.done:
    ret

list_users:
    mov dx, users_name
    call open_file
    jc .done
.next:
    mov dx, user_record
    mov cx, USER_SIZE
    call read_file
    jc .done
    SAY user_record
    mov cx, user_record+NAME_SIZE+2
    sub cx, si
    add cx, 2
.pad:
    mov al, ' '
    call put
    loop .pad
    mov ax, [user_record+USER_CALLS]
    call say_number
    SAY msg_calls
    jmp .next
.done:
    jmp close_file

get_hash:                   ; asks for a line without showing it: DX:AX
    mov byte [hidden], 1
    mov cx, 20
    call get_line
    mov byte [hidden], 0
    mov si, line
    mov ax, 1505h
    mov dx, 0A35Ch
.next:
    mov bl, [si]
    inc si
    test bl, bl
    jz .done
    xor bh, bh
    xor ax, bx
    mov cx, 5               ; turn, then stir
.turn:
    shl ax, 1
    rcl dx, 1
    adc al, 0
    loop .turn
    add ax, dx
    add dx, 9E37h
    jmp .next
.done:
    ret

; ---- Messages ----

count_messages:             ; AX
    mov dx, messages_name
    call open_file
    mov ax, 0
    jc .done
    call end_of_file
    mov cx, MSG_SIZE
    div cx
    push ax
    call close_file
    pop ax
.done:
    ret

; Reads message AX, counted from 1, into `record`. Carry when there is none.
load_message:
    dec ax
    push ax
    mov dx, messages_name
    call open_file
    pop ax
    jc .done
    mov cx, MSG_SIZE
    call seek_record
    mov dx, record
    call read_file
    pushf
    call close_file
    popf
.done:
    ret

read_messages:
    SAY msg_which
    mov cx, 5
    call get_line
    call parse_number
    jnc .chosen
    mov ax, [user+USER_READ]
    inc ax
.chosen:
    test ax, ax
    jnz .from_one
    inc ax
.from_one:
    mov [message], ax
.next:
    mov ax, [message]
    call load_message
    jc .no_more
    mov ax, [message]
    cmp ax, [user+USER_READ]
    jbe .show
    mov [user+USER_READ], ax
    call save_user
.show:
    cmp byte [record+MSG_FROM], 0
    je .skip
    SAY msg_message
    mov ax, [message]
    call say_number
    SAY msg_from
    SAY record+MSG_FROM
    SAY msg_comma
    SAY record+MSG_DATE
    SAY msg_line
    SAY record+MSG_SUBJECT
    SAY msg_line
    SAY msg_line
    SAY record+MSG_TEXT
    SAY msg_continue
    call get_key
    push ax
    SAY msg_line
    pop ax
    cmp al, 'Q'
    je .done
.skip:
    inc word [message]
    jmp .next
.no_more:
    SAY msg_no_more
.done:
    ret

list_messages:              ; the last twenty
    call count_messages
    mov [last_message], ax
    test ax, ax
    jnz .some
    SAY msg_no_messages
    ret
.some:
    sub ax, 19
    jg .first
    mov ax, 1
.first:
    mov [message], ax
.next:
    mov ax, [message]
    cmp ax, [last_message]
    ja .done
    call load_message
    jc .done
    cmp byte [record+MSG_FROM], 0
    je .skip
    mov ax, [message]
    call say_number
    SAY msg_tab
    SAY record+MSG_DATE
    SAY msg_two_spaces
    SAY record+MSG_FROM
    SAY msg_colon
    SAY record+MSG_SUBJECT
    SAY msg_line
.skip:
    inc word [message]
    jmp .next
.done:
    ret

post_message:
    mov di, record
    xor ax, ax
    mov cx, MSG_SIZE/2
    rep stosw
    SAY msg_subject
    mov cx, SUBJECT_SIZE-1
    call get_line
    mov di, record+MSG_SUBJECT
    call copy_line
    cmp byte [line], 0
    jne .write
    ret
.write:
    SAY msg_text
    mov word [text_end], record+MSG_TEXT
    mov byte [lines_left], 6
.line:
    SAY msg_line_prompt
    mov cx, LINE_SIZE-1
    call get_line
    cmp byte [line], 0
    je .written
    mov di, [text_end]
    call copy_line
    dec di
    mov ax, 0A0Dh
    stosw
    mov [text_end], di
    dec byte [lines_left]
    jnz .line
.written:
    SAY msg_save
    call get_key
    push ax
    call echo_key
    pop ax
    cmp al, 'Y'
    je .save
    ret
.save:
    mov si, user
    mov di, record+MSG_FROM
    mov cx, NAME_SIZE/2
    rep movsw
    call write_date
    mov dx, messages_name
    call open_file
    jc .failed
    call end_of_file
    mov cx, MSG_SIZE
    mov dx, record
    call write_file
    pushf
    call close_file
    popf
    jc .failed
    SAY msg_saved
    call count_messages
    push ax
    dec ax
    cmp ax, [user+USER_READ]
    jne .others_first
    inc word [user+USER_READ]   ; one's own message is not news
    call save_user
.others_first:
    pop ax
    call say_number
    SAY msg_dot
    ret
.failed:
    SAY msg_disk
    ret

delete_message:             ; only for whoever sits at this computer
    cmp byte [local], 0
    jne .allowed
    ret
.allowed:
    SAY msg_delete
    mov cx, 5
    call get_line
    call parse_number
    jc .done
    test ax, ax
    jz .done
    mov [message], ax
    call load_message
    jc .done
    mov byte [record+MSG_FROM], 0
    mov dx, messages_name
    call open_file
    jc .done
    mov ax, [message]
    dec ax
    mov cx, MSG_SIZE
    call seek_record
    mov dx, record
    call write_file
    call close_file
    SAY msg_deleted
.done:
    ret

write_date:
    mov ah, 2Ah
    int 21h
    push dx
    mov di, record+MSG_DATE
    mov ax, cx
    xor dx, dx
    mov cx, 100
    div cx
    push dx
    call .two
    pop ax
    call .two
    mov al, '-'
    stosb
    pop dx
    push dx
    mov al, dh
    call .two
    mov al, '-'
    stosb
    pop dx
    mov al, dl
    call .two
    mov al, ' '
    stosb
    mov ah, 2Ch
    int 21h
    push cx
    mov al, ch
    call .two
    mov al, ':'
    stosb
    pop cx
    mov al, cl
    call .two
    xor al, al
    stosb
    ret
.two:                       ; AL as two digits
    aam
    xchg al, ah
    add ax, '00'
    stosw
    ret

; ---- Files ----

list_files:
    SAY msg_files
    mov dx, dta
    mov ah, 1Ah
    int 21h
    mov dx, files_mask
    xor cx, cx
    mov ah, 4Eh
    int 21h
    jc .done
.next:
    SAY dta+1Eh
    mov cx, dta+1Eh+16
    sub cx, si
.pad:
    mov al, ' '
    call put
    loop .pad
    mov ax, [dta+1Ah]
    mov dx, [dta+1Ch]
    call say_long
    SAY msg_line
    mov dx, dta             ; another line may have changed it
    mov ah, 1Ah
    int 21h
    mov ah, 4Fh
    int 21h
    jnc .next
.done:
    ret

download:
    cmp byte [local], 0
    je .remote
    jmp files_are_here
.remote:
    SAY msg_which_file
    mov cx, 12
    call get_line
    mov si, line
    cmp byte [si], 0
    je .done
.check:                     ; only a name, no other directory and no device
    lodsb
    test al, al
    jz .checked
    cmp al, ':'
    je .bad
    cmp al, '\'
    je .bad
    cmp al, '/'
    je .bad
    cmp al, '*'
    je .bad
    cmp al, '?'
    je .bad
    cmp al, ' '
    je .bad
    jmp .check
.checked:
    mov di, path
    mov si, files_prefix
    call add_text
    mov si, line
    call add_text
    mov byte [di], 0
    mov dx, dta
    mov ah, 1Ah
    int 21h
    mov dx, path            ; a device would be opened, but not found
    xor cx, cx
    mov ah, 4Eh
    int 21h
    jc .bad
    test byte [dta+15h], 40h
    jnz .bad
    SAY msg_get_now
    mov si, xfer_send
    call begin_line
    mov si, path
    call add_text
    call transfer
    jc .failed
    SAY msg_sent
.done:
    ret
.failed:
    SAY msg_not_sent
    ret
.bad:
    SAY msg_no_file
    ret

files_are_here:
    SAY msg_here
    ret

upload:
    cmp byte [local], 0
    jne files_are_here
    SAY msg_send_now
    mov si, xfer_get
    call begin_line
    call transfer
    jc .failed
    SAY msg_got
    ret
.failed:
    SAY msg_not_got
    ret

transfer:                   ; `xfer_line` is ready up to DI. Carry when it failed.
%ifndef WINDOW
    cmp byte [multi], 0
    jne .hosted             ; the port is not for XFER to choose
%endif
    mov al, ' '
    stosb
    mov al, [port_digit]
    stosb
.hosted:
    mov si, xfer_switches
    call add_text
    mov byte [di], 13
    mov ax, di
    sub ax, xfer_line+1
    mov [xfer_line], al
    mov cx, 2*SECOND        ; the text before it has to get through
    call pause
    call run_xfer
    pushf
    mov cx, 4*SECOND        ; the other side needs a moment to return to its terminal
    call pause
    call drain
    popf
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

; ---- Records on the disk. One file is open at a time. ----

open_file:                  ; DX = name, to read and write. Carry when it fails.
    mov ax, 3D02h
    int 21h
    jc .done
    mov [handle], ax
.done:
    ret

close_file:
    mov bx, [handle]
    test bx, bx
    jz .done
    mov word [handle], 0
    mov ah, 3Eh
    int 21h
.done:
    ret

end_of_file:                ; DX:AX = its size
    mov bx, [handle]
    xor cx, cx
    xor dx, dx
    mov ax, 4202h
    int 21h
    ret

seek_record:                ; AX = number from 0, CX = size, kept
    push cx
    mul cx
    mov cx, dx
    mov dx, ax
    mov bx, [handle]
    mov ax, 4200h
    int 21h
    pop cx
    ret

read_file:                  ; CX bytes to DX. Carry when they are not all there.
    mov ah, 3Fh
    jmp write_file.do
write_file:
    mov ah, 40h
.do:
    mov bx, [handle]
    int 21h
    jc .done
    cmp ax, cx              ; carry when less
.done:
    ret

; ---- Talking to the caller ----

say:                        ; text at SI up to a zero; SI = behind it
    lodsb
    test al, al
    jz .done
    call put
    jmp say
.done:
    ret

put:                        ; AL, on our screen and to the caller. Keeps all registers.
    push ax
    push bx
    push dx
%ifdef WINDOW
    call pane_put
%else
    cmp byte [visible], 0
    je .hidden
    push ax
    mov ah, 0Eh
    mov bx, 7
    int 10h
    pop ax
.hidden:
%endif
    cmp byte [local], 0
    jne .done
    mov dl, al
.wait:
    call carrier
    jnc .connected
    jmp dropped
.connected:
    push dx
    mov dx, [base]
    add dx, 6
    in al, dx
    pop dx
    test al, 10h            ; the modem has room
    jnz .ready
%ifdef WINDOW
    hlt
%else
    REST
%endif
    jmp .wait
.ready:
    call send
.done:
    pop dx
    pop bx
    pop ax
    ret

say_number:                 ; AX
    xor dx, dx
say_long:                   ; DX:AX
    mov si, 10
    xor cx, cx
.digit:
    mov bx, ax
    mov ax, dx
    xor dx, dx
    div si
    xchg ax, bx
    div si
    push dx
    inc cx
    mov dx, bx
    mov bx, ax
    or bx, dx
    jnz .digit
.show:
    pop ax
    add al, '0'
    call put
    loop .show
    ret

get_char:                   ; AL, from the caller, or from our keyboard in a local session
    push bx
    push cx
    push dx
    call clock
    mov cx, ax
.next:
    cmp byte [local], 0
    jne .keyboard
    call receive
    jnc .done
    call carrier
    jnc .connected
    jmp dropped
.connected:
    LOOK
    jz .wait
    TAKE
    cmp al, 27              ; Esc here ends the call
    jne .wait
    SAY msg_line
    jmp goodbye
.wait:
    call clock
    sub ax, cx
    cmp ax, PATIENCE
    jb .sleep
    SAY msg_silent
    jmp goodbye
.sleep:
    REST
    jmp .next
.keyboard:
    LOOK
    jz .sleep_local
    TAKE
    cmp al, 27
    jne .done
    jmp goodbye
.sleep_local:
    REST
    jmp .next
.done:
    pop dx
    pop cx
    pop bx
    ret

get_key:                    ; one key in upper case, without showing it
    call get_char
    cmp al, 13
    je .done
    cmp al, ' '
    jb get_key
    cmp al, 126
    ja get_key
    call upper
.done:
    ret

echo_key:                   ; AL and a new line
    cmp al, ' '
    jb .line
    call put
.line:
    SAY msg_line
    ret

get_line:                   ; up to CX characters into `line`, with a zero at the end
    mov di, line
.next:
    call get_char
    cmp al, 13
    je .end
    cmp al, 8
    je .back
    cmp al, 127
    je .back
    cmp al, ' '
    jb .next
    cmp al, 126
    ja .next
    cmp di, line
    jne .room
    cmp al, ' '             ; none in front
    je .next
.room:
    mov bx, di
    sub bx, line
    cmp bx, cx
    jae .next
    stosb
    cmp byte [hidden], 0
    je .echo
    mov al, '*'
.echo:
    call put
    jmp .next
.back:
    cmp di, line
    je .next
    dec di
    SAY msg_back
    jmp .next
.end:
    mov byte [di], 0
    SAY msg_line
    ret

copy_line:                  ; `line` with its zero to DI
    mov si, line
.next:
    lodsb
    stosb
    test al, al
    jnz .next
    ret

parse_number:               ; `line` in AX, or carry
    mov si, line
    xor ax, ax
    cmp byte [si], 0
    je .bad
.next:
    mov bl, [si]
    inc si
    test bl, bl
    jz .done
    sub bl, '0'
    cmp bl, 9
    ja .bad
    xor bh, bh
    mov cx, 10
    mul cx
    test dx, dx
    jnz .bad
    add ax, bx
    jc .bad
    jmp .next
.done:
    clc
    ret
.bad:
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

%ifdef WINDOW
%include "bbswin.inc"
%endif
%include "settings.inc"
%include "serial.inc"
%include "modem.inc"
%ifndef WINDOW
%include "bbslines.inc"
%endif

; ---- Text ----

at_setup     db 'ATZ', 13, 'ATE0V1Q0S0=1', 13, 0
at_leave     db 'ATS0=0', 13, 0
users_name   db 'BBS.USR', 0
messages_name db 'BBS.MSG', 0
banner_name  db 'BBS.TXT', 0
files_name   db 'FILES', 0
files_mask   db 'FILES\*.*', 0
files_prefix db 'FILES\', 0
xfer_send    db ' SEND ', 0
xfer_get     db ' GET FILES', 0
xfer_switches db ' /C /N', 0

msg_usage    db 'BBS [port]: a bulletin board for callers with a modem at COM1 to COM4', 13, 10
             db 'BBS 1 5 6 7: with several modems, one at each of these ports', 13, 10, 0
msg_no_port  db 'This computer has no such port.', 13, 10, 0
msg_no_modem db 'No telephone modem answers at COM'
msg_port     db '1. Is it switched on?', 13, 10, 0
msg_no_files db 'Cannot write here. Copy all files of this floppy to a hard disk or to a floppy', 13, 10
             db 'that is not protected, and start BBS there.', 13, 10, 0
msg_waiting  db 13, 10, 'Hayloft BBS 1.1 waits for a call.  L log in here   Esc quit', 13, 10, 0
msg_dropped  db 13, 10, 'The caller hung up.', 13, 10, 0
msg_goodbye  db 13, 10, 'Goodbye!', 13, 10, 0
msg_silent   db 13, 10, 'Nobody there?', 0
msg_banner   db 13, 10, '=== HAYLOFT BBS ===', 13, 10, 'The owner can put a greeting into BBS.TXT.', 13, 10, 13, 10, 0
msg_name     db 'Your name: ', 0
msg_bad_name db 'A name begins with a letter.', 13, 10, 0
msg_password db 'Password: ', 0
msg_wrong    db 'That is not right.', 13, 10, 0
msg_new      db 'I do not know you. Join (Y/N)? ', 0
msg_choose   db 'Choose a password. Never use a real one here: ', 0
msg_again    db 'Once more: ', 0
msg_welcome  db 13, 10, 'Welcome, ', 0
msg_call     db '! Your call number ', 0
msg_news     db '. New messages: ', 0
msg_dot      db '.', 13, 10, 0
msg_menu     db 13, 10, 'R read      L list messages   P post     W who calls here', 13, 10
             db 'F files     D download        U upload   G goodbye', 13, 10, 0
msg_local_menu db 'K delete a message', 13, 10, 0
msg_prompt   db '> ', 0
msg_calls    db ' calls', 13, 10, 0
msg_which    db 'From which message? Enter for the new ones: ', 0
msg_message  db 13, 10, 'Message ', 0
msg_from     db ' from ', 0
msg_comma    db ', ', 0
msg_colon    db ': ', 0
msg_tab      db 9, 0
msg_two_spaces db '  ', 0
msg_continue db 13, 10, 'Enter next, Q stop ', 0
msg_no_more  db 'No more messages.', 13, 10, 0
msg_no_messages db 'No messages yet.', 13, 10, 0
msg_subject  db 'Subject: ', 0
msg_text     db 'Up to 6 lines. An empty one ends the message.', 13, 10, 0
msg_line_prompt db ': ', 0
msg_save     db 'Save it (Y/N)? ', 0
msg_saved    db 'Saved as message ', 0
msg_disk     db 'The disk is full or protected.', 13, 10, 0
msg_delete   db 'Delete which message? ', 0
msg_deleted  db 'Deleted.', 13, 10, 0
msg_files    db 'Files:', 13, 10, 0
msg_which_file db 'Download which file? ', 0
msg_no_file  db 'No such file.', 13, 10, 0
msg_get_now  db 'Start XFER GET now. In COMM press Alt+R.', 13, 10, 0
msg_send_now db 'Start XFER SEND now. In COMM press Alt+S.', 13, 10, 0
msg_sent     db 13, 10, 'The file was sent.', 13, 10, 0
msg_not_sent db 13, 10, 'The file was not sent.', 13, 10, 0
msg_got      db 13, 10, 'Thank you for the file.', 13, 10, 0
msg_not_got  db 13, 10, 'No file came, or there is one with this name already.', 13, 10, 0
msg_here     db 'The files are in the FILES directory of this computer.', 13, 10, 0
msg_back     db 8, ' ', 8, 0
msg_line     db 13, 10, 0

hidden       db 0
handle       dw 0

section .bss
local        resb 1         ; nobody on the line, or the owner is logged in here
port_digit   resb 1
last_two     resb 2
tries        resb 1
lines_left   resb 1
user_number  resw 1
message      resw 1
last_message resw 1
text_end     resw 1
heard        resb 32
line         resb LINE_SIZE+1
path         resb 96
moved        resb 1
old_drive    resb 1
old_path     resb 66
user         resb USER_SIZE
user_record  resb USER_SIZE
dta          resb 43
record       resb MSG_SIZE
             resb 512
stack_top:
