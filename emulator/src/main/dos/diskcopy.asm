; DISKCOPY: copies a whole floppy, sector by sector. The other one must be of the same kind.
; What does not fit into the memory is copied in several parts.
; Usage: DISKCOPY        with drive A:, changing the floppies on request
;        DISKCOPY B:     from A: to B:
; Build with emulator/tools/build_dos.sh.

cpu 8086
org 100h

BIGGEST equ 18 * 512            ; the longest track

start:
    cld
    mov si, 81h
.argument:
    lodsb
    cmp al, ' '
    je .argument
    cmp al, 13
    je .parsed
    and al, 0DFh                ; upper case
    cmp al, 'B'
    jne usage
    cmp byte [si], ':'
    jne usage
    mov byte [target], 1
.parsed:
    mov ax, cs                  ; behind the 64 KB of this program
    add ax, 1000h
    mov [image], ax
    mov bx, [2]                 ; end of our memory
    sub bx, ax
    mov dx, msg_memory
    jbe fail
    cmp bx, BIGGEST / 16
    jb fail
    mov [room], bx

    ; The floppy controller cannot cross a multiple of 64 KB. Of two buffers in a row one is fine.
    mov ax, cs
    mov cl, 4
    shl ax, cl
    add ax, buffers
    add ax, BIGGEST - 1
    jnc .aligned
    add word [buffer], BIGGEST
.aligned:

.part:
    cmp word [first], 0
    je .ask
    mov dx, msg_line
    call print
.ask:
    mov dx, msg_source
    call change
    mov byte [drive], 0
    cmp word [first], 0
    jne .read
    call look
    mov dx, msg_read_error
    jc fail
.read:
    mov dx, msg_reading
    call print
    mov byte [function], 2
    call some_tracks
    mov dx, msg_read_error
    jc fail

    mov dx, msg_target
    call change
    mov dx, msg_writing
    call print
    mov al, [target]
    mov [drive], al
    mov byte [function], 3
    call some_tracks
    jc .failed
    mov ax, [last]
    mov [first], ax
    cmp ax, [tracks]
    jne .part
    jmp .done
.failed:
    mov dx, msg_protected
    cmp ah, 3
    je fail
    mov dx, msg_write_error
    jmp fail
.done:
    mov ah, 0Dh                 ; DOS must forget what it knew about the old floppy
    int 21h
    mov dx, msg_done
    call print
    mov ax, 4C00h
    int 21h

usage:
    mov dx, msg_usage
fail:
    call print
    mov ax, 4C01h
    int 21h

print:
    mov ah, 9
    int 21h
    ret

change:                         ; asks for a floppy, but with two drives only once
    cmp byte [target], 0
    je wait_key
    cmp word [first], 0
    je wait_key
    mov dx, msg_line
    jmp print

look:                           ; what kind of floppy it is, from its first sector. Carry if that cannot be read.
    mov word [sectors], 1
    xor bp, bp
    mov byte [function], 2
    call track
    jc .done
    mov si, [buffer]
    mov ax, [si+18h]
    cmp ax, 9
    je .known
    cmp ax, 15
    je .known
    cmp ax, 18
    je .known
    mov ax, 9                   ; no DOS floppy
    mov word [si+13h], 720
.known:
    mov [sectors], ax
    mov cl, 5
    shl ax, cl
    mov [parts], ax             ; paragraphs of a track
    mov ax, [si+13h]
    xor dx, dx
    div word [sectors]
    mov [tracks], ax
    test ax, ax
    jz .bad
    cmp ax, 160
    ja .bad
    clc
.done:
    ret
.bad:
    stc
    ret

wait_key:                       ; DX = what to do. Esc quits.
    call print
    xor ah, ah
    int 16h
    cmp al, 27
    jne .go
    mov dx, msg_stopped
    jmp fail
.go:
    ret

; Reads or writes what the memory holds, from track `first` to before `last`. Carry and the BIOS error in AH if it fails.
some_tracks:
    mov bp, [first]             ; track
    mov ax, [room]
    xor dx, dx
    div word [parts]
    add ax, bp
    cmp ax, [tracks]
    jbe .fits
    mov ax, [tracks]
.fits:
    mov [last], ax
    mov ax, [image]
    mov [place], ax
.next:
    cmp byte [function], 3
    jne .transfer
    mov cl, 3                   ; fetch what to write
    mov ax, [parts]
    shl ax, cl
    mov cx, ax
    push ds
    mov di, [buffer]
    mov ds, [place]
    xor si, si
    rep movsw
    pop ds
.transfer:
    call track
    jnc .moved
    ret
.moved:
    cmp byte [function], 2
    jne .stored
    mov cl, 3
    mov ax, [parts]
    shl ax, cl
    mov cx, ax
    push es                     ; keep what was read
    mov si, [buffer]
    mov es, [place]
    xor di, di
    rep movsw
    pop es
.stored:
    mov ax, [parts]
    add [place], ax
    inc bp
    test bp, 7
    jnz .quiet
    mov ax, 0E2Eh               ; a dot
    mov bx, 7
    int 10h
.quiet:
    cmp bp, [last]
    jne .next
    clc
    ret

track:                          ; BP = number, between the floppy and `buffer`. Carry and the error in AH if it fails.
    mov di, 4                   ; the first try after a change of floppies always fails
.try:
    mov ax, bp
    shr ax, 1                   ; cylinder; the head goes into carry
    mov ch, al
    mov dh, 0
    adc dh, 0
    mov cl, 1
    mov dl, [drive]
    mov ah, [function]
    mov al, [sectors]
    mov bx, [buffer]
    int 13h
    jnc .done
    cmp ah, 3
    je .failed                  ; write protected: trying again is no use
    dec di
    jz .failed
    xor ah, ah
    int 13h
    jmp .try
.failed:
    stc
.done:
    ret

drive       db 0
target      db 0
function    db 0
first       dw 0                ; track of this part
last        dw 0
tracks      dw 0
sectors     dw 0
parts       dw 0
room        dw 0
image       dw 0
place       dw 0
buffer      dw buffers

msg_source  db 'Insert the floppy to copy into drive A: and press a key. Esc quits.', 13, 10, '$'
msg_reading db 'Reading $'
msg_target  db 13, 10, 'Insert the floppy to overwrite and press a key. Esc quits.', 13, 10, '$'
msg_writing db 'Writing $'
msg_line    db 13, 10, '$'
msg_done    db 13, 10, 'Copy complete.', 13, 10, '$'
msg_stopped db 'Stopped.', 13, 10, '$'
msg_memory  db 'Not enough memory.', 13, 10, '$'
msg_read_error  db 13, 10, 'Cannot read the floppy.', 13, 10, '$'
msg_write_error db 13, 10, 'Cannot write to the floppy.', 13, 10, '$'
msg_protected   db 13, 10, 'The floppy is write-protected.', 13, 10, '$'
msg_usage   db 'DISKCOPY [B:]: copies a floppy in A: to another one, or to B:', 13, 10, '$'

buffers:
