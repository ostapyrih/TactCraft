; 32-bit sieve for the benchmark: ESI = memory of 64 KiB. Loops for ever.
bits 32
again:
    mov edi, esi
    mov ecx, 4000h
    mov eax, 01010101h
    rep stosd
    mov ebx, 2
.next:
    cmp byte [esi+ebx], 0
    je .composite
    lea edx, [ebx+ebx]
.strike:
    cmp edx, 10000h
    jae .composite
    mov byte [esi+edx], 0
    add edx, ebx
    jmp .strike
.composite:
    inc ebx
    cmp ebx, 100h
    jb .next
    xor eax, eax
    xor ebx, ebx
.count:
    movzx edx, byte [esi+ebx]
    add eax, edx
    push eax
    inc ebx
    pop ecx
    test ebx, 0FFFFh
    jnz .count
    jmp again
