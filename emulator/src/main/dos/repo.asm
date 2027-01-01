; REPO: keeps a program on GitHub, through an ender archive. Usage: REPO command
;   REPO LIST       REPO INSTALL SNAKE  REPO SOURCE SNAKE
;   REPO LOGIN      REPO NEW SNAKE      REPO BUILD      REPO COMMIT "Faster snakes"      REPO without a command shows all
; It looks for the archive on the network at number 250 when NET is running, otherwise at COM1. Any other place:
;   SET ARCHIVE=COM2      SET ARCHIVE=2.250
; With a telephone modem call the archive with COMM first and leave with Alt+X, the call goes on.
; With WINDOW defined it becomes VREPO, which runs in Vikna. Build with emulator/tools/build_dos.sh.
;
; This program only does what the archive asks. Frames are those of XFER, with type, session, number, data and CRC.
; It begins with G, the command as data. Each question has a number, and the answer A has the same:
;   T text                         shows it
;   Q text                         the answer is a line that somebody types
;   L index (2)                    file with this index: name (13), size (4), CRC-32 (4); nothing behind the last one
;   F offset (4), name (13), most (2)    0 and what is there, or 1 without such a file
;   W offset (4), name (13), 0, data     writes, offset 0 makes a new file. 0 when it went well
;   M 0 (4), name (13)             REPO.$$$ gets this name. 0 when it went well
;   D purpose, name (9)            goes to a directory, see repodir.inc. 0 and its path, or 1
;   I name (9), program (13)       a command for it in C:\FREEDOS, an icon in Vikna: 0 for each that is there now
;   E                              INSTALL.BAT of this directory when the end has come. The archive has asked people
;   N                              nothing: is somebody there?
;   Z result (1), text             the end
; X stops everything, from both sides. Files are only those of the current directory; the name * is REPO.CFG beside
; the program.

cpu 8086
org 100h
%ifdef WINDOW
%include "vikna.inc"
%include "pane.inc"
%endif
%define NAMES

BLOCK       equ 1000
HEADER      equ 16
TYPE        equ HEADER
SESSION     equ HEADER+1
NUMBER      equ HEADER+3
DATA        equ HEADER+5
FRAME_SIZE  equ DATA+BLOCK+2
SECOND      equ 18
FEND        equ 0C0h
FESC        equ 0DBh
TFEND       equ 0DCh
TFESC       equ 0DDh
REPO_PORT   equ 9418

start:
    cld
    mov sp, stack_top
    mov di, bss_start
    mov cx, stack_top-256
    sub cx, di
    xor al, al
    rep stosb
    mov bx, stack_top+15
    mov cl, 4
    shr bx, cl
    mov ah, 4Ah
    int 21h
    mov dx, ignore
    mov ax, 2523h
    int 21h
    mov dx, critical
    mov ax, 2524h
    int 21h
    call make_table
%ifdef WINDOW
    jmp window_main
%else
    mov si, 81h
    mov di, command
    call copy_command
    call work
    mov ah, 4Ch
    int 21h
%endif

copy_command:               ; the line at SI to DI, without its spaces in front. CX = its length
    lodsb
    cmp al, ' '
    je copy_command
    cmp al, 9
    je copy_command
    xor cx, cx
.next:
    cmp al, ' '
    jb .end
    cmp cx, 120
    jae .end
    stosb
    inc cx
    lodsb
    jmp .next
.end:
    mov [command_size], cx
    ret

critical:
    mov al, 3
ignore:
    iret

work:                       ; the command at `command`. AL = result
    mov di, old_place
    call where_am_i
    xor al, al
    stosb
    mov [stay], al
    mov [run_after], al
    call build_first
    mov al, 1
    jc .over
    mov al, 0
    jz .over
    call talk
    cmp byte [run_after], 0
    je .over
    push ax
%ifdef WINDOW
    mov dx, msg_install     ; it may ask things, and has no window for it
    call print
%else
    mov si, cmd_install
    call run
%endif
    pop ax
.over:
    test al, al
    jnz .back
    cmp byte [stay], 0
    jne .done
.back:
    push ax
    call go_back_there
    pop ax
.done:
    ret

talk:                       ; with the archive. AL = result
    xor ax, ax
    mov [filled], ax
    mov [escaped], al
    mov [last_number], ax
    call find_archive
    jc .failed
    call clock
    mov [session], ax
    call begin_session
    push ax
    call hang_up
    pop ax
    ret
.failed:
    call print
    mov al, 1
    ret

begin_session:
    mov byte [tries], 5
.hello:
    mov al, 'G'
    xor bx, bx
    call begin
    mov si, command
    mov cx, [command_size]
    rep movsb
    call finish
    mov ax, 3*SECOND
    call set_timer
    call wait_frame
    jnc .first
    test al, al
    jnz .stopped
    dec byte [tries]
    jnz .hello
    mov dx, msg_nobody
    call print
    mov al, 1
    ret
.next:
    mov ax, 60*SECOND
    call set_timer
    call wait_frame
    jc .silent
.first:
    cmp al, 'X'
    je .refused
    mov bx, [frame+NUMBER]
    cmp bx, [last_number]
    jne .new
    mov si, output          ; our answer got lost
    mov di, [output_end]
    call send_output
    jmp .next
.new:
    push bx
    mov si, frame+DATA
    mov cx, [length]
    sub cx, DATA            ; bytes at SI
    call answer
    jc .stopped2
    pop bx
    mov [last_number], bx
    cmp byte [ends], 0
    je .next
    mov al, [result]
    ret
.stopped2:
    pop bx
.stopped:
    mov al, 'X'
    xor bx, bx
    call begin
    call finish
.refused:
    mov dx, msg_stopped
    call print
    mov al, 1
    ret
.silent:
    test al, al
    jnz .stopped
    mov dx, msg_lost
    call print
    mov al, 1
    ret

; ---- Questions ----

start_answer:               ; DI = place for its data
    push bx
    mov al, 'A'
    mov bx, [frame+NUMBER]
    call begin
    pop bx
    ret

answer:                     ; AL = type, CX bytes at SI. Carry when somebody pressed Esc.
    mov byte [ends], 0
    cmp al, 'T'
    je .text
    cmp al, 'Q'
    je .question
    cmp al, 'L'
    je .list
    cmp al, 'F'
    je .read
    cmp al, 'W'
    je .write
    cmp al, 'M'
    je .move
    cmp al, 'D'
    je .folder
    cmp al, 'I'
    je .starter
    cmp al, 'E'
    je .install
    cmp al, 'Z'
    je .end
.empty:
    call start_answer
    jmp .send
.folder:
    call answer_folder
    jc .no_folder
    call start_answer
    xor al, al
    stosb
    mov si, target
    call add_word
    jmp .send
.no_folder:
    jmp .no_file
.starter:
    call make_starter
    push ax
    call start_answer
    pop ax
    stosw
    jmp .send
.install:
    mov byte [run_after], 1
    jmp .empty
.send:
    call finish
    clc
    ret
.text:
    call show_text
    jmp .empty
.end:
    lodsb
    mov [result], al
    dec cx
%ifdef WINDOW
    call list_ends
%endif
    call show_text
    mov byte [ends], 1
    jmp .empty
.question:
    call show_text
    mov ax, [frame+NUMBER]
    mov [asked], ax
    call read_line
    jc .done
    mov ax, [asked]         ; other frames may have come meanwhile
    mov [frame+NUMBER], ax
    call start_answer
    mov si, typed
    mov cx, [typed_size]
    rep movsb
    jmp .send
.done:
    ret
.list:
    lodsw
    mov [wanted], ax
    call find_index
    call start_answer
    jc .send
    call describe
    jmp .send
.read:
    call file_name
    mov ax, 3D00h
    int 21h
    jc .no_file
    mov bx, ax
    mov dx, [frame+DATA]
    mov cx, [frame+DATA+2]
    mov ax, 4200h
    int 21h
    call start_answer
    xor al, al
    stosb
    mov cx, [frame+DATA+17]
    cmp cx, BLOCK-1
    jbe .size_ok
    mov cx, BLOCK-1
.size_ok:
    mov dx, di
    mov ah, 3Fh
    int 21h
    jnc .was_read
    call close
    jmp .no_file
.was_read:
    add di, ax
    call close
    jmp .send
.no_file:
    mov al, 1
.byte:
    push ax
    call start_answer
    pop ax
    stosb
    jmp .send
.write:
    call file_name
    mov ax, [frame+DATA]
    or ax, [frame+DATA+2]
    jnz .more
    xor cx, cx
    mov ah, 3Ch
    int 21h
    jc .no_file
    mov bx, ax
    jmp .opened
.more:
    mov ax, 3D01h
    int 21h
    jc .no_file
    mov bx, ax
    mov dx, [frame+DATA]
    mov cx, [frame+DATA+2]
    mov ax, 4200h
    int 21h
.opened:
    mov cx, [length]
    sub cx, DATA+18
    jbe .written
    mov dx, frame+DATA+18
    mov ah, 40h
    int 21h
    jc .write_failed
    cmp ax, cx
    je .written
.write_failed:
    call close
    jmp .no_file
.written:
    call close
    jc .no_file
.good:
    xor al, al
    jmp .byte
.move:
    call file_name
    push dx
    mov ah, 41h
    int 21h
    pop di
    mov dx, fresh_name
    mov ah, 56h
    int 21h
    jc .no_file
    jmp .good

close:                      ; BX, keeps DI
    mov ah, 3Eh
    int 21h
    ret

file_name:                  ; DX = the name in the frame, never one of another directory
    mov byte [frame+DATA+16], 0
    mov dx, frame+DATA+4
    mov si, dx
    cmp word [si], '*'
    jne .check
    mov si, settings_name
    mov di, settings_path
    call find_settings
    mov dx, settings_path
    ret
.check:
    lodsb
    test al, al
    jz .done
    cmp al, ':'
    je .bad
    cmp al, '\'
    je .bad
    cmp al, '/'
    jne .check
.bad:
    mov byte [frame+DATA+4], 0
.done:
    ret

find_index:                 ; [wanted]: the file is in the disk transfer area then, or carry
    mov dx, transfer_area
    mov ah, 1Ah
    int 21h
    mov dx, all_files
    xor cx, cx
    mov ah, 4Eh
.next:
    int 21h
    jc .done
    cmp word [wanted], 0
    je .done                ; no carry
    dec word [wanted]
    mov ah, 4Fh
    jmp .next
.done:
    ret

describe:                   ; name, size and CRC to DI
    mov si, transfer_area+1Eh
    mov cx, 13
.name:
    lodsb
    stosb
    test al, al
    loopnz .name
    xor al, al
    rep stosb
    mov si, transfer_area+1Ah
    movsw
    movsw
    push di
    mov word [crc], 0FFFFh
    mov word [crc+2], 0FFFFh
    mov dx, transfer_area+1Eh
    mov ax, 3D00h
    int 21h
    jc .end
    mov bx, ax
.block:
    mov dx, frame
    mov cx, FRAME_SIZE
    mov ah, 3Fh
    int 21h
    jc .close
    test ax, ax
    jz .close
    push bx
    mov cx, ax
    mov si, frame
    call add_crc
    call pump               ; a connection wants to be looked after
    pop bx
    jmp .block
.close:
    mov ah, 3Eh
    int 21h
.end:
    pop di
    mov ax, [crc]
    not ax
    stosw
    mov ax, [crc+2]
    not ax
    stosw
    mov word [filled], 0    ; the frame was used for the file
    ret

add_crc:                    ; CX bytes at SI
    mov ax, [crc]
    mov dx, [crc+2]
.byte:
    mov bl, al
    xor bl, [si]
    inc si
    xor bh, bh
    shl bx, 1
    shl bx, 1
    mov al, ah
    mov ah, dl
    mov dl, dh
    xor dh, dh
    xor ax, [table+bx]
    xor dx, [table+bx+2]
    loop .byte
    mov [crc], ax
    mov [crc+2], dx
    ret

make_table:
    mov di, table
    xor cx, cx
.entry:
    mov ax, cx
    xor dx, dx
    mov bl, 8
.bit:
    shr dx, 1
    rcr ax, 1
    jnc .zero
    xor ax, 8320h
    xor dx, 0EDB8h
.zero:
    dec bl
    jnz .bit
    stosw
    mov ax, dx
    stosw
    inc cx
    cmp cx, 256
    jb .entry
    ret

; ---- Frames ----

begin:                      ; AL = type, BX = number. DI = place for data
    push ax
    push si
    push cx
    mov di, output
    mov si, ax25_header
    mov cx, HEADER/2
    rep movsw
    pop cx
    pop si
    pop ax
    stosb
    mov ax, [session]
    stosw
    mov ax, bx
    stosw
    ret

finish:                     ; DI = end of data
    mov cx, di
    sub cx, output+HEADER
    mov si, output+HEADER
    call checksum16
    mov ax, dx
    stosw
    mov [output_end], di
    mov si, output
send_output:                ; from SI to DI
    cmp byte [on_network], 0
    jne send_tcp
    mov dl, FEND
    call send
    xor dl, dl
    call send
.next:
    lodsb
    mov dl, al
    cmp al, FEND
    mov ah, TFEND
    je .escape
    cmp al, FESC
    mov ah, TFESC
    jne .plain
.escape:
    mov dl, FESC
    push ax
    call send
    pop ax
    mov dl, ah
.plain:
    call send
    cmp si, di
    jb .next
    mov dl, FEND
    jmp send

send_tcp:                   ; the same as one piece
    mov [send_end], di
    mov di, packed
    mov al, FEND
    stosb
    xor al, al
    stosb
.next:
    lodsb
    cmp al, FEND
    mov ah, TFEND
    je .escape
    cmp al, FESC
    mov ah, TFESC
    jne .plain
.escape:
    mov al, FESC
    stosb
    mov al, ah
.plain:
    stosb
    cmp si, [send_end]
    jb .next
    mov al, FEND
    stosb
    mov [send_end], di
.wait:                      ; until what we said before has arrived
    cmp byte [tcp_state], T_OPEN
    jne .done
    cmp word [tcp_unsent], 0
    je .free
    call tcp_poll
    jmp .wait
.free:
    mov si, packed
    mov cx, [send_end]
    sub cx, si
    jmp tcp_send
.done:
    ret

checksum16:                 ; of CX bytes at SI: DX = CRC-16/CCITT
    mov dx, 0FFFFh
.byte:
    lodsb
    xor dh, al
    mov ah, 8
.bit:
    shl dx, 1
    jnc .zero
    xor dx, 1021h
.zero:
    dec ah
    jnz .bit
    loop .byte
    ret

next_byte:                  ; from the port or the network in AL, or carry
    cmp byte [on_network], 0
    jne .network
    jmp receive
.network:
    push bx
    mov bx, [ring_first]
    cmp bx, [ring_last]
    jne .some
    pop bx
    push bx
    push cx
    push dx
    push si
    push di
    call tcp_poll
    pop di
    pop si
    pop dx
    pop cx
    mov bx, [ring_first]
    cmp bx, [ring_last]
    jne .some
    pop bx
    stc
    ret
.some:
    mov al, [ring+bx]
    inc bx
    and bx, RING_SIZE-1
    mov [ring_first], bx
    pop bx
    clc
    ret

RING_SIZE   equ 4096        ; more than the archive ever has on its way

tcp_data:                   ; CX bytes at SI
    mov bx, [ring_last]
.next:
    lodsb
    mov [ring+bx], al
    inc bx
    and bx, RING_SIZE-1
    loop .next
    mov [ring_last], bx
    ret

pump:                       ; keeps a connection alive without looking at what comes
    cmp byte [on_network], 0
    je .done
    call tcp_poll
.done:
    ret

; Waits for a good frame of our session: AL = its type, [length] without CRC.
; Carry when none came: AL = 0 after the time that set_timer was given, 1 when Esc was pressed or the line is gone.
wait_frame:
.next:
    call next_byte
    jc .idle
    call take_byte
    jc .next
    ret
.idle:
    call stop_key
    jc .stop
    call line_is_there
    jc .stop
    call clock
    sub ax, [timer_start]
    cmp ax, [timer]
    jae .timeout
    jmp .next
.stop:
    mov al, 1
    stc
    ret
.timeout:
    xor al, al
    stc
    ret

take_byte:                  ; AL. No carry when a frame is complete, AL = its type then
    cmp al, FEND
    je .end
    cmp byte [escaped], 0
    jne .unescape
    cmp al, FESC
    jne .store
    mov byte [escaped], 1
    stc
    ret
.unescape:
    mov byte [escaped], 0
    cmp al, TFEND
    jne .not_fend
    mov al, FEND
    jmp .store
.not_fend:
    cmp al, TFESC
    jne .store
    mov al, FESC
.store:
    mov di, [filled]
    cmp di, FRAME_SIZE+1
    jae .no
    mov [frame-1+di], al
    inc word [filled]
.no:
    stc
    ret
.end:
    mov byte [escaped], 0
    mov cx, [filled]
    mov word [filled], 0
    sub cx, 1+DATA+2
    jb .no
    cmp byte [frame-1], 0
    jne .no
    add cx, 5
    mov si, frame+HEADER
    call checksum16
    cmp dx, [si]
    jne .no
    sub si, frame
    mov [length], si
    mov ax, [frame+SESSION]
    cmp ax, [session]
    jne .no
    mov al, [frame+TYPE]
    cmp al, 'A'             ; our own on the radio
    je .no
    clc
    ret

line_is_there:              ; carry when a call or a connection has ended
    cmp byte [on_network], 0
    je .port
    cmp byte [tcp_state], T_OPEN
    jne .gone
    cmp byte [tcp_ended], 0
    jne .gone
.there:
    clc
    ret
.port:
    cmp byte [needs_carrier], 0
    je .there
    mov dx, [base]
    add dx, 6
    in al, dx
    test al, 80h
    jnz .there
.gone:
    stc
    ret

set_timer:                  ; AX = clock ticks
    mov [timer], ax
    call clock
    mov [timer_start], ax
    ret

clock:                      ; AX = clock ticks
    push ds
    mov ax, 40h
    mov ds, ax
    mov ax, [6Ch]
    pop ds
    ret

; ---- Where the archive is ----

find_archive:               ; opens the way to it. Carry: DX = message
    mov byte [on_network], 0
    mov byte [needs_carrier], 0
    push ds                 ; ARCHIVE= in the environment
    mov ds, [2Ch]
    xor si, si
.variable:
    cmp byte [si], 0
    je .none
    mov di, text_archive
    mov cx, 8
    push si
    repe cmpsb
    pop bx
    je .found
    mov si, bx
.skip:
    lodsb
    test al, al
    jnz .skip
    jmp .variable
.found:
    mov di, place
    mov cx, 60
.copy:
    lodsb
    stosb
    test al, al
    loopnz .copy
    mov byte [es:di-1], 0
.none:
    pop ds
    mov si, place
    lodsw
    and ax, 0DFDFh
    cmp ax, 'CO'
    jne .address
    lodsb
    and al, 0DFh
    cmp al, 'M'
    jne .address
    lodsb
    sub al, '1'
    cmp al, 4
    jae .address
    cmp byte [si], 0
    jne .address
    mov bl, al
    jmp .port
.address:
    call tcp_start
    jnc .network
    cmp byte [place], 0
    jne .failed
    xor bl, bl
.port:
    call find_port
    mov dx, msg_no_port
    jc .failed
    call open_port
    mov dx, [base]          ; a modem in a call has a carrier that it can lose
    add dx, 6
    in al, dx
    and al, 80h
    mov [needs_carrier], al
    mov si, msg_modem
.wake:
    lodsb
    test al, al
    jz .good
    mov dl, al
    call send
    jmp .wake
.good:
    clc
    ret
.network:
    mov byte [on_network], 1
    xor ax, ax
    mov [ring_first], ax
    mov [ring_last], ax
    mov si, place
    cmp byte [si], 0
    jne .named
    mov si, usual_place
.named:
    call read_host
    jc .half
    mov word [remote_port], REPO_PORT
    call tcp_open
    jnc .done
.half:
    push dx
    call tcp_stop
    pop dx
    mov byte [on_network], 0
    call print
    mov dx, msg_line
.failed:
    stc
.done:
    ret

hang_up:
    cmp byte [on_network], 0
    je .port
    mov ax, 2*SECOND        ; our last word should arrive
    call set_timer
.wait:
    cmp word [tcp_unsent], 0
    je .sent
    call tcp_poll
    call clock
    sub ax, [timer_start]
    cmp ax, [timer]
    jb .wait
.sent:
    call tcp_abort
    call tcp_stop
    mov byte [on_network], 0
    ret
.port:
    mov dl, FEND            ; a radio modem goes back to commands
    call send
    mov dl, 0FFh
    call send
    mov dl, FEND
    call send
    mov dx, [base]
    add dx, 5
.empty:
    in al, dx
    test al, 40h
    jz .empty
    jmp close_port

; ---- People ----

read_line:                  ; to `typed`. Carry after Esc
    mov word [typed_size], 0
.next:
    call key
    jnz .key
    call next_byte          ; questions that come again meanwhile are not for us
    jnc .next
    call line_is_there
    jc .stop
    call rest
    jmp .next
.stop:
    stc
    ret
.key:
    cmp al, 27
    je .stop
    mov bx, [typed_size]
    cmp al, 13
    je .enter
    cmp al, 8
    je .back
    cmp al, ' '
    jb .next
    cmp bx, 78
    jae .next
    mov [typed+bx], al
    inc word [typed_size]
    call put
    jmp .next
.back:
    test bx, bx
    jz .next
    dec word [typed_size]
    call put
    mov al, ' '
    call put
    mov al, 8
    call put
    jmp .next
.enter:
    call put
    mov al, 10
    call put
    mov word [filled], 0
    mov byte [escaped], 0
    clc
    ret

show_text:                  ; CX bytes at SI
    jcxz .done
%ifdef WINDOW
    cmp byte [listing], 0
    jne list_text
%endif
.next:
    lodsb
    call put
    loop .next
.done:
    ret

print:                      ; DX, up to a $
    push ax
    push si
    mov si, dx
.next:
    lodsb
    cmp al, '$'
    je .done
    call put
    jmp .next
.done:
    pop si
    pop ax
    ret

%ifdef WINDOW
%include "repowin.inc"
%else
put:                        ; AL
    push ax
    push dx
    mov dl, al
    mov ah, 2
    int 21h
    pop dx
    pop ax
    ret

key:                        ; AL = key, or ZF
    mov ah, 1
    int 16h
    jz .done
    xor ah, ah
    int 16h
    or ah, 1                ; no ZF
.done:
    ret

rest:
    hlt
    ret

stop_key:                   ; carry after Esc. What people type ahead stays for DOS
tcp_idle:
    push bx
    push ds
    mov ax, 40h
    mov ds, ax
    mov bx, [1Ch]           ; behind the last key
    cmp bx, [1Ah]
    je .no
    cmp bx, 1Eh
    jne .there
    mov bx, 3Eh
.there:
    cmp byte [bx-2], 27
    jne .no
    mov ax, [1Ah]
    mov [1Ch], ax
    pop ds
    pop bx
    stc
    ret
.no:
    pop ds
    pop bx
    call rest
    clc
    ret
%endif

section .bss
bss_start:
section .text
%define NO_SERVER_TEXT "No ender archive answers there."
%include "tcp.inc"
%include "serial.inc"
%include "settings.inc"
%include "repodir.inc"

ax25_header db 'T'<<1, 'C'<<1, 'F'<<1, 'I'<<1, 'L'<<1, 'E'<<1, 0E0h
            db 'N'<<1, 'O'<<1, 'C'<<1, 'A'<<1, 'L'<<1, 'L'<<1, 61h, 03h, 0F0h
msg_modem   db FEND, 3, 'KISS ON', 13, 'RESTART', 13, 0
text_archive db 'ARCHIVE='
usual_place db '250', 0
settings_name db 'REPO.CFG', 0
fresh_name  db 'REPO.$$$', 0
all_files   db '*.*', 0
%ifdef WINDOW
msg_install db 'Go to DOS for it: CD to that folder and type INSTALL.', 13, 10, '$'
%else
cmd_install db 'INSTALL', 0
%endif
msg_no_port db 'This computer has no such port.', 13, 10, '$'
msg_nobody  db 'No ender archive answers. It should be at COM1, or on the network at number 250.', 13, 10
            db 'If it is somewhere else, say where: SET ARCHIVE=COM2 or SET ARCHIVE=2.250', 13, 10, '$'
msg_lost    db 'The archive is gone.', 13, 10, '$'
msg_line    db 13, 10, '$'

section .bss
command     resb 122
command_size resw 1
place       resb 62
on_network  resb 1
needs_carrier resb 1
tries       resb 1
ends        resb 1
result      resb 1
escaped     resb 1
session     resw 1
last_number resw 1
asked       resw 1
wanted      resw 1
filled      resw 1
length      resw 1
timer       resw 1
timer_start resw 1
crc         resd 1
typed       resb 80
typed_size  resw 1
transfer_area resb 44
settings_path resb 100
output_end  resw 1
send_end    resw 1
ring_first  resw 1
ring_last   resw 1
table       resd 256
            resb 1          ; KISS command
frame       resb FRAME_SIZE+2
output      resb FRAME_SIZE+2
packed      resb 2*FRAME_SIZE+4
ring        resb RING_SIZE
            resb 700
stack_top:
section .text
