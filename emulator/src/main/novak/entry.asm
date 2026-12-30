; Where the kernel begins, how interrupts reach it, and the switch from one process to another.
    cpu 386
    bits 32
    section .text
    global switch_stack, idle, start_process
    extern main, on_interrupt, bss_start, bss_end, process_ended

    mov edi, bss_start
    mov ecx, bss_end
    sub ecx, edi
    xor eax, eax
    rep stosb
    mov esp, main_stack_end
    call install_vectors
    jmp main

; The first 32 are faults, then come 16 interrupts of devices. Some faults push a code, the others get a zero.
%assign i 0
%rep 48
vector_%+i:
%if i != 8 && (i < 10 || i > 14)
    push dword 0
%endif
    push dword i
    jmp near enter
%assign i i + 1
%endrep

enter:
    pushad
    cld
    push esp
    call on_interrupt
    pop eax
    popad
    add esp, 8
    iretd

install_vectors:
    mov edi, vectors
    mov esi, addresses
    mov ecx, 48
.next:
    lodsd
    mov [edi], ax
    mov word [edi + 2], 8
    mov word [edi + 4], 8E00h
    shr eax, 16
    mov [edi + 6], ax
    add edi, 8
    loop .next
    lidt [vectors_pointer]
    ret

; void switch_stack(u32 *save, u32 load)
switch_stack:
    mov eax, [esp + 4]
    mov edx, [esp + 8]
    push ebp
    push ebx
    push esi
    push edi
    mov [eax], esp
    mov esp, edx
    pop edi
    pop esi
    pop ebx
    pop ebp
    ret

; Interrupts are off when this is called: the processor lets none in between STI and HLT, so no event is slept through.
idle:
    sti
    hlt
    cli
    ret

; A new process returns to this. Its function is in EBX, the argument in ESI.
start_process:
    sti
    push esi
    call ebx
    call process_ended

    section .rodata
addresses:
%assign i 0
%rep 48
    dd vector_%+i
%assign i i + 1
%endrep
vectors_pointer:
    dw 48 * 8 - 1
    dd vectors

    section .bss align=16
vectors:
    resb 48 * 8
    resb 8192
main_stack_end:

    section .note.GNU-stack noalloc noexec nowrite progbits
