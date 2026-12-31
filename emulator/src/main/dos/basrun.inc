; Runs what bascomp.inc has made. SI is the place in the code, ES its segment. Numbers are two words on the stack,
; the low one on top; texts are one word, where they are in the segment [texts]: a byte with the length, then the letters.
; Text 0 is empty. Those below TEMPS live as long as a statement.

%macro OPS 0-*
%rep %0
OP_%1 equ ($-op_table)/2
    dw op_%1
%rotate 1
%endrep
%endmacro

op_table:
    OPS END, STMT, NUM, SMALL, TEXT, LDN, STN, LDT, STT, LDNA, STNA, LDTA, STTA, DIM, JMP, JZ, GOSUB, RETURN, FORTEST, FORNEXT
    OPS ADD, SUB, MUL, DIV, MOD, NEG, NOT, AND, OR, XOR, EQ, NE, LT, GT, LE, GE, TEQ, TNE, TLT, TGT, TLE, TGE, CAT
    OPS ABS, SGN, RND, LEN, ASC, VAL, CHR, STR, LEFT, RIGHT, MID, INSTR, UCASE, LCASE, SPACE, STRING, HEX
    OPS INKEY, TIMER, TICKS, INP, PEEK, EOF, LOC, TIMES, DATES, COMMAND, INPUTS, POINT
    OPS OUTPUT, PRN, PRT, TAB, CRLF, ASK, READLINE, FIELD, WHOLE, CLS, LOCATE, COLOR, SCREEN, PSET, LINE, CIRCLE
    OPS SOUND, BEEP, SLEEP, PAUSE, RANDOMIZE, OUT, POKE, OPEN, CLOSE, CLOSEALL, READ, RESTORE, SHELL

begin:
    cld
    cmp word [packed], 0
    je .plain
    mov ax, cs              ; the code of the game is where our memory will be: a paragraph behind it, DOS uses that one
    add ax, 1001h
    mov es, ax
    add ax, CODE_SIZE/16
    cmp ax, [2]
    mov dx, msg_memory
    ja quit_early
    mov si, runtime_end
    xor di, di
    mov cx, [packed]
    rep movsb
    push cs
    pop es
.plain:
    mov sp, stack_top
    mov di, zero_start
    mov cx, stack_top-256
    sub cx, di
    xor al, al
    rep stosb
    mov bx, 1000h
    mov ah, 4Ah
    int 21h
    mov dx, msg_memory
    jc quit_with
    mov bx, CODE_SIZE/16
    call allocate
    mov [code], ax
    cmp word [packed], 0
    je .there
    mov bx, cs
    add bx, 1001h
    cmp ax, bx
    je .there
    mov es, ax              ; DOS had room somewhere else
    push ds
    mov ds, bx
    xor si, si
    xor di, di
    mov cx, CODE_SIZE/2
    rep movsw
    pop ds
    push cs
    pop es
.there:
    mov bx, TEXT_SIZE/16
    call allocate
    mov [texts], ax
    cmp word [packed], 0
    jne .fields_next
    mov bx, SOURCE_SIZE/16
    call allocate
    mov [source], ax
.fields_next:
    mov bx, 1000h           ; as much as there is for fields
    mov ah, 48h
    int 21h
    jnc .fields
    cmp bx, 100h
    mov dx, msg_memory
    jb quit_with
    mov ah, 48h
    int 21h
.fields:
    mov [fields], ax
    mov ax, bx
    mov cl, 4
    shl ax, cl
    jnz .size
    dec ax
.size:
    mov [fields_end], ax
    mov dx, on_break
    mov ax, 2523h
    int 21h
    mov dx, on_critical
    mov ax, 2524h
    int 21h
    push es
    mov ax, 351Bh
    int 21h
    mov [old_break], bx
    mov [old_break+2], es
    pop es
    mov dx, on_ctrl_break
    mov ax, 251Bh
    int 21h
    call look_at_screen
    mov byte [colour], 7
    call new_program
    cmp word [packed], 0
    je main
    mov si, 81h
    call set_command
    call run_code
    jmp quit
quit_early:
    mov ah, 9
    int 21h
    mov ax, 4C01h
    int 21h

allocate:                   ; BX paragraphs: AX
    mov ah, 48h
    int 21h
    mov dx, msg_memory
    jc quit_with
    ret

quit_with:                  ; DX = why
    mov ah, 9
    int 21h
    mov byte [status], 1
quit:
    call close_all
    call silence
    call text_again
    push ds
    lds dx, [old_break]
    mov ax, ds
    test ax, ax
    jz .none
    mov ax, 251Bh
    int 21h
.none:
    pop ds
    mov al, [status]
    mov ah, 4Ch
    int 21h

on_critical:
    mov al, 3
on_break:
    iret
on_ctrl_break:
    mov byte [cs:broken], 1
    iret

set_command:                ; SI = text of DOS up to 13: COMMAND$
    mov di, command
.blank:
    lodsb
    cmp al, ' '
    je .blank
    xor cx, cx
.next:
    cmp al, 13
    je .end
    cmp cx, 126
    jae .end
    mov [di+1], al
    inc di
    inc cx
    lodsb
    jmp .next
.end:
    mov [command], cl
    ret

new_program:                ; forgets variables
    push es
    push cs
    pop es
    mov di, slots
    mov cx, SLOTS/2
    xor ax, ax
    rep stosw
    mov di, free_texts
    mov cx, 5
    rep stosw
    mov word [text_top], TEMPS
    mov word [fields_top], 0
    mov es, [texts]
    mov byte [es:0], 0
    pop es
    ret

run_code:                   ; from the beginning. [status] = 1 after an error
    mov [run_sp], sp
    mov byte [status], 0
    mov byte [broken], 0
    mov word [gosubs], 0
    mov es, [code]
    mov ax, [es:2]
    mov [data], ax
    mov word [line], 0
    call hide_cursor
    mov si, [es:4]
next:
    es lodsb
    mov bl, al
    xor bh, bh
    shl bx, 1
    jmp [op_table+bx]

op_END:
    mov sp, [run_sp]
    mov byte [to_file], 0
    call show_cursor
    call cursor_on
    push cs
    pop es
    ret

run_error:                  ; DX = message up to $
    mov sp, [run_sp]
    push cs
    pop es
    mov byte [to_file], 0
    push dx
    cmp byte [column], 0
    je .fresh
    call new_line
.fresh:
    cmp word [line], 0
    je .short
    mov dx, msg_line
    call say
    mov ax, [line]
    xor dx, dx
    call say_number
    mov dx, msg_colon
    call say
.short:
    pop dx
    call say
    call new_line
    call show_cursor
    call cursor_on
    mov byte [status], 1
    call silence
    jmp close_all

say:                        ; DX up to $
    push si
    mov si, dx
.next:
    lodsb
    cmp al, '$'
    je .done
    call put_screen
    jmp .next
.done:
    pop si
    ret

say_number:                 ; DX:AX
    push si
    mov di, digits
    call to_digits
    mov si, digits
    lodsb
    mov cl, al
    xor ch, ch
.next:
    lodsb
    call put_screen
    loop .next
    pop si
    ret

op_STMT:
    es lodsw
    mov [line], ax
    mov word [temp], 1
    mov byte [to_file], 0
    inc byte [since_key]
    jnz .count
    dec byte [since_key]
.count:
    cmp byte [broken], 0
    jne .stop
    mov ax, 40h             ; Ctrl+C is the next key?
    mov ds, ax
    mov bx, [1Ah]
    cmp bx, [1Ch]
    je .none
    cmp byte [bx], 3
.none:
    push cs
    pop ds
    jne next
    cmp byte [broken], 0
    jne .stop
    push ds
    mov ds, ax
    mov bx, [1Ah]
    cmp bx, [1Ch]
    pop ds
    je next
    xor ah, ah
    int 16h
.stop:
    mov byte [broken], 0
    mov dx, msg_stopped
    jmp run_error

check_break:                ; while something waits. Keeps all but the flags
    push ax
    push bx
    push ds
    mov ax, 40h
    mov ds, ax
    mov bx, [1Ah]
    cmp bx, [1Ch]
    je .none
    cmp byte [bx], 3
    jne .none
    pop ds
    jmp op_STMT.stop
.none:
    pop ds
    cmp byte [broken], 0
    jne op_STMT.stop
    pop bx
    pop ax
    ret

wait_a_bit:
    hlt
    jmp check_break

; ---- Constants and variables ----

op_NUM:
    es lodsw
    mov bx, ax
    es lodsw
    push ax
    push bx
    jmp next
op_SMALL:
    es lodsb
    cbw
    cwd
push_number:                ; DX:AX
    push dx
    push ax
    jmp next
op_TEXT:
    es lodsb
    mov cl, al
    xor ch, ch
    call new_text           ; DI
    push di
    push ds
    mov dx, [texts]
    mov ax, es
    mov ds, ax
    mov es, dx
    mov al, cl
    stosb
    rep movsb
    mov es, ax
    push ds
    pop es
    pop ds
    jmp next

new_text:                   ; CX = length: DI = place for it. Changes BX.
    mov di, [temp]
    mov bx, di
    add bx, cx
    inc bx
    cmp bx, TEMPS
    ja .full
    mov [temp], bx
    ret
.full:
    mov dx, msg_formula
    jmp run_error

op_LDN:
    es lodsw
    mov bx, ax
    push word [bx+2]
    push word [bx]
    jmp next
op_STN:
    es lodsw
    mov bx, ax
    pop word [bx]
    pop word [bx+2]
    jmp next
op_LDT:
    es lodsw
    mov bx, ax
    push word [bx]
    jmp next
op_STT:
    es lodsw
    mov di, ax
    pop bx
    mov ax, [di]
    push di
    call store_text
    pop di
    mov [di], ax
    jmp next

store_text:                 ; BX = text, AX = where the variable has its old one: AX = where it is now
    push si
    push ds
    push es
    mov cx, [texts]
    mov es, cx
    mov cl, [es:bx]
    test ax, ax
    jz .fresh
    mov di, ax
    cmp cl, [es:di-1]       ; the room it has
    jbe .copy
    push bx
    push cx
    mov al, [es:di-1]
    call text_class         ; back to the free ones
    mov ax, [free_texts+bx]
    mov [es:di], ax
    mov [free_texts+bx], di
    pop cx
    pop bx
.fresh:
    xor ax, ax
    test cl, cl
    jz .done
    push bx
    mov al, cl
    call text_class         ; BX = twice the class, AL = its room
    mov di, [free_texts+bx]
    test di, di
    jz .grow
    push word [es:di]
    pop word [free_texts+bx]
    jmp .have
.grow:
    mov di, [text_top]
    inc di
    push ax
    xor ah, ah
    add ax, di
    inc ax
    cmp ax, TEXT_SIZE-1
    ja .full
    mov [text_top], ax
    pop ax
.have:
    mov [es:di-1], al
    pop bx
.copy:
    mov ax, di
    mov si, bx
    push es
    pop ds
    xor ch, ch
    inc cx
    rep movsb
.done:
    pop es
    pop ds
    pop si
    ret
.full:
    mov ax, cs
    mov ds, ax
    mov dx, msg_texts
    jmp run_error

text_class:                 ; AL = length: AL = 15, 31, 63, 127 or 255; BX = 0, 2, ...
    xor bx, bx
    mov ah, 15
.next:
    cmp al, ah
    jbe .found
    shl ah, 1
    inc ah
    inc bx
    inc bx
    jmp .next
.found:
    mov al, ah
    ret

; Fields: a variable has where its elements are, and how many there are in both directions.
element:                    ; the code has the slot and how many indexes. DI = place in the segment [fields]; BP = size
    es lodsw
    mov bx, ax
    es lodsb
    pop dx                  ; our return address
    mov cl, al
    xor ax, ax
    cmp cl, 2
    jb .one
    pop ax
    pop cx
    test cx, cx
    jnz .wrong
.one:
    pop di
    pop cx
    test cx, cx
    jnz .wrong
    push dx
    cmp word [bx+2], 0
    jne .there
    push ax                 ; without DIM up to 10
    push di
    mov word [bx+2], 11
    mov word [bx+4], 1
    cmp byte [es:si-1], 2
    jb .small
    mov word [bx+4], 11
.small:
    call make_field
    pop di
    pop ax
.there:
    cmp di, [bx+2]
    jae .wrong
    cmp ax, [bx+4]
    jae .wrong
    mul word [bx+2]
    add di, ax
    shl di, 1
    cmp bp, 4
    jb .words
    shl di, 1
.words:
    add di, [bx]
    ret
.wrong:
    mov dx, msg_index
    jmp run_error

make_field:                 ; BX = slot with its size, BP = bytes for each. Everything is 0.
    push si
    mov ax, [bx+2]
    mul word [bx+4]
    jc .full
    mul bp
    jc .full
    mov di, [fields_top]
    mov [bx], di
    mov cx, ax
    add ax, di
    jc .full
    cmp ax, [fields_end]
    ja .full
    mov [fields_top], ax
    push es
    mov es, [fields]
    xor ax, ax
    shr cx, 1
    rep stosw
    pop es
    pop si
    ret
.full:
    mov dx, msg_fields
    jmp run_error

op_LDNA:
    mov bp, 4
    call element
    mov ds, [fields]
    push word [di+2]
    push word [di]
    push cs
    pop ds
    jmp next
op_STNA:
    pop word [value]
    pop word [value+2]
    mov bp, 4
    call element
    mov ax, [value]
    mov dx, [value+2]
    mov ds, [fields]
    mov [di], ax
    mov [di+2], dx
    push cs
    pop ds
    jmp next
op_LDTA:
    mov bp, 2
    call element
    mov ds, [fields]
    push word [di]
    push cs
    pop ds
    jmp next
op_STTA:
    pop word [value]
    mov bp, 2
    call element
    push di
    mov ds, [fields]
    mov ax, [di]
    push cs
    pop ds
    mov bx, [value]
    call store_text
    pop di
    mov ds, [fields]
    mov [di], ax
    push cs
    pop ds
    jmp next
op_DIM:                     ; slot, how many sizes, bytes for each
    es lodsw
    mov bx, ax
    cmp word [bx+2], 0
    mov dx, msg_twice
    jne run_error
    es lodsw
    mov cx, ax
    mov ax, 0
    cmp cl, 2
    jb .one
    pop ax
    pop dx
    test dx, dx
    jnz .wrong
.one:
    inc ax
    mov [bx+4], ax
    pop ax
    pop dx
    test dx, dx
    jnz .wrong
    inc ax
    jz .wrong
    mov [bx+2], ax
    mov cl, ch
    xor ch, ch
    mov bp, cx
    call make_field
    jmp next
.wrong:
    mov dx, msg_index
    jmp run_error

; ---- Where it goes on ----

op_JZ:
    pop ax
    pop dx
    or ax, dx
    jz op_JMP
    inc si
    inc si
    jmp next
op_JMP:
    mov si, [es:si]
    jmp next
op_GOSUB:
    es lodsw
    mov bx, [gosubs]
    cmp bx, 2*64
    mov dx, msg_deep
    jae run_error
    mov [returns+bx], si
    add word [gosubs], 2
    mov si, ax
    jmp next
op_RETURN:
    mov bx, [gosubs]
    test bx, bx
    mov dx, msg_return
    jz run_error
    dec bx
    dec bx
    mov [gosubs], bx
    mov si, [returns+bx]
    jmp next
op_FORNEXT:                 ; variable, limit and step, the beginning
    es lodsw
    mov di, ax
    es lodsw
    mov bx, ax
    mov ax, [bx+4]
    mov dx, [bx+6]
    add [di], ax
    adc [di+2], dx
    jo .over
    mov si, [es:si]
    jmp next
.over:                      ; it cannot be reached
    mov si, [es:si]
    add si, 5               ; the exit of FORTEST
    jmp op_JMP
op_FORTEST:                 ; variable, limit and step, the exit
    es lodsw
    mov di, ax
    es lodsw
    mov bx, ax
    mov ax, [di]
    mov dx, [di+2]
    test byte [bx+7], 80h
    jnz .down
    sub ax, [bx]
    sbb dx, [bx+2]
    jl .in
    or ax, dx
    jz .in
    jmp op_JMP
.down:
    sub ax, [bx]
    sbb dx, [bx+2]
    jl op_JMP
.in:
    inc si
    inc si
    jmp next

; ---- Numbers ----

%macro TWO 0                ; DX:AX and CX:BX
    pop bx
    pop cx
    pop ax
    pop dx
%endmacro

op_ADD:
    TWO
    add ax, bx
    adc dx, cx
    jmp push_number
op_SUB:
    TWO
    sub ax, bx
    sbb dx, cx
    jmp push_number
op_AND:
    TWO
    and ax, bx
    and dx, cx
    jmp push_number
op_OR:
    TWO
    or ax, bx
    or dx, cx
    jmp push_number
op_XOR:
    TWO
    xor ax, bx
    xor dx, cx
    jmp push_number
op_NOT:
    pop ax
    pop dx
    not ax
    not dx
    jmp push_number
op_NEG:
    pop ax
    pop dx
    call negate
    jmp push_number
negate:
    not dx
    neg ax
    sbb dx, -1
    ret
op_ABS:
    pop ax
    pop dx
    test dx, dx
    jns push_number
    call negate
    jmp push_number
op_SGN:
    pop ax
    pop dx
    or ax, dx
    jz push_number
    mov ax, 1
    test dx, dx
    mov dx, 0
    jns push_number
    neg ax
    dec dx
    jmp push_number
op_MUL:
    TWO
    mov di, ax
    mov ax, dx
    mul bx
    xchg ax, cx             ; the high half so far; AX = the other high word
    mul di
    add cx, ax
    mov ax, di
    mul bx
    add dx, cx
    jmp push_number
op_DIV:
    TWO
    mov di, dx
    xor di, cx
    push di
    call divide
    pop di
    test di, di
    jns push_number
    call negate
    jmp push_number
op_MOD:
    TWO
    push dx
    call divide
    mov ax, [remains]
    mov dx, [remains+2]
    pop di
    test di, di
    jns push_number
    call negate
    jmp push_number

divide:                     ; the sizes of DX:AX and CX:BX: DX:AX, and [remains]
    test dx, dx
    jns .first
    call negate
.first:
    test cx, cx
    jns .second
    xchg ax, bx
    xchg dx, cx
    call negate
    xchg ax, bx
    xchg dx, cx
.second:
    test cx, cx
    jnz .long
    test bx, bx
    jz .zero
divide_by:                  ; by BX
    mov cx, ax
    mov ax, dx
    xor dx, dx
    div bx
    xchg ax, cx
    div bx
    mov [remains], dx
    mov word [remains+2], 0
    mov dx, cx
    ret
.zero:
    mov dx, msg_zero
    jmp run_error
divide.zero equ divide_by.zero
divide.long:                ; the answer has 16 bits then
    push si
    push bp
    mov si, dx              ; DI:SI = what is left, AX gets the answer
    xor di, di
    mov bp, 16
.bit:
    shl ax, 1
    rcl si, 1
    rcl di, 1
    cmp di, cx
    jb .no
    ja .yes
    cmp si, bx
    jb .no
.yes:
    sub si, bx
    sbb di, cx
    inc ax
.no:
    dec bp
    jnz .bit
    mov [remains], si
    mov [remains+2], di
    xor dx, dx
    pop bp
    pop si
    ret

%macro COMPARE 2            ; name, jump when true
op_%1:
    call compare
    %2 yes
    jmp no
%endmacro
no:
    xor ax, ax
    push ax
    push ax
    jmp next
yes:
    mov ax, -1
    push ax
    push ax
    jmp next
compare:                    ; flags as of a comparison with a sign
    pop di
    TWO
    push di
    cmp dx, cx
    jne .done
    cmp ax, bx
    je .done
    mov ax, 1               ; below or above as less or greater
    ja .above
    neg ax
.above:
    cmp ax, 0
.done:
    ret
    COMPARE EQ, je
    COMPARE NE, jne
    COMPARE LT, jl
    COMPARE GT, jg
    COMPARE LE, jle
    COMPARE GE, jge
compare_texts:
    pop dx
    pop di
    pop bx
    push dx
    push si
    push ds
    push es
    mov ax, [texts]
    mov ds, ax
    mov es, ax
    mov si, bx
    mov al, [si]
    mov ah, [di]
    inc si
    inc di
    mov cl, al
    cmp al, ah
    jbe .shorter
    mov cl, ah
.shorter:
    xor ch, ch
    jcxz .lengths
    repe cmpsb
    jne .done
.lengths:
    cmp al, ah
.done:
    pop es
    pop ds
    pop si
    ret
%macro COMPARE_TEXTS 2
op_%1:
    call compare_texts
    %2 yes
    jmp no
%endmacro
    COMPARE_TEXTS TEQ, je
    COMPARE_TEXTS TNE, jne
    COMPARE_TEXTS TLT, jb
    COMPARE_TEXTS TGT, ja
    COMPARE_TEXTS TLE, jbe
    COMPARE_TEXTS TGE, jae

op_RND:                     ; from 1 to the number
    pop bx
    pop cx
    test cx, cx
    js .one
    mov ax, bx
    or ax, cx
    jz .one
    push bx
    push cx
    call random
    mov bx, ax
    push bx
    call random
    pop dx
    and dh, 7Fh
    pop cx
    pop bx
    call divide
    mov ax, [remains]
    mov dx, [remains+2]
    add ax, 1
    adc dx, 0
    jmp push_number
.one:
    mov ax, 1
    xor dx, dx
    jmp push_number
random:                     ; AX. The seed times 69069 and 1
    cmp byte [seeded], 0
    jne .seeded
    mov byte [seeded], 1
    xor ah, ah
    int 1Ah
    mov [seed], dx
.seeded:
    mov ax, [seed]
    mov bx, 0DCDh
    mul bx
    mov cx, dx
    mov di, ax
    mov ax, [seed+2]
    mul bx
    add cx, ax
    add cx, [seed]          ; 69069 = 10DCDh
    add di, 1
    adc cx, 0
    mov [seed], di
    mov [seed+2], cx
    mov ax, cx
    ret
op_RANDOMIZE:
    pop word [seed]
    pop word [seed+2]
    mov byte [seeded], 1
    jmp next

; ---- Texts ----

pop_text:                   ; BX = where it is, CX = its length
    pop di
    pop bx
    push di
    push ds
    mov ds, [texts]
    mov cl, [bx]
    xor ch, ch
    pop ds
    ret

op_LEN:
    call pop_text
    mov ax, cx
    xor dx, dx
    jmp push_number
op_ASC:
    call pop_text
    xor ax, ax
    jcxz .done
    push ds
    mov ds, [texts]
    mov al, [bx+1]
    pop ds
.done:
    xor dx, dx
    jmp push_number
op_CAT:
    pop dx                  ; the second one
    pop bx
    push si
    push ds
    push es
    mov es, [texts]
    mov cl, [es:bx]
    xor ch, ch
    mov di, dx
    mov al, [es:di]
    xor ah, ah
    push ax
    add cx, ax
    cmp cx, 255
    ja .long
    push bx
    call new_text
    pop bx
    pop ax
    push di
    push es
    pop ds
    mov [di], cl
    inc di
    sub cx, ax
    mov si, bx
    inc si
    rep movsb
    mov si, dx
    inc si
    mov cx, ax
    rep movsb
    pop di
    pop es
    pop ds
    pop si
    push di
    jmp next
.long:
    mov dx, msg_long
    jmp run_error
op_CHR:
    pop ax
    pop dx
one_letter:                 ; AL as a text
    push ax
    mov cx, 1
    call new_text
    pop ax
    push di
    push ds
    mov ds, [texts]
    mov byte [di], 1
    mov [di+1], al
    pop ds
    jmp next

pop_count:                  ; AX = a number from 0 to 255
    pop di
    pop ax
    pop dx
    push di
    test dx, dx
    js .less
    jnz .more
    cmp ax, 255
    jbe .done
.more:
    mov ax, 255
    ret
.less:
    xor ax, ax
.done:
    ret

op_LEFT:
    call pop_count
    mov dx, 1
    jmp part
op_RIGHT:
    call pop_count
    pop bx
    push bx
    push ds
    mov ds, [texts]
    mov dl, [bx]
    pop ds
    xor dh, dh
    inc dx
    sub dx, ax
    jg part
    mov dx, 1
    jmp part
op_MID:
    call pop_count
    push ax
    pop bp
    call pop_count
    mov dx, ax
    mov ax, bp
    test dx, dx
    jnz part
    inc dx
part:                       ; up to AX letters from the letter DX on
    call pop_text
    mov di, cx
    inc di
    sub di, dx              ; how many there are
    jns .some
    xor di, di
.some:
    cmp ax, di
    jbe .fits
    mov ax, di
.fits:
    mov cx, ax
    push bx
    push dx
    call new_text
    pop dx
    pop bx
    push di
    push si
    push ds
    push es
    mov ax, [texts]
    mov ds, ax
    mov es, ax
    mov al, cl
    stosb
    mov si, bx
    add si, dx
    rep movsb
    pop es
    pop ds
    pop si
    jmp next
op_INSTR:                   ; where the second is in the first, or 0
    pop dx
    call pop_text
    push si
    push ds
    push es
    mov ax, [texts]
    mov ds, ax
    mov es, ax
    mov si, dx
    mov al, [si]
    xor ah, ah
    sub cx, ax
    inc cx                  ; so many places
    mov dx, si
    mov bp, 1
    jle .none
.place:
    push cx
    mov di, bx
    add di, bp
    mov si, dx
    lodsb
    mov cl, al
    xor ch, ch
    cmp al, al
    repe cmpsb
    pop cx
    je .found
    inc bp
    loop .place
.none:
    xor bp, bp
.found:
    pop es
    pop ds
    pop si
    mov ax, bp
    xor dx, dx
    jmp push_number
op_UCASE:
    mov bp, 'a'*256+'z'
    jmp case
op_LCASE:
    mov bp, 'A'*256+'Z'
case:
    call pop_text
    push bx
    call new_text
    pop bx
    push di
    push si
    push ds
    push es
    mov ax, [texts]
    mov ds, ax
    mov es, ax
    mov si, bx
    movsb
    mov dx, bp
    jcxz .done
.next:
    lodsb
    cmp al, dh
    jb .keep
    cmp al, dl
    ja .keep
    xor al, 20h
.keep:
    stosb
    loop .next
.done:
    pop es
    pop ds
    pop si
    jmp next
op_SPACE:
    mov al, ' '
    jmp letters
op_STRING:                  ; so many, letter
    call pop_text
    push ds
    mov ds, [texts]
    mov al, [bx+1]
    pop ds
letters:                    ; AL so often
    mov bp, ax
    call pop_count
    mov cx, ax
    call new_text
    push di
    push es
    mov es, [texts]
    mov al, cl
    stosb
    mov ax, bp
    rep stosb
    pop es
    jmp next

to_digits:                  ; DX:AX to DS:DI, with the length in front. Changes all but SI and BP
    push es
    push ds
    pop es
    push si
    push di
    inc di
    test dx, dx
    jns .plus
    call negate
    mov byte [di], '-'
    inc di
.plus:
    mov bx, 10
    xor si, si
.digit:
    call divide_by
    push word [remains]
    inc si
    mov cx, ax
    or cx, dx
    jnz .digit
.show:
    pop ax
    add al, '0'
    stosb
    dec si
    jnz .show
    mov ax, di
    pop di
    sub ax, di
    dec ax
    mov [di], al
    pop si
    pop es
    ret
op_STR:
    pop ax
    pop dx
    mov di, digits
    call to_digits
push_digits:                ; what is in `digits` as a text
    mov bx, digits
push_own:                   ; what is at DS:BX as a text
    mov cl, [bx]
    xor ch, ch
    push bx
    call new_text
    pop bx
    push di
    push si
    push es
    mov es, [texts]
    mov si, bx
    inc cx
    rep movsb
    pop es
    pop si
    jmp next
op_HEX:
    pop ax
    pop dx
    push es
    push ds
    pop es
    mov di, digits+1
    mov bx, dx
    call .word
    mov bx, ax
    call .word
    pop es
    cmp di, digits+1
    jne .some
    mov byte [di], '0'
    inc di
.some:
    sub di, digits+1
    mov ax, di
    mov [digits], al
    jmp push_digits
.word:
    push ax
    mov dl, 4
.next:
    mov cl, 4
    rol bx, cl
    mov al, bl
    and al, 15
    jnz .store
    cmp di, digits+1
    je .skip                ; no zeros in front
.store:
    add al, 90h
    daa
    adc al, 40h
    daa
    stosb
.skip:
    dec dl
    jnz .next
    pop ax
    ret
op_VAL:                     ; reads as far as it is a number
    call pop_text
    push si
    push ds
    mov ds, [texts]
    lea si, [bx+1]
    mov bx, cx
    xor ax, ax
    xor dx, dx
    xor bp, bp              ; the sign
.blank:
    test bx, bx
    jz .end
    cmp byte [si], ' '
    jne .sign
    inc si
    dec bx
    jmp .blank
.sign:
    cmp byte [si], '-'
    jne .digit
    inc bp
.skip:
    inc si
    dec bx
.digit:
    test bx, bx
    jz .end
    mov cl, [si]
    sub cl, '0'
    jb .end
    cmp cl, 9
    ja .end
    xor ch, ch
    push cx                 ; times 10
    mov di, ax
    mov cx, dx
    shl ax, 1
    rcl dx, 1
    shl ax, 1
    rcl dx, 1
    add ax, di
    adc dx, cx
    shl ax, 1
    rcl dx, 1
    pop cx
    add ax, cx
    adc dx, 0
    jmp .skip
.end:
    test bp, bp
    jz .plus
    call negate
.plus:
    pop ds
    pop si
    jmp push_number

; ---- The computer ----

op_INKEY:
    mov ah, 1
    int 16h
    jnz .key
    cmp byte [since_key], 3 ; nothing but waiting: the processor may rest
    ja .busy
    hlt
.busy:
    mov byte [since_key], 0
    xor ax, ax
    push ax
    jmp next
.key:
    xor ah, ah
    int 16h
    mov byte [since_key], 0
    test al, al
    jz .special
    cmp al, 0E0h
    jne one_letter
.special:                   ; two letters, the second one is its scan code
    push ax
    mov cx, 2
    call new_text
    pop ax
    push di
    push ds
    mov ds, [texts]
    mov byte [di], 2
    mov byte [di+1], 0
    mov [di+2], ah
    pop ds
    jmp next
op_TIMER:                   ; seconds of the day
    push si
    mov ah, 2Ch
    int 21h
    mov al, ch
    mov bl, 60
    mul bl
    xor ch, ch
    add ax, cx
    mov bl, dh
    mov cx, 60
    mul cx
    xor bh, bh
    add ax, bx
    adc dx, 0
    pop si
    jmp push_number
op_TICKS:
    push ds
    mov ax, 40h
    mov ds, ax
    cli
    mov ax, [6Ch]
    mov dx, [6Eh]
    sti
    pop ds
    jmp push_number
op_INP:
    pop dx
    pop ax
    in al, dx
    xor ah, ah
    xor dx, dx
    jmp push_number
op_OUT:
    pop ax
    pop dx
    pop dx
    pop bx
    out dx, al
    jmp next
op_PEEK:                    ; segment, address
    pop bx
    pop ax
    pop dx
    pop ax
    push ds
    mov ds, dx
    mov al, [bx]
    pop ds
    xor ah, ah
    xor dx, dx
    jmp push_number
op_POKE:
    pop ax
    pop dx
    pop bx
    pop dx
    pop dx
    pop cx
    push ds
    mov ds, dx
    mov [bx], al
    pop ds
    jmp next
op_TIMES:
    mov ah, 2Ch
    int 21h
    mov bl, dh
    mov di, digits
    mov byte [di], 8
    inc di
    mov al, ch
    call two_digits
    mov al, ':'
    call .mark
    mov al, cl
    call two_digits
    mov al, ':'
    call .mark
    mov al, bl
    call two_digits
    jmp push_digits
.mark:
    mov [di], al
    inc di
    ret
op_DATES:
    mov ah, 2Ah
    int 21h
    mov di, digits
    mov byte [di], 10
    inc di
    mov al, dh
    call two_digits
    mov al, '-'
    call op_TIMES.mark
    mov al, dl
    call two_digits
    mov al, '-'
    call op_TIMES.mark
    mov ax, cx
    mov cl, 100
    div cl
    push ax
    call two_digits
    pop ax
    mov al, ah
    call two_digits
    jmp push_digits
two_digits:
    aam
    xchg al, ah
    add ax, 3030h
    mov [di], ax
    inc di
    inc di
    ret
op_COMMAND:
    mov bx, command
    jmp push_own

op_SOUND:                   ; frequency, ticks
    pop cx
    pop ax
    pop bx
    pop dx
    test dx, dx
    jnz .wait
    cmp bx, 19
    jb .wait
    mov ax, 34DDh
    mov dx, 12h
    div bx
    mov bx, ax
    mov al, 0B6h
    out 43h, al
    mov al, bl
    out 42h, al
    mov al, bh
    out 42h, al
    in al, 61h
    or al, 3
    out 61h, al
.wait:
    call wait_ticks
    call silence
    jmp next
op_BEEP:
    mov al, 7
    mov ah, 14
    int 10h
    jmp next
silence:
    in al, 61h
    and al, 0FCh
    out 61h, al
    ret
op_SLEEP:                   ; seconds
    pop ax
    pop dx
    mov bx, 91              ; 18.2 = 91 / 5
    mul bx
    mov bx, 5
    div bx
    mov cx, ax
    jmp pause
op_PAUSE:
    pop cx
    pop dx
pause:
    call show_cursor
    call wait_ticks
    jmp next
wait_ticks:                 ; CX
    push ds
    mov ax, 40h
    mov ds, ax
    mov bx, [6Ch]
    pop ds
.next:
    push ds
    mov ds, ax
    mov dx, [6Ch]
    pop ds
    sub dx, bx
    cmp dx, cx
    jae .done
    call wait_a_bit
    jmp .next
.done:
    ret

; ---- The screen ----

look_at_screen:
    push ds
    mov ax, 40h
    mov ds, ax
    mov ah, [49h]
    mov bl, [4Ah]
    mov bh, [84h]
    mov dx, [50h]
    pop ds
    mov [mode], ah
    mov [columns], bl
    mov [row], dh
    mov [column], dl
    test bh, bh
    jnz .rows
    mov bh, 24
.rows:
    mov [last_row], bh
    mov word [screen], 0B800h
    cmp ah, 7
    jne .done
    mov word [screen], 0B000h
.done:
    ret

put:                        ; AL to the screen or a file
    cmp byte [to_file], 0
    jne put_file
put_screen:                 ; keeps all registers
    push ax
    push bx
    push cx
    push dx
    push es
    cmp al, 13
    je .start
    cmp al, 10
    je .down
    cmp al, 8
    je .back
    cmp al, 7
    je .bell
    mov bl, [column]
    cmp bl, [columns]
    jb .fits
    mov byte [column], 0
    push ax
    call .lower
    pop ax
.fits:
    mov ah, [mode]
    cmp ah, 7
    je .direct
    cmp ah, 4
    jae .graphics
.direct:
    push ax
    mov al, [row]
    mul byte [columns]
    mov bl, [column]
    xor bh, bh
    add bx, ax
    shl bx, 1
    pop ax
    mov ah, [colour]
    mov es, [screen]
    mov [es:bx], ax
    inc byte [column]
    jmp .done
.graphics:
    push ax
    call show_cursor
    pop ax
    mov bl, [colour]
    and bl, 0Fh
    cmp byte [mode], 6
    ja .colours
    and bl, 3
    jnz .colours
    inc bl
.colours:
    xor bh, bh
    mov cx, 1
    mov ah, 9
    int 10h
    inc byte [column]
    jmp .done
.start:
    mov byte [column], 0
    jmp .done
.back:
    cmp byte [column], 0
    je .done
    dec byte [column]
    jmp .done
.bell:
    mov ah, 14
    int 10h
    jmp .done
.down:
    call .lower
.done:
    pop es
    pop dx
    pop cx
    pop bx
    pop ax
    ret
.lower:
    mov al, [row]
    cmp al, [last_row]
    jae .scroll
    inc byte [row]
    ret
.scroll:
    mov dh, al
    mov dl, [columns]
    dec dx
    mov ax, 601h
clear_rows:
    push bp                 ; some BIOSes change it
    xor cx, cx
    mov bh, [colour]
    cmp byte [mode], 7
    je .text
    cmp byte [mode], 4
    jb .text
    xor bh, bh
.text:
    int 10h
    pop bp
    ret

new_line:
    mov al, 13
    call put
    mov al, 10
    jmp put

hide_cursor:                ; while a program runs
    mov cx, 2000h
    jmp set_cursor
cursor_on:
    mov cx, 0607h
    cmp byte [mode], 7
    jne set_cursor
    mov cx, 0B0Ch
set_cursor:
    push ax
    push bx
    mov ah, 1
    mov al, [mode]
    int 10h
    pop bx
    pop ax
    ret

show_cursor:
    push bx
    mov dh, [row]
    mov dl, [column]
    cmp dl, [columns]
    jb .in
    dec dl
.in:
    xor bh, bh
    mov ah, 2
    int 10h
    pop bx
    ret

op_OUTPUT:
    call pop_file
    cmp byte [f_kind+bx], 2
    jae .good
    mov dx, msg_not_out
    jmp run_error
.good:
    mov [to_file], bl
    jmp next
op_PRN:
    pop ax
    pop dx
    mov di, digits
    call to_digits
    mov bx, digits
    mov cl, [bx]
    xor ch, ch
    jmp show_text
op_PRT:
    call pop_text
    push es
    mov es, [texts]
    jcxz shown
.next:
    inc bx
    mov al, [es:bx]
    call put
    loop .next
shown:
    pop es
    jmp next
show_text:                  ; CX letters behind BX
    jcxz .done
.next:
    inc bx
    mov al, [bx]
    call put
    loop .next
.done:
    jmp next
op_TAB:                     ; to the next of the columns 14, 28, ...
    mov al, ' '
    call put
    cmp byte [to_file], 0
    jne next
    mov al, [column]
    xor ah, ah
    mov bl, 14
    div bl
    test ah, ah
    jnz op_TAB
    jmp next
op_CRLF:
    call new_line
    cmp byte [to_file], 0
    jne next
    call show_cursor
    jmp next
op_CLS:
    xor al, al
    mov ah, 6
    mov dh, [last_row]
    mov dl, [columns]
    dec dx
    call clear_rows
    mov word [row], 0       ; and the column
    call show_cursor
    jmp next
op_LOCATE:                  ; row, column, both from 1
    call pop_count
    mov cl, al
    call pop_count
    test al, al
    jz .row
    dec al
    cmp al, [last_row]
    jbe .row_ok
    mov al, [last_row]
.row_ok:
    mov [row], al
.row:
    test cl, cl
    jz .column
    dec cl
    cmp cl, [columns]
    jae .column
    mov [column], cl
.column:
    call show_cursor
    jmp next
op_COLOR:                   ; letters, paper
    pop ax
    pop dx
    mov cl, 4
    shl al, cl
    and al, 70h
    mov dl, al
    pop ax
    pop cx
    mov cl, al
    and al, 0Fh
    or dl, al
    and cl, 10h             ; 16 more blinks
    shl cl, 1
    shl cl, 1
    shl cl, 1
    or dl, cl
    mov [colour], dl
    jmp next
op_SCREEN:                  ; 0 text, 1 with 4 colours, 2 fine, 13 with 256 on VGA
    pop ax
    pop dx
    mov bl, 3
    test al, al
    jz .set
    mov bl, 4
    cmp al, 1
    je .set
    mov bl, 6
    cmp al, 2
    je .set
    mov bl, 13h
    cmp al, 13
    jne .wrong
.set:
    cmp byte [mode], 7      ; a green card can only show text
    jne .colours
    cmp bl, 3
    jne .wrong
    mov bl, 7
.colours:
    mov al, bl
    xor ah, ah
    push bx
    int 10h
    call look_at_screen
    pop bx
    cmp bl, [mode]
    jne .wrong
    mov byte [last_row], 24
    mov byte [colour], 7
    jmp next
.wrong:
    mov dx, msg_screen
    jmp run_error

text_again:                 ; after a picture, when somebody has seen it
    mov al, [mode]
    cmp al, 4
    jb .done
    cmp al, 7
    je .done
    xor ah, ah
    int 16h
    mov ax, 3
    int 10h
    call look_at_screen
    mov byte [colour], 7
.done:
    ret

op_PSET:                    ; x, y, colour
    pop ax
    pop dx
    mov [dot], al
    pop dx
    pop ax
    pop cx
    pop ax
    call plot
    jmp next
op_POINT:
    pop dx
    pop ax
    pop cx
    pop ax
    call dot_place
    mov ax, -1
    jc .show
    xor bh, bh
    mov ah, 13
    int 10h
    xor ah, ah
.show:
    cwd
    jmp push_number

dot_place:                  ; carry when CX, DX is not on the screen
    cmp byte [mode], 7
    je .no
    cmp byte [mode], 4
    jb .no
    cmp dx, 200
    jae .no
    mov ax, 320
    cmp byte [mode], 6
    jne .width
    shl ax, 1
.width:
    cmp cx, ax
    cmc
    ret
.no:
    stc
    ret

plot:                       ; CX, DX in the colour [dot]. Keeps CX, DX, SI, DI, BP
    call dot_place
    jc .done
    push es
    push cx
    push dx
    push di
    cmp byte [mode], 13h
    je .bytes
    mov ax, 0B800h
    mov es, ax
    mov ax, dx              ; rows in turns in two halves
    shr ax, 1
    sbb di, di
    and di, 2000h
    mov bl, 80
    mul bl
    add di, ax
    mov bx, cx
    cmp byte [mode], 6
    je .fine
    shr bx, 1
    shr bx, 1
    add di, bx
    and cl, 3
    shl cl, 1
    mov al, 0C0h
    shr al, cl
    not al
    mov ah, [dot]
    and ah, 3
    ror ah, 1
    ror ah, 1
    shr ah, cl
    jmp .store
.fine:
    shr bx, 1
    shr bx, 1
    shr bx, 1
    add di, bx
    and cl, 7
    mov al, 80h
    shr al, cl
    not al
    mov ah, [dot]
    and ah, 1
    ror ah, 1
    shr ah, cl
.store:
    and al, [es:di]
    or al, ah
    mov [es:di], al
    jmp .stored
.bytes:
    mov ax, 0A000h
    mov es, ax
    mov ax, 320
    mul dx
    add ax, cx
    mov di, ax
    mov al, [dot]
    mov [es:di], al
.stored:
    pop di
    pop dx
    pop cx
    pop es
.done:
    ret

op_LINE:                    ; x1, y1, x2, y2, colour; the code says 0 line, 1 box, 2 full box
    es lodsb
    mov [kind], al
    pop ax
    pop dx
    mov [dot], al
    pop word [y2]
    pop ax
    pop word [x2]
    pop ax
    pop word [y1]
    pop ax
    pop word [x1]
    pop ax
    push si
    cmp byte [kind], 0
    je .line
    mov dx, [y1]            ; the smaller ones first
    cmp dx, [y2]
    jle .y
    xchg dx, [y2]
    mov [y1], dx
.y:
    mov cx, [x1]
    cmp cx, [x2]
    jle .x
    xchg cx, [x2]
    mov [x1], cx
.x:
    mov dx, [y1]
.row:
    mov cx, [x1]
    cmp byte [kind], 2
    je .full
    cmp dx, [y1]
    je .full
    cmp dx, [y2]
    je .full
    call plot
    mov cx, [x2]
    call plot
    jmp .row_done
.full:
    call plot
    inc cx
    cmp cx, [x2]
    jle .full
.row_done:
    inc dx
    cmp dx, [y2]
    jle .row
    pop si
    jmp next
.line:
    mov cx, [x1]
    mov dx, [y1]
    mov si, 1
    mov ax, [x2]
    sub ax, cx
    jns .right
    neg ax
    neg si
.right:
    mov [width], ax
    mov di, 1
    mov bp, [y2]
    sub bp, dx
    jns .down
    neg bp
    neg di
.down:
    mov [height], bp
    sub ax, bp
    mov bp, ax              ; the error
.dot:
    call plot
    cmp cx, [x2]
    jne .more
    cmp dx, [y2]
    je .end
.more:
    mov ax, bp
    shl ax, 1
    mov bx, [height]
    neg bx
    cmp ax, bx
    jle .same_x
    sub bp, [height]
    add cx, si
.same_x:
    cmp ax, [width]
    jge .dot
    add bp, [width]
    add dx, di
    jmp .dot
.end:
    pop si
    jmp next

op_CIRCLE:                  ; x, y, radius, colour
    pop ax
    pop dx
    mov [dot], al
    pop di
    pop ax
    pop word [y1]
    pop ax
    pop word [x1]
    pop ax
    push si
    xor si, si              ; SI, DI from the centre
    mov bp, 1
    sub bp, di
.next:
    cmp si, di
    jg .end
    call .four
    xchg si, di
    call .four
    xchg si, di
    inc si
    mov ax, si
    test bp, bp
    js .inside
    dec di
    sub ax, di
.inside:
    shl ax, 1
    inc ax
    add bp, ax
    jmp .next
.end:
    pop si
    jmp next
.four:
    mov cx, [x1]
    add cx, si
    mov dx, [y1]
    add dx, di
    call plot
    sub dx, di
    sub dx, di
    call plot
    sub cx, si
    sub cx, si
    call plot
    add dx, di
    add dx, di
    jmp plot

; ---- Keyboard and lines ----

read_line:                  ; a line that somebody types to `input`
    push es
    push cs
    pop es
    mov di, input+1
    call cursor_on
.next:
    call show_cursor
.wait:
    mov ah, 1
    int 16h
    jnz .key
    call wait_a_bit
    jmp .wait
.key:
    call check_break
    xor ah, ah
    int 16h
    cmp al, 13
    je .end
    cmp al, 8
    je .back
    cmp ax, 4800h           ; up: the last line again
    je .again
    cmp al, ' '
    jb .next
    cmp di, input+200
    jae .next
    stosb
    call put_screen
    jmp .next
.back:
    cmp di, input+1
    je .next
    call .erase
    jmp .next
.erase:
    dec di
    cmp byte [column], 0
    jne .same_row
    dec byte [row]
    mov al, [columns]
    mov [column], al
.same_row:
    mov al, 8
    call put_screen
    mov al, ' '
    call put_screen
    mov al, 8
    jmp put_screen
.again:
    cmp di, input+1
    je .copy
    call .erase
    jmp .again
.copy:
    push si
    mov si, last_input
    mov cl, [si]
    inc si
    xor ch, ch
    jcxz .copied
.letter:
    lodsb
    stosb
    call put_screen
    loop .letter
.copied:
    pop si
    jmp .next
.end:
    mov ax, di
    sub ax, input+1
    mov [input], al
    jz .empty
    push si
    mov si, input
    mov di, last_input
    mov cx, 101
    rep movsw
    pop si
.empty:
    push cx
    call hide_cursor
    pop cx
    mov al, 13
    call put_screen
    mov al, 10
    call put_screen
    pop es
    call to_first
    ret

op_ASK:
    es lodsb                ; 1 with a question mark
    test al, al
    jz .plain
    mov al, '?'
    call put_screen
    mov al, ' '
    call put_screen
.plain:
    call read_line
    jmp next
op_READLINE:                ; from a file
    call pop_file
    push es
    push cs
    pop es
    mov di, input+1
.next:
    call get_file
    jc .end
    cmp al, 10
    jne .not_down
    cmp byte [f_return+bx], 0   ; it belongs to the return before it
    mov byte [f_return+bx], 0
    jne .next
    jmp .end
.not_down:
    mov byte [f_return+bx], 0
    cmp al, 13
    je .return
    cmp di, input+255
    ja .end_full
    stosb
    jmp .next
.end_full:
    jmp .next
.return:
    mov byte [f_return+bx], 1
    cmp byte [f_kind+bx], 3 ; the rest of the end of the line; a port would wait for it
    je .end
    mov byte [f_return+bx], 0
    call get_file
    jc .end
    cmp al, 10
    je .end
    dec byte [f_place+bx]
.end:
    mov ax, di
    sub ax, input+1
    mov [input], al
    call to_first
    pop es
    jmp next
to_first:                   ; the first field is the next one
    mov al, [input]
    xor ah, ah
    add ax, input+1
    mov [input_end], ax
    mov word [field], input+1
    ret
op_WHOLE:
    mov bx, input
    jmp push_own
op_FIELD:                   ; up to the next comma
    mov bx, [field]
    mov dx, [input_end]
.blank:
    cmp bx, dx
    jae .there
    cmp byte [bx], ' '
    jne .there
    inc bx
    jmp .blank
.there:
    mov di, bx
    cmp bx, dx
    jae .end
    cmp byte [bx], '"'
    jne .next
    inc bx
    mov di, bx
.quoted:
    cmp di, dx
    jae .end
    cmp byte [di], '"'
    je .end_quoted
    inc di
    jmp .quoted
.end_quoted:
    mov ax, di
.comma:
    inc di
    cmp di, dx
    jae .cut
    cmp byte [di], ','
    jne .comma
.cut:
    inc di
    mov [field], di
    mov di, ax
    jmp .copy
.next:
    cmp di, dx
    jae .end
    cmp byte [di], ','
    je .end
    inc di
    jmp .next
.end:
    mov ax, di
    inc ax
    mov [field], ax
.copy:
    sub di, bx
    mov ax, di
    mov [bx-1], al          ; the length in front, as others have it: a comma or a blank was there
    dec bx
    jmp push_own

; ---- Files ----

pop_file:                   ; BX = the number of an open one
    pop di
    pop bx
    pop ax
    push di
    test ax, ax
    jnz .wrong
    cmp bx, 1
    jb .wrong
    cmp bx, FILES
    jae .wrong
    ret
.wrong:
    mov dx, msg_number
    jmp run_error

file_buffer:                ; DI, for the file BX
    push ax
    mov al, FILE_BUFFER
    mul bl
    add ax, buffer_files
    mov di, ax
    pop ax
    ret

get_file:                   ; the next letter of BX in AL, or carry at the end. Keeps DI
    cmp byte [f_kind+bx], 3
    je .port
    cmp byte [f_kind+bx], 1
    jne .wrong
    push di
    push dx
    push cx
    mov al, [f_place+bx]
    cmp al, [f_size+bx]
    jb .there
    call file_buffer
    mov dx, di
    mov cx, FILE_BUFFER
    push bx
    shl bx, 1
    mov bx, [f_handle+bx]
    mov ah, 3Fh
    int 21h
    pop bx
    jnc .read
    xor ax, ax
.read:
    mov [f_size+bx], al
    mov byte [f_place+bx], 0
    cmp al, 1
    jb .done
.there:
    call file_buffer
    mov al, [f_place+bx]
    xor ah, ah
    add di, ax
    mov al, [di]
    inc byte [f_place+bx]
    clc
.done:
    pop cx
    pop dx
    pop di
    ret
.port:
    push di
    call port_slot
.wait:
    call receive
    jnc .came
    call wait_a_bit
    jmp .wait
.came:
    pop di
    ret
.wrong:
    mov dx, msg_not_in
    jmp run_error

port_slot:                  ; DI = 0 or 2, for the file BX
    push bx
    shl bx, 1
    mov di, [f_handle+bx]
    pop bx
    ret

put_file:                   ; AL to the file [to_file]. Keeps all registers
    push ax
    push bx
    push cx
    push dx
    push di
    mov bl, [to_file]
    xor bh, bh
    cmp byte [f_kind+bx], 3
    je .port
    push ax
    call file_buffer
    mov al, [f_place+bx]
    xor ah, ah
    add di, ax
    pop ax
    mov [di], al
    inc byte [f_place+bx]
    cmp byte [f_place+bx], FILE_BUFFER
    jb .done
    call flush
    jmp .done
.port:
    call port_slot
    mov dl, al
    call send
.done:
    pop di
    pop dx
    pop cx
    pop bx
    pop ax
    ret

flush:                      ; the file BX
    mov cl, [f_place+bx]
    mov byte [f_place+bx], 0
    xor ch, ch
    jcxz .done
    call file_buffer
    mov dx, di
    push bx
    shl bx, 1
    mov bx, [f_handle+bx]
    mov ah, 40h
    int 21h
    pop bx
    jc .full
    cmp ax, cx
    je .done
.full:
    mov dx, msg_full
    cmp byte [status], 0    ; not again when it closes them
    je run_error
.done:
    ret

op_OPEN:                    ; name, number; the code says 0 input, 1 output, 2 append, 3 nothing
    call pop_file
    cmp byte [f_kind+bx], 0
    mov dx, msg_open
    jne run_error
    es lodsb
    mov [kind], al
    mov ax, bx
    call pop_text
    push si
    push ds
    push es
    push ds
    pop es
    mov ds, [texts]
    lea si, [bx+1]
    mov di, name
    cmp cx, 77
    jbe .short
    mov cx, 77
.short:
    rep movsb
    pop es
    pop ds
    pop si
    mov byte [di], 0
    mov bx, ax
    mov ax, [name]
    and ax, 0DFDFh
    cmp ax, 'CO'
    jne .file
    mov al, [name+2]
    and al, 0DFh
    cmp al, 'M'
    jne .file
    cmp byte [name+4], 0
    je .port
    cmp byte [name+4], ':'
    je .port
.file:
    mov dx, name
    mov ax, 3D00h
    cmp byte [kind], 0
    je .open
    cmp byte [kind], 3
    mov ax, 3D00h
    je .open
    cmp byte [kind], 1
    je .create
    mov ax, 3D01h
    int 21h
    jc .create
    push bx                 ; to its end
    mov bx, ax
    xor cx, cx
    xor dx, dx
    mov ax, 4202h
    int 21h
    mov ax, bx
    pop bx
    clc
    jmp .opened
.create:
    xor cx, cx
    mov ah, 3Ch
.open:
    int 21h
.opened:
    mov dx, msg_no_file
    jc run_error
    push bx
    shl bx, 1
    mov [f_handle+bx], ax
    pop bx
    mov al, 1
    cmp byte [kind], 1
    jb .kind
    cmp byte [kind], 3
    je .kind
    inc ax
.kind:
    mov [f_kind+bx], al
    mov byte [f_place+bx], 0
    mov byte [f_size+bx], 0
    mov byte [f_return+bx], 0
    jmp next
.port:
    mov al, [name+3]
    sub al, '1'
    cmp al, 4
    mov dx, msg_no_port
    jae run_error
    push bx
    mov bl, al
    xor di, di              ; the free one of two
    cmp byte [ports], 0
    je .slot
    inc di
    inc di
    cmp byte [ports+1], 0
    mov dx, msg_ports
    jne run_error
.slot:
    call find_port
    mov dx, msg_no_port
    jc run_error
    mov ax, [base+di]
    cmp di, 0
    je .single
    cmp ax, [base]
    mov dx, msg_open
    je run_error
.single:
    mov word [head+di], 0
    mov word [tail+di], 0
    push si
    call open_port
    pop si
    pop bx
    push bx
    shl bx, 1
    mov [f_handle+bx], di
    pop bx
    shr di, 1
    mov byte [ports+di], 1
    mov al, 3
    jmp .kind

op_CLOSE:
    call pop_file
    call close_file
    jmp next
op_CLOSEALL:
    call close_all
    jmp next
close_all:
    mov bx, 1
.next:
    call close_file
    inc bx
    cmp bx, FILES
    jb .next
    ret
close_file:                 ; BX, kept
    push si
    mov al, [f_kind+bx]
    cmp al, 1
    jb .done
    je .file
    cmp al, 3
    je .port
    call flush
.file:
    push bx
    shl bx, 1
    mov bx, [f_handle+bx]
    mov ah, 3Eh
    int 21h
    pop bx
    jmp .closed
.port:
    push bx
    call port_slot
    mov dx, [base+di]       ; the last letter goes out first
    add dx, 5
.out:
    in al, dx
    test al, 40h
    jz .out
    push di
    call close_port
    pop di
    shr di, 1
    mov byte [ports+di], 0
    pop bx
.closed:
    mov byte [f_kind+bx], 0
.done:
    pop si
    ret

op_EOF:
    call pop_file
    cmp byte [f_kind+bx], 3
    je .port
    cmp byte [f_kind+bx], 1
    jne get_file.wrong
    call get_file
    jc yes
    dec byte [f_place+bx]
    jmp no
.port:
    call port_slot
    mov ax, [head+di]
    cmp ax, [tail+di]
    jne no
    call resting
    jmp yes
op_LOC:                     ; letters that wait at a port
    call pop_file
    cmp byte [f_kind+bx], 3
    jne get_file.wrong
    call port_slot
    mov ax, [tail+di]
    sub ax, [head+di]
    and ax, BUFFER_SIZE-1
    jnz .some
    call resting
    xor ax, ax
.some:
    xor dx, dx
    jmp push_number
resting:                    ; in a loop that does nothing but look
    cmp byte [since_key], 3
    ja .busy
    hlt
.busy:
    mov byte [since_key], 0
    ret
op_INPUTS:                  ; so many letters from a file, or from the keyboard with 0
    pop bx
    pop ax
    call pop_count
    mov cx, ax
    push bx
    call new_text
    pop bx
    push di
    push es
    mov es, [texts]
    mov al, cl
    stosb
    jcxz .done
.next:
    test bx, bx
    jz .key
    cmp bx, FILES
    jae pop_file.wrong
    call get_file
    jnc .store
    mov dx, msg_end
    jmp run_error
.key:
    call check_break
    mov ah, 1
    int 16h
    jnz .there
    hlt
    jmp .key
.there:
    xor ah, ah
    int 16h
.store:
    stosb
    loop .next
.done:
    pop es
    jmp next

; DATA: texts with their lengths, then 0FFh and where the next ones are
op_READ:
    mov bx, [data]
.look:
    test bx, bx
    mov dx, msg_data
    jz run_error
    mov cl, [es:bx]
    inc bx
    cmp cl, 0FFh
    jne .item
    mov bx, [es:bx]
    jmp .look
.item:
    xor ch, ch
    push bx
    call new_text
    pop bx
    push di
    push si
    push ds
    push es
    mov ax, [texts]
    push es
    pop ds
    mov es, ax
    mov si, bx
    mov al, cl
    stosb
    rep movsb
    mov bx, si
    pop es
    pop ds
    pop si
    mov [data], bx
    jmp next
op_RESTORE:                 ; to the first behind a place
    es lodsw
    mov bx, [es:2]
.look:
    test bx, bx
    jz .set
    cmp bx, ax
    jae .set
.skip:
    mov cl, [es:bx]
    inc bx
    xor ch, ch
    cmp cl, 0FFh
    je .next
    add bx, cx
    jmp .skip
.next:
    mov bx, [es:bx]
    jmp .look
.set:
    mov [data], bx
    jmp next

op_SHELL:                   ; a command for DOS
    call pop_text
    push si
    push es
    push ds
    pop es
    mov di, shell_line+1
    mov ax, '/C'
    stosw
    mov al, ' '
    stosb
    cmp cx, 120
    jbe .short
    mov cx, 120
.short:
    push ds
    mov ds, [texts]
    lea si, [bx+1]
    rep movsb
    pop ds
    mov byte [di], 13
    mov ax, di
    sub ax, shell_line+1
    mov [shell_line], al
    call run_shell
    pop es
    pop si
    jmp next

run_shell:                  ; shell_line for COMMAND.COM
    call show_cursor
    call cursor_on
    push ds
    mov ds, [2Ch]
    xor si, si
.variable:
    cmp byte [si], 0
    je .none
    mov di, comspec
    mov cx, 8
    push si
    repe cmpsb
    pop dx
    je .found
    mov si, dx
.skip:
    lodsb
    test al, al
    jnz .skip
    jmp .variable
.none:
    pop ds
    ret
.found:
    mov dx, si              ; the path
    mov ax, ds
    pop ds
    mov [exec_path], dx
    mov [exec_path+2], ax
    mov word [exec_block], 0
    mov word [exec_block+2], shell_line
    mov [exec_block+4], cs
    mov word [exec_block+6], 5Ch
    mov [exec_block+8], cs
    mov word [exec_block+10], 6Ch
    mov [exec_block+12], cs
    push bp
    mov [exec_sp], sp
    push ds
    lds dx, [exec_path]
    mov bx, exec_block
    mov ax, 4B00h
    int 21h
    cli
    mov ax, cs
    mov ss, ax
    mov sp, [cs:exec_sp]
    sti
    push cs
    pop ds
    push cs
    pop es
    cld
    pop bp
    jmp look_at_screen

comspec     db 'COMSPEC='
msg_line    db 'Line $'
msg_colon   db ': $'
msg_memory  db 'BASIC needs 256 KB of free memory.', 13, 10, '$'
msg_stopped db 'Stopped.$'
msg_formula db 'Too many texts in one statement.$'
msg_texts   db 'All texts together are too long.$'
msg_long    db 'A text cannot be longer than 255 letters.$'
msg_index   db 'There is no element with this number.$'
msg_fields  db 'The arrays are too big.$'
msg_twice   db 'This array is there already.$'
msg_deep    db 'GOSUB inside GOSUB too often. Is a RETURN missing?$'
msg_return  db 'RETURN without GOSUB.$'
msg_zero    db 'Nothing can be divided by 0.$'
msg_screen  db 'This computer has no such SCREEN.$'
msg_number  db 'Files have numbers from 1 to 4.$'
msg_not_out db 'This file is not open for output.$'
msg_not_in  db 'This file is not open for input.$'
msg_open    db 'It is open already.$'
msg_full    db 'It could not be written. Is the disk full or protected?$'
msg_no_file db 'There is no such file, or it cannot be written.$'
msg_no_port db 'This computer has no such port.$'
msg_ports   db 'Only two ports can be open.$'
msg_end     db 'This is the end of the file.$'
msg_data    db 'There is no more DATA.$'

section .bss
zero_start:
code        resw 1
texts       resw 1
source      resw 1
fields      resw 1
fields_end  resw 1
fields_top  resw 1
text_top    resw 1
free_texts  resw 5
temp        resw 1
run_sp      resw 1
line        resw 1
data        resw 1
gosubs      resw 1
returns     resw 65
remains        resd 1
value       resd 1
seed        resd 1
seeded      resb 1
status      resb 1
broken      resb 1
since_key   resb 1
to_file         resb 1
old_break   resd 1
mode        resb 1
columns     resb 1
last_row    resb 1
column      resb 1          ; the row is behind it
row         resb 1
colour      resb 1
screen      resw 1
dot         resb 1
kind        resb 1
x1          resw 1
y1          resw 1
x2          resw 1
y2          resw 1
width       resw 1
height      resw 1
digits      resb 16
command     resb 130
field       resw 1
input_end   resw 1
input       resb 258
last_input  resb 204
name        resb 80
f_kind      resb FILES
f_place     resb FILES
f_size      resb FILES
f_return    resb FILES
f_handle    resw FILES
buffer_files resb FILES*FILE_BUFFER
ports       resb 2
shell_line  resb 130
exec_path   resd 1
exec_block  resb 14
exec_sp     resw 1
slots       resb SLOTS
section .text
