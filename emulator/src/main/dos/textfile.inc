; The one text file of an editor like TILES or TUNES: its name from the command line, the way into memory,
; and what goes wrong. The program defines FILE_KIND and has msg_usage.

MOST        equ 0FF00h      ; of a file

file_named:                 ; the name to file_name, and a segment for the text. Does not come back without them
    mov ax, cs
    add ax, 1000h
    mov [text], ax
    add ax, 1000h
    cmp ax, [2]
    mov dx, msg_memory
    ja quit_with

    mov si, 81h             ; the name
.blank:
    lodsb
    cmp al, ' '
    je .blank
    mov dx, msg_usage
    cmp al, 13
    je quit_with
    mov di, file_name
    xor bx, bx
.name:
    cmp al, 'a'
    jb .capital
    cmp al, 'z'
    ja .capital
    sub al, 20h
.capital:
    stosb
    cmp al, '.'
    jne .no_dot
    mov bx, di
.no_dot:
    cmp al, '\'
    jne .no_path
    xor bx, bx
.no_path:
    lodsb
    cmp al, ' '
    jbe .named
    cmp di, file_name+66
    jb .name
    jmp quit_with
.named:
    test bx, bx
    jnz .dotted
    mov byte [di], '.'
    inc di
    mov bx, di
.dotted:
    mov si, file_kind
    mov di, bx
    movsw
    movsw
    mov dx, file_error      ; an error of a disk fails, without a question of DOS
    mov ax, 2524h
    int 21h
    mov dx, file_break
    mov ax, 2523h
    int 21h
    ret
file_error:
    mov al, 3
file_break:
    iret

file_load:                  ; ES:0 up to DI. Carry when there is no such file
    mov dx, file_name
    mov ax, 3D00h
    int 21h
    jc .done
    mov bx, ax
    push ds
    mov ds, [text]
    xor dx, dx
    mov cx, MOST
    mov ah, 3Fh
    int 21h
    pop ds
    mov dx, msg_disk
    jc quit_with
    cmp ax, MOST
    mov dx, msg_long
    je quit_with
    mov di, ax
    mov ah, 3Eh
    int 21h
    mov es, [text]
    clc
.done:
    ret

file_wrong:                 ; line AX
    push ax
    mov dx, msg_wrong
    mov ah, 9
    int 21h
    pop ax
    call decimal
    mov dx, msg_wrong_end
quit_with:
    mov ah, 9
    int 21h
    mov ax, 4C01h
    int 21h

to_digits:                  ; AX at DI
    xor dx, dx
    mov bx, 10
    div bx
    push dx
    test ax, ax
    jz .last
    call to_digits
.last:
    pop ax
    add al, '0'
    stosb
    ret
decimal:                    ; AX to the text screen
    mov di, line
    call to_digits
    mov byte [di], '$'
    mov dx, line
    mov ah, 9
    int 21h
    ret

file_kind   db FILE_KIND, 0
msg_memory  db 'Not enough memory.', 13, 10, '$'
msg_disk    db 'The file cannot be read.', 13, 10, '$'
msg_long    db 'The file is too long.', 13, 10, '$'
msg_wrong   db 'There is a mistake in line $'
msg_wrong_end db '. EDIT can help.', 13, 10, '$'

section .bss
text        resw 1          ; the segment for files
handle      resw 1
line        resb 16
file_name   resb 80
section .text
