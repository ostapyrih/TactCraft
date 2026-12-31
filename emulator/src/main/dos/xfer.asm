; XFER: copies a file to another computer through a serial port, over a null modem cable or a radio modem.
; Usage: XFER SEND file [port 1-4] [/C] [/N]
;        XFER GET [where] [port 1-4] [/C] [/N]
; WHERE is a drive, a directory or a new name for the file. Without it the file keeps its name and goes to the
; current directory.
; /C stops when a telephone modem loses the carrier it had. /N is for programs that nobody watches: it waits for the other
; computer two minutes and never replaces a file.
; Esc stops it. Build with emulator/tools/build_dos.sh.
;
; Everything travels in KISS frames, as a packet radio modem expects them. A cable carries the same frames from one
; program to the other. Each frame holds an AX.25 header and then
;     type (1), session (2), number (2), data, CRC (2)
; The sender sends up to eight blocks and asks what has arrived. Only missing blocks are sent again.
;     H  hello      number 0       data: size (4), name (13), and perhaps how many files follow (1)
;     D  data       number = block data: 128 bytes, fewer in the last block
;     P  poll       number = count of this question
;     A  answer     number = first missing block   data: bits of the eight blocks from there, count from the poll
;     E  end, all arrived          X  given up

cpu 8086
org 100h

BLOCK       equ 128
WINDOW      equ 8
HEADER      equ 16          ; AX.25
TYPE        equ HEADER
SESSION     equ HEADER+1
NUMBER      equ HEADER+3
DATA        equ HEADER+5
FRAME_SIZE  equ DATA+BLOCK+2
SECOND      equ 18          ; BIOS clock ticks
FEND        equ 0C0h
FESC        equ 0DBh
TFEND       equ 0DCh
TFESC       equ 0DDh

; BBS with several lines runs this inside itself, without DOS, so that the others go on. Then there is something else
; in our PSP where DOS has INT 21h:
HOST_MARK    equ 50h        ; HOST_IS
HOST_RECEIVE equ 52h        ; far routines: as `receive`,
HOST_SHARE   equ 56h        ;     let others work,
HOST_REST    equ 5Ah        ;     let them until something happens,
HOST_QUIT    equ 5Eh        ;     and the way out, with 0 in AL when all went well
HOST_BASE    equ 62h        ; the port, open already
HOST_IS      equ 'HB'
%define HOSTED
%define SHARES

start:
    cld
    mov si, 81h
    call skip_spaces
    or al, 20h
    cmp al, 's'
    je .send
    cmp al, 'g'
    je .get
    cmp al, 'r'             ; receive
    je .get
    jmp usage

.send:
    call skip_word
    call skip_spaces
    cmp al, 13
    je usage
    call read_path
    call start_port
    mov dx, path
    mov ax, 3D00h
    int 21h
    jnc .opened
    mov dx, msg_no_file
    jmp fail
.opened:
    mov [file], ax
    jmp send_file
.get:
    call skip_word
    call skip_spaces
    cmp al, 13
    je .here
    cmp al, '/'             ; a switch
    je .here
    cmp byte [si+1], ' '    ; a single digit is a port
    ja .where
    cmp al, '1'
    jb .where
    cmp al, '4'
    jbe .here
.where:
    call read_path
    push si
    call find_directory
    pop si
.here:
    call start_port
    jmp get_file

usage:
    mov dx, msg_usage
    jmp fail

skip_spaces:                ; AL = the first other character, SI at it
    lodsb
    cmp al, ' '
    je skip_spaces
    cmp al, 9
    je skip_spaces
    dec si
    ret

read_path:                  ; the word at SI goes to `path`
    mov di, path
.next:
    lodsb
    cmp al, ' '
    jbe .end
    stosb
    jmp .next
.end:
    dec si
    mov byte [di], 0
    ret

find_directory:             ; `path` ends with a separator after this if it is a directory. DI = its end.
    mov al, [di-1]
    cmp al, ':'
    je .done                ; the current directory of a drive
    cmp al, '/'
    je .separator
    cmp al, '\'
    jne .ask
.separator:
    dec di                  ; DOS wants the name alone, but the root has none
    cmp di, path
    je .root
    cmp byte [di-1], ':'
    je .root
    mov byte [di], 0
    call .attributes
    jc .missing
    test cl, 10h
    jz .missing
.root:
    mov byte [di], '\'
    inc di
    mov byte [di], 0
.done:
    ret
.ask:
    call .attributes
    jc .new
    test cl, 10h
    jnz .root
    ret                     ; a file, which will be replaced if the user agrees
.new:
    cmp ax, 2               ; no such file yet, but its directory is there
    je .done
.missing:
    mov dx, msg_no_place
    jmp fail
.attributes:
    mov dx, path
    mov ax, 4300h
    int 21h
    ret

skip_word:
    lodsb
    cmp al, ' '
    ja skip_word
    dec si
    ret

start_port:                 ; the port number at SI, if any
    call skip_spaces
    mov bl, 0
    cmp al, 13
    je .chosen
    cmp al, '/'
    je .chosen
    inc si
    sub al, '1'
    cmp al, 4
    jb .number
    jmp usage
.number:
    mov bl, al
.chosen:
    call skip_spaces
    cmp al, 13
    je .switches_done
    inc si
    cmp al, '/'
    je .chosen
    or al, 20h
    cmp al, 'c'
    jne .not_carrier
    mov byte [needs_carrier], 1
    jmp .chosen
.not_carrier:
    cmp al, 'n'
    je .unattended
    jmp usage
.unattended:
    mov byte [unattended], 1
    jmp .chosen
.switches_done:
    mov ax, [HOST_BASE]
    mov [base], ax
    cmp word [HOST_MARK], HOST_IS
    je .found
    call find_port
    jnc .found
    mov dx, msg_no_port
    jmp fail
.found:
    cmp byte [unattended], 0
    jne .chosen_all
    mov dx, [base]          ; COMM always asks for /C, but a radio modem has no carrier to lose
    add dx, 6
    in al, dx
    test al, 80h
    jnz .chosen_all
    mov byte [needs_carrier], 0
.chosen_all:
    ret

; ---- Sending ----

send_file:
    mov bx, ax
    xor cx, cx
    xor dx, dx
    mov ax, 4202h           ; to the end, for the size
    int 21h
    mov [size], ax
    mov [size+2], dx
    call count_blocks
    jnc .size_ok
    mov dx, msg_big
    jmp fail
.size_ok:
    call hook
    xor ah, ah
    int 1Ah
    mov [session], dx

    ; The name without its directory
    mov si, path
    mov bx, si
.name:
    lodsb
    cmp al, '\'
    je .part
    cmp al, '/'
    je .part
    cmp al, ':'
    jne .not_part
.part:
    mov bx, si
.not_part:
    test al, al
    jnz .name
    mov si, bx
    mov di, name
    mov cx, 12
.copy:
    lodsb
    cmp al, 'a'
    jb .upper
    cmp al, 'z'
    ja .upper
    sub al, 20h
.upper:
    stosb
    test al, al
    loopnz .copy
    mov byte [di], 0

    mov dx, msg_waiting
    call print
.hello:
    mov al, 'H'
    xor bx, bx
    call begin
    mov si, size
    movsw
    movsw
    mov si, name
    mov cx, 13
    rep movsb
    call finish
    mov ax, 6*SECOND
    call set_timer
.hello_wait:
    call wait_frame
    jnc .hello_frame
    test al, al
    jnz .hello_stopped
    cmp byte [unattended], 0
    je .hello_again
    inc byte [hellos]
    cmp byte [hellos], 20
    jae .hello_stopped
.hello_again:
    jmp .hello              ; nobody there yet
.hello_stopped:
    jmp stopped
.hello_frame:
    cmp al, 'X'
    jne .no_refusal
    jmp refused
.no_refusal:
    cmp al, 'A'
    jne .hello_wait
    mov dx, msg_sending
    mov si, name
    call print_named
    mov word [patience], 20*SECOND
    call read_answer

.burst:
    call show_progress
    mov ax, [first]
    cmp ax, [blocks]
    jae .all_sent
    call clock
    mov [burst_start], ax
    xor cx, cx              ; offset in the window
.block:
    mov ax, [first]
    add ax, cx
    cmp ax, [blocks]
    jae .poll
    mov dl, 1
    shl dl, cl
    test [have], dl
    jnz .next
    push cx
    call send_block
    pop cx
.next:
    inc cx
    cmp cx, WINDOW
    jb .block
.poll:
    mov byte [tries], 10
.ask:
    inc byte [question]
    jnz .question_ok
    inc byte [question]     ; zero answers a hello
.question_ok:
    mov al, 'P'
    mov bl, [question]
    xor bh, bh
    call begin
    call finish
    mov ax, [patience]
    call set_timer
.answer_wait:
    call wait_frame
    jnc .answer
    test al, al
    jnz .stopped
    dec byte [tries]
    jnz .ask
    mov dx, msg_lost
    jmp give_up
.stopped:
    jmp stopped
.answer:
    cmp al, 'X'
    jne .not_refused
    jmp refused
.not_refused:
    cmp al, 'A'
    jne .answer_wait
    mov al, [frame+DATA+1]
    cmp al, [question]
    jne .answer_wait
    call read_answer
    call clock
    sub ax, [burst_start]
    shl ax, 1
    add ax, 2*SECOND
    cmp ax, 60*SECOND
    jbe .patience_ok
    mov ax, 60*SECOND
.patience_ok:
    mov [patience], ax
    jmp .burst

.all_sent:
    mov al, 'E'
    call send_short
    mov al, 'E'
    call send_short
    mov dx, msg_done
    jmp success

read_answer:
    mov ax, [frame+NUMBER]
    cmp ax, [first]
    jb .old
    mov [first], ax
    mov al, [frame+DATA]
    mov [have], al
.old:
    ret

send_block:                 ; AX = block
    push ax
    mov dx, BLOCK
    mul dx
    mov cx, dx
    mov dx, ax
    mov bx, [file]
    mov ax, 4200h
    int 21h
    pop bx
    mov al, 'D'
    call begin
    mov dx, di
    mov cx, BLOCK
    push bx
    mov bx, [file]
    mov ah, 3Fh
    int 21h
    pop bx
    jc .failed
    add di, ax
    jmp finish
.failed:
    mov dx, msg_disk
    jmp give_up

; ---- Receiving ----

get_file:
    call hook
    mov dx, msg_ready
    call print
.listen:
    mov byte [any_session], 1
    mov ax, 60*SECOND
    call set_timer
    call wait_frame
    jnc .heard
    test al, al
    jnz .listen_stopped
    cmp byte [unattended], 0
    je .listen
    inc byte [hellos]
    cmp byte [hellos], 2
    jb .listen
.listen_stopped:
    jmp stopped
.heard:
    cmp al, 'H'
    jne .listen
    mov ax, [frame+SESSION]
    mov [session], ax
    mov byte [any_session], 0
    xor al, al
    cmp word [length], DATA+17
    jbe .last
    mov al, [frame+DATA+17]
.last:
    mov [more], al
    mov si, frame+DATA
    mov di, size
    movsw
    movsw
    mov cx, 12
.name:
    lodsb                   ; nothing that would lead to another directory or a device
    cmp al, 0
    je .name_end
    cmp al, ' '
    jbe .listen
    cmp al, ':'
    je .listen
    cmp al, '\'
    je .listen
    cmp al, '/'
    je .listen
    stosb
    loop .name
.name_end:
    mov byte [di], 0
    cmp byte [name], 0
    je .listen
    call count_blocks
    jc .listen

    mov si, path            ; where it goes: the directory and its name, or the name that was asked for
    mov di, target
    mov al, '\'
.place:
    mov ah, al
    lodsb
    stosb
    test al, al
    jnz .place
    cmp ah, '\'
    je .add_name
    cmp ah, ':'
    jne .placed
.add_name:
    dec di
    mov si, name
.add:
    lodsb
    stosb
    test al, al
    jnz .add
.placed:
    mov dx, target
    mov ax, 3D00h
    int 21h
    jc .create
    mov bx, ax
    mov ah, 3Eh
    int 21h
    mov dx, msg_taken
    cmp byte [unattended], 0
    je .ask_person
    jmp give_up
.ask_person:
    mov dx, target
    call print_zero
    mov dx, msg_exists
    call print
    xor ah, ah
    int 16h
    push ax
    mov dx, msg_line
    call print
    pop ax
    or al, 20h
    cmp al, 'y'
    je .create
    mov dx, msg_stopped
    jmp give_up
.create:
    mov dx, target
    xor cx, cx
    mov ah, 3Ch
    int 21h
    jnc .created
.disk:
    mov dx, msg_disk
    jmp give_up
.created:
    mov [file], ax
    mov byte [unfinished], 1
    mov dx, msg_getting
    mov si, target
    call print_named
    xor al, al
    call answer

.next:
    mov ax, [first]
    cmp ax, [blocks]
    jb .wait
    cmp byte [unfinished], 0
    je .wait
    mov byte [unfinished], 0
    mov bx, [file]
    mov ah, 3Eh
    int 21h
    jc .disk
    call show_progress
.wait:
    mov ax, 180*SECOND
    cmp byte [unfinished], 0
    jne .timer
    mov ax, 65*SECOND       ; the last answer may be lost, so stay for another question
    cmp byte [more], 0
    je .timer
    mov ax, 30*SECOND
.timer:
    call set_timer
    call wait_frame
    jnc .frame
    cmp byte [unfinished], 0
    je .complete            ; whatever the sender thinks, everything is here
    test al, al
    jz .silent
    jmp stopped
.silent:
    mov dx, msg_lost
    jmp give_up
.frame:
    cmp al, 'D'
    je .data
    cmp al, 'P'
    je .poll
    cmp al, 'H'
    je .hello
    cmp al, 'X'
    je .refused
    cmp al, 'E'
    jne .wait
    cmp byte [unfinished], 0
    jne .wait
.complete:
    xor ax, ax
    cmp [more], al
    je .all_here
    mov [first], ax
    mov [have], al
    mov [hellos], al
    mov dx, msg_line
    call print
    jmp .listen
.all_here:
    mov dx, msg_done
    jmp success
.refused:
    cmp byte [unfinished], 0
    je .complete
    jmp refused
.hello:
    xor al, al
    call answer
    jmp .wait
.poll:
    call show_progress
    mov al, [frame+NUMBER]
    call answer
    jmp .wait

.data:
    mov ax, [frame+NUMBER]
    cmp ax, [blocks]
    jae .wait
    sub ax, [first]
    cmp ax, WINDOW          ; blocks from before wrap around to big numbers
    jae .wait
    mov cl, al
    mov ax, [frame+NUMBER]
    call block_length
    add ax, DATA
    cmp ax, [length]
    jne .wait
    mov dl, 1
    shl dl, cl
    or [have], dl
    mov ax, [frame+NUMBER]
    call window_address
    mov di, ax
    mov si, frame+DATA
    mov cx, BLOCK/2
    rep movsw
.write:
    test byte [have], 1
    jz .written
    mov ax, [first]
    call block_length
    mov cx, ax
    mov ax, [first]
    call window_address
    mov dx, ax
    mov bx, [file]
    mov ah, 40h
    int 21h
    jc .full
    cmp ax, cx
    jne .full
    inc word [first]
    shr byte [have], 1
    jmp .write
.written:
    jmp .next
.full:
    mov dx, msg_disk
    jmp give_up

answer:                     ; AL = question
    push ax
    mov al, 'A'
    mov bx, [first]
    call begin
    mov al, [have]
    stosb
    pop ax
    stosb
    jmp finish

window_address:             ; AX = block, then where it is kept
    and ax, WINDOW-1
    mov ah, al
    xor al, al
    shr ax, 1               ; times 128
    add ax, window
    ret

block_length:               ; AX = block, then its length. Keeps CX.
    inc ax
    cmp ax, [blocks]
    jne .full
    mov ax, [size]
    and ax, BLOCK-1
    jnz .done
.full:
    mov ax, BLOCK
.done:
    ret

; ---- Frames ----

begin:                      ; AL = type, BX = number. DI = where data goes.
    push ax
    mov di, output
    mov si, ax25_header
    mov cx, HEADER/2
    rep movsw
    pop ax
    stosb
    mov ax, [session]
    stosw
    mov ax, bx
    stosw
    ret

send_short:                 ; AL = type
    xor bx, bx
    call begin
finish:                     ; DI = end of data
    mov cx, di
    sub cx, output+HEADER
    mov si, output+HEADER
    call checksum
    mov ax, dx
    stosw
    mov dl, FEND
    call send
    xor dl, dl
    call send
    mov si, output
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

checksum:                   ; of CX bytes at SI: DX = CRC-16/CCITT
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

; Waits for a good frame of our session: AL = its type, [length] without CRC.
; Carry when none came: AL = 0 after the time that set_timer was given, 1 when Esc was pressed.
wait_frame:
.next:
    call receive
    jc .idle
    cmp al, FEND
    je .end
    cmp byte [escaped], 0
    jne .unescape
    cmp al, FESC
    jne .store
    mov byte [escaped], 1
    jmp .next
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
    jae .next
    mov [frame-1+di], al    ; the KISS command goes before the frame
    inc word [filled]
    jmp .next
.end:
    mov byte [escaped], 0
    mov cx, [filled]
    mov word [filled], 0
    sub cx, 1+DATA+2
    jb .next
    cmp byte [frame-1], 0
    jne .next
    add cx, 5
    mov si, frame+HEADER
    call checksum
    cmp dx, [si]
    jne .next
    sub si, frame
    mov [length], si
    cmp byte [any_session], 0
    jne .ours
    mov ax, [frame+SESSION]
    cmp ax, [session]
    jne .next
.ours:
    mov al, [frame+TYPE]
    clc
    ret
.idle:
    cmp word [HOST_MARK], HOST_IS
    je .no_key
    mov ah, 1
    int 16h
    jz .no_key
    xor ah, ah
    int 16h
    cmp al, 27
    jne .no_key
    mov al, 1
    stc
    ret
.no_key:
    cmp byte [needs_carrier], 0
    je .patient
    mov dx, [base]
    add dx, 6
    in al, dx
    test al, 80h
    jnz .patient
    mov al, 1
    stc
    ret
.patient:
    call clock
    sub ax, [timer_start]
    cmp ax, [timer]
    jae .timeout
    call rest
    jmp .next
.timeout:
    xor al, al
    stc
    ret

set_timer:                  ; AX = clock ticks
    mov [timer], ax
    call clock
    mov [timer_start], ax
    ret

clock:                      ; AX = clock ticks. Read directly, so that midnight stays for DOS to notice.
    push ds
    mov ax, 40h
    mov ds, ax
    mov ax, [6Ch]
    pop ds
    ret

; ---- Beginning and end ----

count_blocks:               ; from [size]; carry when there are too many
    mov ax, [size]
    mov dx, [size+2]
    add ax, BLOCK-1
    adc dx, 0
    cmp dx, BLOCK
    cmc
    jc .done
    mov cx, BLOCK
    div cx
    mov [blocks], ax
    clc
.done:
    ret

hook:                       ; opens the port and tells a radio modem to pass frames
    cmp word [HOST_MARK], HOST_IS
    je .hosted
    mov dx, ignore          ; Ctrl+C must not leave the interrupt behind
    mov ax, 2523h
    int 21h
    mov dx, critical        ; disk errors come back as errors
    mov ax, 2524h
    int 21h
.hosted:
    call open_port
    mov si, msg_modem
.next:
    lodsb
    test al, al
    jz .done
    mov dl, al
    call send
    jmp .next
.done:
    ret

critical:
    mov al, 3
ignore:
    iret

refused:
    mov dx, msg_refused
    jmp leave_failed
stopped:
    mov dx, msg_stopped
give_up:
    push dx
    mov al, 'X'
    call send_short
    pop dx
leave_failed:
    push dx
    cmp byte [unfinished], 0
    je .kept
    mov bx, [file]
    mov ah, 3Eh
    int 21h
    mov dx, target
    mov ah, 41h
    int 21h
.kept:
    mov dx, msg_line
    call print
    call unhook
    pop dx
fail:
    call print
    mov ax, 4C01h
    jmp quit

success:
    push dx
    call unhook
    pop dx
    call print
    mov ax, 4C00h
quit:                       ; AL = result
    cmp word [HOST_MARK], HOST_IS
    jne .dos
    jmp far [HOST_QUIT]
.dos:
    int 21h

share:                      ; keeps everything
    cmp word [HOST_MARK], HOST_IS
    jne .done
    call far [HOST_SHARE]
.done:
    ret

rest:                       ; until something happens
    cmp word [HOST_MARK], HOST_IS
    je .hosted
    hlt
    ret
.hosted:
    call far [HOST_REST]
    ret

unhook:                     ; the modem goes back to commands
    mov dl, FEND
    call send
    mov dl, 0FFh
    call send
    mov dl, FEND
    call send
    mov dx, [base]
    add dx, 5
.wait:
    in al, dx               ; until the last character is out
    test al, 40h
    jz .wait
    jmp close_port

; ---- Text ----

print:                      ; the screen belongs to the host if there is one
    cmp word [HOST_MARK], HOST_IS
    je .done
    mov ah, 9
    int 21h
.done:
    ret

print_named:                ; the text at DX, the name at SI and a new line
    push si
    call print
    pop dx
    call print_zero
    mov dx, msg_line
    jmp print

print_zero:
    mov si, dx
    cmp word [HOST_MARK], HOST_IS
    je .done
.next:
    lodsb
    test al, al
    jz .done
    mov dl, al
    mov ah, 2
    int 21h
    jmp .next
.done:
    ret

show_progress:
    cmp word [HOST_MARK], HOST_IS
    je print.done
    mov dl, 13
    mov ah, 2
    int 21h
    mov ax, [first]
    mov dx, BLOCK
    mul dx
    mov cx, [first]
    cmp cx, [blocks]
    jb .part
    mov ax, [size]
    mov dx, [size+2]
.part:
    call print_number
    mov dx, msg_of
    call print
    mov ax, [size]
    mov dx, [size+2]
    call print_number
    mov dx, msg_bytes
    jmp print

print_number:               ; DX:AX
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
    pop dx
    add dl, '0'
    mov ah, 2
    int 21h
    loop .show
    ret

%include "serial.inc"

; UI frame from NOCALL to TCFILE, no layer 3
ax25_header db 'T'<<1, 'C'<<1, 'F'<<1, 'I'<<1, 'L'<<1, 'E'<<1, 0E0h
            db 'N'<<1, 'O'<<1, 'C'<<1, 'A'<<1, 'L'<<1, 'L'<<1, 61h, 03h, 0F0h
msg_modem   db FEND, 3, 'KISS ON', 13, 'RESTART', 13, 0
msg_usage   db 'Copies a file to another computer over a COM cable or a radio modem.', 13, 10
            db '  XFER SEND file [port 1-4]', 13, 10
            db '  XFER GET [where] [port 1-4]', 13, 10
            db 'WHERE is a drive, a directory or a new name, as in XFER GET C:\GAMES', 13, 10, '$'
msg_no_port db 'This computer has no such port.', 13, 10, '$'
msg_no_file db 'File not found.', 13, 10, '$'
msg_no_place db 'There is no such directory.', 13, 10, '$'
msg_big     db 'The file is too big: 8 MB at most.', 13, 10, '$'
msg_waiting db 'Waiting for XFER GET on the other computer. Esc stops.', 13, 10, '$'
msg_ready   db 'Ready to receive. Esc stops.', 13, 10, '$'
msg_sending db 'Sending $'
msg_getting db 'Receiving $'
msg_exists  db ' exists. Overwrite (Y/N)? $'
msg_taken   db 'There is a file with this name already.', 13, 10, '$'
msg_of      db ' of $'
msg_bytes   db ' bytes$'
msg_done    db 13, 10, 'Done.', 13, 10, '$'
msg_line    db 13, 10, '$'
msg_stopped db 'Stopped.', 13, 10, '$'
msg_refused db 'The other computer stopped.', 13, 10, '$'
msg_lost    db 'No answer from the other computer.', 13, 10, '$'
msg_disk    db 'Disk error, or the disk is full.', 13, 10, '$'

first       dw 0            ; block that is needed next
have        db 0            ; which of the eight from there have arrived
question    db 0
any_session db 0
more        db 0            ; files that follow this one
unfinished  db 0            ; a file that would have to be deleted
escaped     db 0
needs_carrier db 0
unattended  db 0
hellos      db 0
filled      dw 0
path        times 128 db 0

section .bss
file        resw 1
size        resw 2
name        resb 13
target      resb 142
session     resw 1
blocks      resw 1
patience    resw 1
burst_start resw 1
timer       resw 1
timer_start resw 1
length      resw 1
tries       resb 1
            resb 1          ; KISS command
frame       resb FRAME_SIZE
output      resb FRAME_SIZE
window      resb WINDOW*BLOCK
