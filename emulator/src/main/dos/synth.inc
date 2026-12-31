; The synthesizer of a sound card, as on an AdLib.

SYNTH       equ 388h

quiet:                      ; every register to zero, and the volumes down
    mov cx, 0F5h
.next:
    mov al, cl
    mov ah, 0
    cmp al, 40h
    jb .write
    cmp al, 56h
    jae .write
    mov ah, 3Fh
.write:
    cmp al, 2
    jb .skip
    cmp al, 4
    jbe .skip
    call synth
.skip:
    loop .next
    mov ax, 2001h           ; allow the other waves
    ; and go on
synth:                      ; register AL = AH
    push dx
    mov dx, SYNTH
    out dx, al
    inc dx
    xchg al, ah
    out dx, al
    xchg al, ah
    pop dx
    ret

find_card:                  ; the timers of the synthesizer tell that it is there. Carry when not.
    mov ax, 6004h
    call synth
    mov ax, 8004h
    call synth
    mov dx, SYNTH
    in al, dx
    and al, 0E0h
    jnz .none
    mov ax, 0FF02h
    call synth
    mov ax, 2104h
    call synth
    mov cx, 400
.wait:
    in al, dx
    loop .wait
    and al, 0E0h
    mov bl, al
    mov ax, 6004h
    call synth
    mov ax, 8004h
    call synth
    cmp bl, 0C0h
    jne .none
    call quiet
    clc
    ret
.none:
    stc
    ret
