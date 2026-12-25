; The boot sector of floppies with programs. It says that there is no system on them and goes on with the next drive.
        cpu 8086
        org 7C00h
        jmp short start
        nop
        times 3Eh-($-$$) db 0   ; mformat describes the floppy here
start:
        cli
        cld
        xor ax, ax
        mov ds, ax
        mov ss, ax
        mov sp, 7C00h
        sti
        mov si, message
.next:
        lodsb
        test al, al
        jz .done
        mov ah, 0Eh
        mov bx, 7
        int 10h
        jmp .next
.done:
        int 18h                 ; "this drive cannot start the computer"

message db 13, 10, 'This floppy has programs on it, but no system.', 13, 10
        db 'Start DOS first, then change to the drive of this floppy.', 13, 10, 0
        times 510-($-$$) db 0
        dw 0AA55h
