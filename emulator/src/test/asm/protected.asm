; Protected mode checks for Cpu386Test. Loaded at 1000:0 as a real mode program. Writes a letter to
; port E9h for each check that worked, then halts.
%ifndef CPU
%define CPU 386
%endif
cpu CPU
org 0
BASE equ 10000h
%macro say 1
    push ax
    mov al, %1
    out 0E9h, al
    pop ax
%endmacro
bits 16
    cli
    mov ax, cs
    mov ds, ax
    xor ax, ax
    mov ss, ax
    mov sp, 7000h
    lgdt [gdtr]
    lidt [idtr]
    smsw ax
    or al, 1
    lmsw ax
    jmp CODE:protected
protected:
    mov ax, DATA
    mov ds, ax
    mov ss, ax
    mov sp, 8000h
    say 'P'
    mov ax, TSS1
    ltr ax
    str bx
    cmp bx, TSS1
    jne $
    say 'T'
    mov ax, LDTS
    lldt ax
    mov ax, 4               ; first entry of the LDT
    mov es, ax
    cmp word [es:0], 1234h
    jne $
    say 'L'
; faults with error codes, returning past the instruction
    mov word [skip], after1
    mov ax, 0F8h            ; beyond the table
    mov es, ax
    jmp $
after1:
    cmp word [lastcode], 0F8h
    jne $
    say 'G'
%ifndef QEMU                ; which does not check limits
    mov word [skip], after2
    mov ax, SMALL
    mov es, ax
    mov al, [es:0Fh]        ; the last byte
    mov al, [es:10h]
    jmp $
after2:
    cmp word [lastcode], 0
    jne $
    say 'S'
%endif
    mov word [skip], after3
    mov ax, ABSENT
    mov es, ax
    jmp $
after3:
    cmp word [lastcode], ABSENT
    jne $
    say 'N'
    lar ax, [selcode]
    jnz $
    or ah, 1                ; QEMU does not mark segments as used
    cmp ah, 9Bh
    jne $
    lsl ax, [selsmall]
    jnz $
    cmp ax, 0Fh
    jne $
    verw word [selcode]
    jz $
    verr word [selsmall]
    jnz $
    say 'V'
; to ring 3 and back through a call gate with two parameters
    push DATA3
    push 9000h
    push CODE3
    push ring3
    retf
ring3:
    mov ax, cs
    and ax, 3
    cmp ax, 3
    jne $
    mov ax, ds              ; the system's segment must be gone
    test ax, ax
    jnz $
    mov ax, DATA3
    mov ds, ax
    push 1111h
    push 2222h
    call GATE:0
    cmp sp, 9000h
    jne $
    int 41h                 ; 'I'
    mov word [skip], after4
    cli                     ; not allowed here
    jmp $
after4:
    int 42h                 ; back to ring 0
gate:
    push bp
    mov bp, sp
    push ax
    mov ax, cs
    test al, 3
    jnz $
    cmp word [bp+6], 2222h
    jne $
    cmp word [bp+8], 1111h
    jne $
    mov al, 'C'
    out 0E9h, al
    pop ax
    pop bp
    retf 4
int41:
    push ax
    mov al, 'I'
    out 0E9h, al
    pop ax
    iret
int42:
    mov ax, DATA
    mov ds, ax
    mov ss, ax
    mov sp, 8000h
    say 'R'
; tasks: call one, it returns with IRET
    call TSS2:0
    say 'B'
    int 43h                 ; a task gate
    say 'D'
    jmp next
task2:
    say 'A'
    iret
    say 'E'
    iret
next:
%if CPU = 386
    mov eax, cr0
    jmp dword CODE32:BASE+wide
bits 32
wide:
    mov ax, DATA32
    mov ds, ax
    mov ss, ax
    mov es, ax
    mov esp, 78000h
    say 'W'
; paging: identity for 4 MiB, except that page 300h shows page 20h
    mov edi, 60000h
    xor eax, eax
    mov ecx, 2048
    rep stosd
    mov dword [60000h], 61007h
    mov edi, 61000h
    mov eax, 7
    mov ecx, 1024
.fill:
    stosd
    add eax, 1000h
    loop .fill
    mov dword [61000h+300h*4], 20007h
    mov dword [61000h+301h*4], 0
    mov dword [20000h], 0CAFEBABEh
    mov eax, 60000h
    mov cr3, eax
    mov eax, cr0
    or eax, 80000000h
    mov cr0, eax
    jmp .paged
.paged:
    cmp dword [300000h], 0CAFEBABEh
    jne $
    say 'p'
    test byte [61000h+300h*4], 20h
    jz $
    test byte [61000h+300h*4], 40h
    jnz $
    mov byte [300004h], 1
    test byte [61000h+300h*4], 40h
    jz $
    say 'd'
    mov ebx, 301234h
    mov dword [ebx], 55h    ; the handler supplies the page and the instruction starts over
    cmp dword [21234h], 55h
    jne $
    say 'f'
; virtual 8086 mode
    push dword 0            ; GS FS DS ES
    push dword 0
    push dword 1000h
    push dword 0
    push dword 0            ; SS
    push dword 6000h
    push dword 23002h       ; VM, IOPL 3
    push dword 1000h
    push dword vm
    iretd
bits 16
vm:
    mov ax, cs
    cmp ax, 1000h
    jne $
    mov word [skip], 0
    mov bx, 0FFFFh
    mov es, bx
    mov al, 'v'             ; ports are closed here: the task lists none
    int 44h
bits 32
int44:                      ; from V86 mode: all segments are on the stack
    out 0E9h, al
    test dword [esp+8], 20000h
    jz $
    mov ax, ds
    test ax, ax
    jnz $
    cmp dword [esp+20], 0FFFFh  ; ES
    jne $
    mov al, 'x'
    out 0E9h, al
    mov ax, DATA32
    mov ds, ax
    mov eax, cr0
    and eax, 7FFFFFFFh
    mov cr0, eax
    jmp CODE:back16
bits 16
back16:
    mov ax, DATA
    mov ds, ax
    mov es, ax
    mov ss, ax
    mov fs, ax
    mov gs, ax
    mov eax, cr0
    and al, 0FEh
    mov cr0, eax
    jmp 1000h:real
real:
    mov ax, cs
    mov ds, ax
    lidt [realidt]
    say 'r'
%endif
    cli
    hlt

fault13:
    pop word [lastcode]
    pop ax
    push word [skip]
    iret
%if CPU = 386
bits 32
fault14:
    push eax
    mov eax, cr2
    cmp eax, 301234h
    jne $
    cmp dword [esp+4], 2    ; a write to an absent page
    jne $
    mov dword [61000h+301h*4], 21007h
    mov eax, cr3
    mov cr3, eax
    pop eax
    add esp, 4
    iretd
bits 16
%endif

align 8
%macro desc 4-5 1            ; base in the 64 KiB, limit, access, flags, which 64 KiB
    dw %2 & 0FFFFh, %1
    db %5, %3, %4, 0
%endmacro
gdt:
    dq 0
CODE equ $-gdt
    desc 0, 0FFFFh, 9Ah, 0
DATA equ $-gdt
    desc 0, 0FFFFh, 92h, 0
CODE3 equ $-gdt+3
    desc 0, 0FFFFh, 0FAh, 0
DATA3 equ $-gdt+3
    desc 0, 0FFFFh, 0F2h, 0
TSS1 equ $-gdt
    desc tss1, 43, 81h, 0
TSS2 equ $-gdt
    desc tss2, 43, 81h, 0
LDTS equ $-gdt
    desc ldtab, 7, 82h, 0
SMALL equ $-gdt
    desc 0, 0Fh, 92h, 0
ABSENT equ $-gdt
    desc 0, 0FFFFh, 12h, 0
GATE equ $-gdt+3
    dw gate, CODE
    db 2, 0E4h
    dw 0
CODE32 equ $-gdt
    desc 0, 0FFFFh, 9Ah, 0CFh, 0
DATA32 equ $-gdt
    desc 0, 0FFFFh, 92h, 0CFh, 0
gdt_end:
gdtr: dw gdt_end-gdt-1
    dd BASE+gdt
idtr: dw 45h*8-1
    dd BASE+idt
realidt: dw 3FFh
    dd 0
selcode dw CODE
selsmall dw SMALL
skip dw 0
lastcode dw 0
ldtab: desc value, 1, 92h, 0
value dw 1234h
tss1: dw 0, 0A000h, DATA
    times 19 dw 0
tss2: dw 0, 0A800h, DATA, 0, 0, 0, 0
    dw task2, 2, 0, 0, 0, 0, 0B000h, 0, 0, 0
    dw DATA, CODE, DATA, DATA, 0
align 8
idt:
%macro gate 3               ; offset, selector, access
    dw %1, %2
    db 0, %3
    dw 0
%endmacro
    times 11 dq 0
    gate fault13, CODE, 86h
    dq 0
    gate fault13, CODE, 86h
%if CPU = 386
    dw fault14, CODE32
    db 0, 8Eh
    dw 1
%else
    dq 0
%endif
    times 41h*8-($-idt) db 0
    gate int41, CODE, 0E6h
    gate int42, CODE, 0E6h
    gate 0, TSS2, 0E5h
%if CPU = 386
    dw int44, CODE32
    db 0, 0EEh
    dw 1
%else
    dq 0
%endif
