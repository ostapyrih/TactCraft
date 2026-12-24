; DISKCOPY: copies a whole 360 KB floppy, sector by sector.
; Usage: DISKCOPY        with drive A:, changing the floppies on request
;        DISKCOPY B:     from A: to B:
; Build with emulator/tools/build_dos.sh.

cpu 8086
org 100h

SECTORS equ 9
TRACKS  equ 80                  ; 40 cylinders, two heads
TRACK   equ SECTORS * 512
PARTS   equ TRACK / 16          ; paragraphs of a track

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
    add ax, TRACKS * PARTS
    cmp ax, [2]                 ; end of our memory
    mov dx, msg_memory
    ja fail

    ; The floppy controller cannot cross a multiple of 64 KB. Of two buffers in a row one is fine.
    mov ax, cs
    mov cl, 4
    shl ax, cl
    add ax, buffers
    add ax, TRACK - 1
    jnc .aligned
    add word [buffer], TRACK
.aligned:

    mov dx, msg_source
    call wait_key
    mov dx, msg_reading
    call print
    mov byte [function], 2
    call all_tracks
    mov dx, msg_read_error
    jc fail

    mov dx, msg_target
    call wait_key
    mov dx, msg_writing
    call print
    mov al, [target]
    mov [drive], al
    mov byte [function], 3
    call all_tracks
    jnc .done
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

; Reads or writes the whole floppy. Carry and the BIOS error in AH if it fails.
all_tracks:
    xor bp, bp                  ; track
    mov ax, [image]
    mov [place], ax
.next:
    cmp byte [function], 3
    jne .transfer
    push ds                     ; fetch what to write
    mov di, [buffer]
    mov ds, [place]
    xor si, si
    mov cx, TRACK / 2
    rep movsw
    pop ds
.transfer:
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
    mov al, SECTORS
    mov bx, [buffer]
    int 13h
    jnc .moved
    cmp ah, 3
    je .failed                  ; write protected: trying again is no use
    dec di
    jz .failed
    xor ah, ah
    int 13h
    jmp .try
.failed:
    stc
    ret
.moved:
    cmp byte [function], 2
    jne .stored
    push es                     ; keep what was read
    mov si, [buffer]
    mov es, [place]
    xor di, di
    mov cx, TRACK / 2
    rep movsw
    pop es
.stored:
    add word [place], PARTS
    inc bp
    test bp, 7
    jnz .quiet
    mov ax, 0E2Eh               ; a dot
    mov bx, 7
    int 10h
.quiet:
    cmp bp, TRACKS
    jne .next
    clc
    ret

drive       db 0
target      db 0
function    db 0
image       dw 0
place       dw 0
buffer      dw buffers

msg_source  db 'Insert the floppy to copy into drive A: and press a key. Esc quits.', 13, 10, '$'
msg_reading db 'Reading $'
msg_target  db 13, 10, 'Insert the floppy to overwrite and press a key. Esc quits.', 13, 10, '$'
msg_writing db 'Writing $'
msg_done    db 13, 10, 'Copy complete.', 13, 10, '$'
msg_stopped db 'Stopped.', 13, 10, '$'
msg_memory  db 'Not enough memory.', 13, 10, '$'
msg_read_error  db 13, 10, 'Cannot read the floppy.', 13, 10, '$'
msg_write_error db 13, 10, 'Cannot write to the floppy.', 13, 10, '$'
msg_protected   db 13, 10, 'The floppy is write-protected.', 13, 10, '$'
msg_usage   db 'DISKCOPY [B:]: copies a floppy in A: to another one, or to B:', 13, 10, '$'

buffers:
