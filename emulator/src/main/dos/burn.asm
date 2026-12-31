; BURN: sends a game for the 8-bit console to the chip programmer at a printer port, or reads a chip.
; Usage: BURN GAME [copies]     writes chips with GAME.NES
;        BURN /R GAME           reads the written chip into GAME.NES
;        BURN /S                stops
; TRY is the same program, assembled with -dTRY: it sends the game to a developer cartridge, where it starts at once.
; How the device talks: ChipLink.java.
; Build with emulator/tools/build_dos.sh.

cpu 8086
org 100h

%ifdef TRY
KIND equ 2
%else
KIND equ 1
%endif
READY equ 0Ch                   ; the control lines at rest: not INIT, and SELECT IN
BLOCK equ 4096

start:
    cld
    mov si, 81h
    call skip
%ifndef TRY
    cmp al, '/'
    jne .file
    mov ax, [si+1]
    and al, 0DFh
    add si, 2
    cmp al, 'R'
    je .read
    cmp al, 'S'
    jne usage
    mov byte [action], 'X'
    jmp .device
.read:
    mov byte [action], 'R'
    call skip
.file:
%endif
    call file_name
    jc usage
%ifndef TRY
    call number
    jc usage
%endif
.device:
    call find
    jc .none
    mov al, [action]
    cmp al, 'W'
    je send_file
%ifndef TRY
    cmp al, 'R'
    je read_chip
    call command
    call answer
    mov dx, msg_stopped
    jmp good
%endif
.none:
    mov dx, msg_none
    jmp fail

usage:
    mov dx, msg_usage
fail:
    call print
    mov ax, 4C01h
    int 21h
good:
    call print
    mov ax, 4C00h
    int 21h

print:
    mov ah, 9
    int 21h
    ret

skip:                           ; to the next character that is no space, which comes in AL
    lodsb
    cmp al, ' '
    je skip
    cmp al, 9
    je skip
    dec si
    ret

file_name:                      ; copies the name at SI, with .NES if it has no ending. Carry if there is none.
    call skip
    cmp al, 13
    je .bad
    mov di, path
    mov bx, di                  ; where the name without folders begins
    xor dx, dx                  ; its dot
.letter:
    lodsb
    cmp al, ' '
    jbe .end
    cmp al, 'a'
    jb .capital
    cmp al, 'z'
    ja .capital
    sub al, 32
.capital:
    cmp di, path + 70
    jae .bad
    stosb
    cmp al, '.'
    jne .folder
    lea dx, [di-1]
.folder:
    cmp al, '\'
    je .new
    cmp al, ':'
    jne .letter
.new:
    mov bx, di
    xor dx, dx
    jmp .letter
.end:
    dec si
    test dx, dx
    jnz .dotted
    mov dx, di
    mov ax, '.N'
    stosw
    mov ax, 'ES'
    stosw
.dotted:
    mov byte [di], 0
    push si
    mov si, bx
    mov di, title
    mov cx, dx
    sub cx, bx
    cmp cx, 8
    jbe .title
    mov cx, 8
.title:
    rep movsb
    pop si
    clc
    ret
.bad:
    stc
    ret

%ifndef TRY
number:                         ; the copies, 1 if nothing is said
    call skip
    cmp al, 13
    je .done
    xor bx, bx
.digit:
    lodsb
    cmp al, ' '
    jbe .end
    sub al, '0'
    cmp al, 9
    ja .bad
    mov cl, al
    mov al, 10
    mul bl
    test ah, ah
    jnz .bad
    add al, cl
    jc .bad
    mov bl, al
    jmp .digit
.end:
    test bl, bl
    jz .bad
    cmp byte [action], 'W'
    jne .bad
    mov [copies], bl
.done:
    clc
    ret
.bad:
    stc
    ret
%endif

; ---- The device ----

find:                           ; looks at every printer port; carry if it is at none
    mov bp, 408h
.port:
    xor ax, ax
    mov es, ax
    mov dx, [es:bp]
    push ds
    pop es
    test dx, dx
    jz .next
    mov [port], dx
    inc dx
    in al, dx                   ; no printer is like this, and it must not get what is not for it
    and al, 0F8h
    test al, 8                  ; an old answer still waits
    jnz .clear
    cmp al, 0A0h
    jne .next
.clear:
    mov dx, [port]
    inc dx
    in al, dx
    mov ah, al
    in al, dx
    cmp ah, 0DFh                ; a printer that is ready
    je .next
    mov dx, [port]
    add dx, 2
    mov al, READY & ~4          ; forget everything
    out dx, al
    mov al, READY
    out dx, al
    dec dx
    in al, dx
    and al, 0F8h
    cmp al, 0A0h
    jne .next
    mov al, 'I'
    call command
    call answer
    jc .next
    cmp al, 'G'
    jne .next
    call answer
    jc .next
    cmp al, KIND
    je .found
.next:
    add bp, 2
    cmp bp, 40Eh
    jb .port
    stc
    ret
.found:
    clc
    ret

command:                        ; sends "TC" and AL
    push ax
    mov al, 'T'
    call send
    mov al, 'C'
    call send
    pop ax

send:                           ; AL
    push dx
    mov dx, [port]
    out dx, al
    add dx, 2
    mov al, READY | 1
    out dx, al
    mov al, READY
    out dx, al
    pop dx
    ret

answer:                         ; the next byte of the answer in AL, or carry
    push cx
    push dx
    mov dx, [port]
    inc dx
    in al, dx
    test al, 8
    jz .none
    mov ah, al
    inc dx
    mov al, READY | 2
    out dx, al
    mov al, READY
    out dx, al
    dec dx
    in al, dx
    and al, 0F0h
    mov cl, 4
    shr ah, cl
    or ah, al
    inc dx
    mov al, READY | 2
    out dx, al
    mov al, READY
    out dx, al
    mov al, ah
    clc
    jmp .done
.none:
    stc
.done:
    pop dx
    pop cx
    ret

; ---- Writing ----

send_file:
    mov ax, 3D00h
    mov dx, path
    int 21h
    mov dx, msg_no_file
    jc fail
    mov [file], ax
    mov bx, ax
    mov ax, 4202h
    xor cx, cx
    xor dx, dx
    int 21h
    mov [size], ax
    mov [size+2], dx
    mov ax, 4200h
    xor cx, cx
    xor dx, dx
    int 21h
    mov al, 'W'
    call command
    mov si, size
    mov cx, 4 + 8
.head:
    lodsb
    call send
    loop .head
    call answer                 ; only when it does not want such a size
    jnc verdict
    mov dx, msg_sending
    call print
.block:
    mov ah, 3Fh
    mov bx, [file]
    mov cx, BLOCK
    mov dx, buffer
    int 21h
    mov dx, msg_disk
    jc fail
    mov cx, ax
    jcxz .sum
    mov si, buffer
    mov bx, [sum]
    mov dx, [port]
.byte:
    lodsb
    add bl, al
    adc bh, 0
    out dx, al
    add dx, 2
    mov al, READY | 1
    out dx, al
    mov al, READY
    out dx, al
    sub dx, 2
    loop .byte
    mov [sum], bx
    mov dl, '.'
    mov ah, 2
    int 21h
    jmp .block
.sum:
    mov al, [sum]
    call send
    mov al, [sum+1]
    call send
    mov dx, msg_line
    call print
    call answer
    mov dx, msg_lost
    jc fail

verdict:                        ; AL = the answer to a file
    mov dx, msg_lost
    cmp al, 1
    je fail
    mov dx, msg_large
    cmp al, 2
    je fail
    mov dx, msg_refused
    cmp al, 3
    je fail
    mov dx, msg_forbidden
    test al, al
    jnz fail
%ifdef TRY
    mov dx, msg_runs
    jmp good
%else
    mov al, 'B'
    call command
    mov al, [copies]
    call send
    call answer

watch:                          ; until all are written, or a key is pressed
    mov cx, 4
.wait:
    push cx
    xor ah, ah
    int 1Ah
    mov bx, dx
.tick:
    mov ah, 1
    int 16h
    jnz .key
    xor ah, ah
    int 1Ah
    cmp dx, bx
    je .tick
    pop cx
    loop .wait
    mov al, 'S'
    call command
    mov di, state
    mov cx, 5
.state:
    call answer
    mov dx, msg_lost
    jc fail
    stosb
    loop .state
    mov dx, msg_written
    call print
    mov al, [state+3]
    call decimal
    mov dx, msg_of
    call print
    mov al, [copies]
    call decimal
    mov dx, msg_blank
    cmp byte [state+4], 1
    je .problem
    mov dx, msg_full
    cmp byte [state+4], 2
    je .problem
    mov dx, msg_fine
.problem:
    call print
    mov al, [state+3]
    cmp al, [copies]
    jb watch
    mov dx, msg_done
    jmp good
.key:
    pop cx
    xor ah, ah
    int 16h
    mov dx, msg_leave
    jmp good

decimal:                        ; prints AL
    xor ah, ah
    mov bl, 10
    div bl
    push ax
    test al, al
    jz .last
    call decimal
.last:
    pop ax
    mov dl, ah
    add dl, '0'
    mov ah, 2
    int 21h
    ret

; ---- Reading ----

read_chip:
    mov al, 'R'
    call command
    mov di, size
    mov cx, 4
.size:
    call answer
    mov dx, msg_lost
    jc fail
    stosb
    loop .size
    mov ax, [size]
    or ax, [size+2]
    mov dx, msg_no_chip
    jz fail
    mov ah, 5Bh                 ; never over another file
    xor cx, cx
    mov dx, path
    int 21h
    mov dx, msg_exists
    jc fail
    mov [file], ax
.block:
    mov cx, BLOCK
    cmp word [size+2], 0
    jne .piece
    cmp [size], cx
    jae .piece
    mov cx, [size]
.piece:
    jcxz .sum
    sub [size], cx
    sbb word [size+2], 0
    push cx
    mov di, buffer
.byte:
    call answer
    jc .lost
    stosb
    xor ah, ah
    add [sum], ax
    loop .byte
    pop cx
    mov ah, 40h
    mov bx, [file]
    mov dx, buffer
    int 21h
    mov dx, msg_disk
    jc fail
    cmp ax, cx
    jne fail
    jmp .block
.lost:
    pop cx
    mov dx, msg_lost
    jmp fail
.sum:
    mov ah, 3Eh
    mov bx, [file]
    int 21h
    call answer
    mov bl, al
    call answer
    mov bh, al
    cmp bx, [sum]
    mov dx, msg_lost
    jne fail
    mov dx, msg_read
    jmp good
%endif

action      db 'W'
copies      db 1
size        dd 0                ; sent together with the title
title       db '        '
sum         dw 0
msg_line    db 13, 10, '$'
msg_sending db 'Sending $'
msg_no_file db 'There is no such file.', 13, 10, '$'
msg_disk    db 13, 10, 'The disk makes trouble.', 13, 10, '$'
msg_lost    db 13, 10, 'The connection was lost. Try again.', 13, 10, '$'
msg_large   db 'The game is too large: 128 KB fit on a chip.', 13, 10, '$'
msg_refused db 'The console does not understand this file.', 13, 10, '$'
msg_forbidden db 'The owner of this server has switched writing off.', 13, 10, '$'
%ifdef TRY
msg_none    db 'No developer cartridge at LPT1 to LPT3. Put it into the console', 13, 10
            db 'and connect it with the LPT cable.', 13, 10, '$'
msg_runs    db 'The game is on the cartridge.', 13, 10, '$'
msg_usage   db 'TRY GAME   starts GAME.NES on a developer cartridge', 13, 10, '$'
%else
msg_none    db 'No chip programmer at LPT1 to LPT3. Is it connected and switched on?', 13, 10, '$'
msg_written db 13, 'Written: $'
msg_of      db ' of $'
msg_blank   db '. Put in blank chips   $'
msg_full    db '. Take out the chips   $'
msg_fine    db '. Any key leaves       $'
msg_done    db 13, 10, 'Done.', 13, 10, '$'
msg_leave   db 13, 10, 'The programmer goes on alone. BURN /S stops it.', 13, 10, '$'
msg_stopped db 'Stopped.', 13, 10, '$'
msg_no_chip db 'There is no written chip in the programmer.', 13, 10, '$'
msg_exists  db 'There is a file with this name, or the disk is full.', 13, 10, '$'
msg_read    db 'The chip is in the file.', 13, 10, '$'
msg_usage   db 'BURN GAME [copies]   writes GAME.NES on chips, up to 255', 13, 10
            db 'BURN /R GAME         reads a written chip into GAME.NES', 13, 10
            db 'BURN /S              stops', 13, 10, '$'
%endif

section .bss
port        resw 1
file        resw 1
state       resb 5
path        resb 80
buffer      resb BLOCK
