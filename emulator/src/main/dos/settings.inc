; Where the files of a program are. The versions for DOS and for Vikna look at the same places, so that they share
; their settings: the current directory, the one of the program, the root of the disk. New files go next to the program.

find_settings:              ; SI = name of a file, DI = room for 96 bytes, gets its path
    push ax
    push cx
    push dx
    mov dx, si
    mov ax, 4300h
    int 21h
    jnc .here
    push di
    call own_folder
    call settings_copy
    pop dx
    mov ax, 4300h
    int 21h
    jnc .done
    push si
    mov di, .root+1
    call settings_copy
    pop si
    xchg di, dx             ; DI = the room again
    mov dx, .root
    mov ax, 4300h
    int 21h
    jc .done
    mov si, dx
.here:
    call settings_copy
.done:
    pop dx
    pop cx
    pop ax
    ret
.root       db '\'
            times 13 db 0

settings_beside:            ; SI = name of another file, BX = path of the first, DI = room: in the same directory
    push ax
    push bx
    push si
    mov si, bx
    mov bx, di
.next:
    lodsb
    stosb
    cmp al, '\'
    jne .no_folder
    mov bx, di
.no_folder:
    test al, al
    jnz .next
    mov di, bx
    pop si
    call settings_copy
    pop bx
    pop ax
    ret

settings_copy:              ; SI with its zero to DI. Keeps SI.
    push ax
    push si
.next:
    lodsb
    stosb
    test al, al
    jnz .next
    pop si
    pop ax
    ret

own_folder:                 ; the directory of this program with a \ to DI, which goes on behind it
    push ax
    push bx
    push si
    push ds
    mov ds, [2Ch]           ; its name follows the environment
    xor si, si
.variables:
    lodsb
    test al, al
    jnz .variables
    cmp byte [si], 0
    jne .variables
    add si, 3
    mov bx, di
.copy:
    lodsb
    stosb
    cmp al, '\'
    jne .no_folder
    mov bx, di
.no_folder:
    test al, al
    jnz .copy
    mov di, bx
    pop ds
    pop si
    pop bx
    pop ax
    ret
