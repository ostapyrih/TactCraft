; SERVER.COM: leaves DOS for good and starts the kernel, which follows this code, at 1 MB in protected mode.
; Needs a 386 with extended memory. Assembled with -i to find KERNEL.BIN.
    cpu 386
    bits 16
    org 100h

KERNEL_AT equ 100000h

    pushf                       ; an 8086 cannot clear the top four flags, a 286 cannot set them
    pop ax
    and ax, 0FFFh
    push ax
    popf
    pushf
    pop ax
    and ah, 0F0h
    cmp ah, 0F0h
    je .too_old
    mov ax, 7000h
    push ax
    popf
    pushf
    pop ax
    test ah, 70h
    jz .too_old
    smsw ax
    test al, 1
    jnz .busy
    mov ah, 0Dh                 ; write out what DOS still keeps
    int 21h
    mov ax, 3
    int 10h
    cli
    cld
    mov al, 0FFh
    out 21h, al
    out 0A1h, al
    in al, 92h
    or al, 2
    and al, 0FEh
    out 92h, al
    xor eax, eax
    mov ax, cs
    shl eax, 4
    mov ebx, eax                ; where this program is
    add eax, table
    mov [pointer + 2], eax
    lea eax, [ebx + flat]
    mov [target], eax
    lgdt [pointer]
    mov eax, cr0
    or al, 1
    mov cr0, eax
    jmp dword far [target]
.too_old:
    mov dx, msg_old
    jmp short .fail
.busy:
    mov dx, msg_busy
.fail:
    mov ah, 9
    int 21h
    mov ax, 4C01h
    int 21h

    bits 32
flat:
    mov ax, 10h
    mov ds, ax
    mov es, ax
    mov fs, ax
    mov gs, ax
    mov ss, ax
    mov esp, 9F000h
    mov edi, KERNEL_AT
    mov dword [edi], 55AA1234h
    cmp dword [edi], 55AA1234h
    jne .no_memory
    lea esi, [ebx + kernel]
    mov ecx, (kernel_end - kernel + 3) / 4
    rep movsd
    mov eax, KERNEL_AT
    jmp eax
.no_memory:
    lea esi, [ebx + msg_memory]
    mov edi, 0B8000h
    mov ah, 0Fh
.next:
    lodsb
    stosw
    test al, al
    jnz .next
    hlt

msg_old     db 'Novak NetWork needs a computer with a 386 processor.', 13, 10, '$'
msg_busy    db 'The processor is in protected mode already. Remove the memory manager from FDCONFIG.SYS.', 13, 10, '$'
msg_memory  db 'Novak NetWork needs at least 2 MB of memory. Switch the computer off and add some.', 0

    align 8
table:
    dq 0, 00CF9A000000FFFFh, 00CF92000000FFFFh
pointer:
    dw pointer - table - 1
    dd 0
target:
    dd 0
    dw 8
    align 4
kernel:
    incbin "KERNEL.BIN"
kernel_end:
