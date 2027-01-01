; ASM65: an assembler for the 6502 in the 8-bit console. ASM65 SNAKE makes SNAKE.NES from SNAKE.ASM.
; It understands a part of the language of ca65, enough for our library and games, and lays out one kind of
; cartridge: 32 KB of program, 8 KB of pictures, 8 KB of memory with a battery.
; GAMES.TXT describes the language. The result is byte for byte that of ca65 and ld65: see GameKitTest.
;
; Three passes over the source: the first finds out how long the segments are, the second where every label is,
; the third writes. Files stay in memory, so floppies are read only once.
; Build with emulator/tools/build_dos.sh.

cpu 8086
org 100h

MOST_FILES equ 8
MOST_UNNAMED equ 1000
LINE equ 200
STACK_TOP equ 0FFFEh

IMP equ 0
ACC equ 1
IMM equ 2
ZP equ 3
ZPX equ 4
ZPY equ 5
ABSOL equ 6
ABSX equ 7
ABSY equ 8
IND equ 9
INDX equ 10
INDY equ 11
RELAT equ 12

start:
    cld
    xor ax, ax
    mov di, bss_start
    mov cx, bss_end - bss_start
    rep stosb
    mov ax, [2]                 ; the end of our memory
    mov [memory_end], ax
    mov ax, cs
    add ax, 1000h
    mov [output], ax
    add ax, 0A02h               ; 40976 bytes, and a little
    mov [symbols], ax
    add ax, 800h                ; 32 KB for names
    mov [memory], ax
    mov dx, msg_memory
    cmp ax, [memory_end]
    jae quit_with

    mov si, 81h
.space:
    lodsb
    cmp al, ' '
    je .space
    cmp al, 13
    mov dx, msg_usage
    je quit_with
    mov di, main_name
    xor bx, bx                  ; the dot
.name:
    call upper
    stosb
    cmp al, '.'
    jne .no_dot
    lea bx, [di-1]
.no_dot:
    cmp al, '\'
    jne .same_folder
    xor bx, bx
.same_folder:
    lodsb
    cmp al, ' '
    jbe .named
    cmp di, main_name + 66
    jb .name
    mov dx, msg_usage
    jmp quit_with
.named:
    test bx, bx
    jnz .dotted
    mov bx, di
.dotted:
    mov [dot], bx
    mov word [bx], '.A'
    mov word [bx+2], 'SM'
    mov byte [bx+4], 0

    mov es, [output]            ; a cartridge full of zeros
    xor di, di
    mov cx, 40976 / 2
    xor ax, ax
    rep stosw
    push ds
    pop es

next_pass:
    inc byte [pass]
    xor ax, ax
    mov [scope], ax
    mov [unnamed], ax
    mov [depth], al
    mov si, segments            ; every segment from its beginning
.segment:
    cmp si, segments_end
    je .segments_done
    mov ax, [si+SEG_START]
    mov [si+SEG_PC], ax
    mov ax, [si+SEG_SIZE]
    mov [si+SEG_LEFT], ax
    add si, SEG_BYTES
    jmp .segment
.segments_done:
    mov ax, [code_size]         ; constants come behind the program
    add [seg_rodata+SEG_PC], ax
    sub [seg_rodata+SEG_LEFT], ax
    mov word [segment_], seg_code
    mov si, main_name
    call open_source
    call assemble
    mov ax, [seg_code+SEG_PC]
    sub ax, 8000h
    mov [code_size], ax
    mov ax, [unnamed]
    mov [unnamed_all], ax
    mov dl, '.'
    mov ah, 2
    int 21h
    cmp byte [pass], 3
    jb next_pass

    ; All is well
    mov bx, [dot]
    mov word [bx], '.N'
    mov word [bx+2], 'ES'
    mov ah, 3Ch
    xor cx, cx
    mov dx, main_name
    int 21h
    mov dx, msg_disk
    jc quit_with
    mov bx, ax
    push ds
    mov ds, [output]
    xor dx, dx
    mov cx, 40976
    mov ah, 40h
    int 21h
    pop ds
    mov dx, msg_disk
    jc quit_with
    cmp ax, 40976
    jne quit_with
    mov ah, 3Eh
    int 21h
    mov dx, msg_line
    call print
    mov si, main_name
    call print_zero
    mov dx, msg_made
    call print
    mov ax, [seg_rodata+SEG_LEFT]
    call decimal
    mov dx, msg_free
    call print
    mov ax, 4C00h
    int 21h

quit_with:
    call print
    mov ax, 4C01h
    int 21h

print:
    mov ah, 9
    int 21h
    ret

print_zero:
    lodsb
    test al, al
    jz .done
    mov dl, al
    mov ah, 2
    int 21h
    jmp print_zero
.done:
    ret

decimal:                        ; prints AX
    xor dx, dx
    mov cx, 10
    div cx
    push dx
    test ax, ax
    jz .last
    call decimal
.last:
    pop dx
    add dl, '0'
    mov ah, 2
    int 21h
    ret

upper:
    cmp al, 'a'
    jb .done
    cmp al, 'z'
    ja .done
    sub al, 32
.done:
    ret

; An error in the source: DX = what is wrong
error:
    mov sp, STACK_TOP
    push ds
    pop es
    push dx
    mov dx, msg_line
    call print
    cmp byte [depth], 0
    je .no_line
    mov bx, [source]
    lea si, [bx+SRC_NAME]
    call print_zero
    mov dx, msg_in_line
    call print
    mov ax, [bx+SRC_LINE]
    call decimal
    mov dx, msg_colon
    call print
.no_line:
    pop dx
    call print
    mov dx, msg_line
    call print
    mov si, line
    call print_zero
    mov dx, msg_line
    jmp quit_with

; ---- Files ----

; A file in memory:
FILE_NAME equ 0
FILE_SEG equ 68
FILE_LENGTH equ 70
FILE_BYTES equ 72
; A source that is being read:
SRC_NAME equ 0
SRC_SEG equ 68
SRC_LENGTH equ 70
SRC_AT equ 72
SRC_LINE equ 74
SRC_BYTES equ 76

; The file with the name at SI -> BX = its entry. Loads it if it is new.
load:
    mov bx, files
    mov cl, [file_count]
    xor ch, ch
    jcxz .new
.file:
    push si
    push cx
    mov di, bx
.letter:
    lodsb
    cmp al, [di]
    jne .other
    inc di
    test al, al
    jnz .letter
    pop cx
    pop si
    ret
.other:
    pop cx
    pop si
    add bx, FILE_BYTES
    loop .file
.new:
    mov dx, msg_many_files
    cmp byte [file_count], MOST_FILES
    jae error
    inc byte [file_count]
    mov dx, si
    mov di, bx
    mov cx, 34
    rep movsw
    mov ax, 3D00h
    int 21h
    jnc .open
    cmp byte [depth], 0         ; the library may be where the game kit is
    je .no_file
    mov si, bx
    mov di, kit_file
.copy:
    lodsb
    stosb
    test al, al
    jnz .copy
    mov dx, kit_path
    mov ax, 3D00h
    int 21h
    jnc .open
.no_file:
    mov dx, msg_no_file
    jmp error
.open:
    mov si, ax
    mov ax, [memory]
    mov [bx+FILE_SEG], ax
    mov cx, [memory_end]
    sub cx, ax
    mov dx, msg_memory
    jbe error
    cmp cx, 0FFFh
    jbe .room
    mov cx, 0FFFh
.room:
    shl cx, 1
    shl cx, 1
    shl cx, 1
    shl cx, 1
    push bx
    push ds
    mov bx, si
    mov ds, ax
    xor dx, dx
    mov ah, 3Fh
    int 21h
    pop ds
    pushf
    push ax
    push cx
    mov ah, 3Eh
    int 21h
    pop cx
    pop ax
    popf
    pop bx
    mov dx, msg_disk
    jc error
    mov dx, msg_memory
    cmp ax, cx
    je error
    mov [bx+FILE_LENGTH], ax
    mov cl, 4
    add ax, 15
    shr ax, cl
    add [memory], ax
    ret

open_source:                    ; the name at SI
    mov dx, msg_deep
    cmp byte [depth], 3
    jae error
    call load
    mov al, SRC_BYTES
    mul byte [depth]
    add ax, sources
    mov di, ax
    mov [source], ax
    inc byte [depth]
    mov si, bx
    mov cx, SRC_AT / 2
    rep movsw
    xor ax, ax
    stosw
    stosw
    ret

; The next line in "line", without its comment. Carry at the end of the file.
next_line:
    mov bx, [source]
    mov si, [bx+SRC_AT]
    mov dx, [bx+SRC_LENGTH]
    cmp si, dx
    jae .end
    inc word [bx+SRC_LINE]
    mov di, line
    push ds
    mov ds, [bx+SRC_SEG]
    xor ah, ah                  ; the quote we are in
.letter:
    cmp si, dx
    jae .done
    lodsb
    cmp al, 10
    je .done
    cmp al, 13
    je .letter
    cmp al, 26                  ; as some editors end a file
    je .file_end
    cmp al, 9
    jne .no_tab
    mov al, ' '
.no_tab:
    test ah, ah
    jnz .quoted
    cmp al, ';'
    je .comment
    cmp al, '"'
    je .quote
    cmp al, "'"
    jne .put
.quote:
    mov ah, al
    jmp .put
.quoted:
    cmp al, ah
    jne .put
    xor ah, ah
.put:
    cmp di, line + LINE
    jae .long
    stosb
    jmp .letter
.comment:
    cmp si, dx
    jae .done
    lodsb
    cmp al, 10
    jne .comment
    jmp .done
.file_end:
    mov si, dx
.done:
    pop ds
    mov [bx+SRC_AT], si
    mov byte [di], 0
    clc
    ret
.long:
    pop ds
    mov byte [di], 0
    mov dx, msg_long
    jmp error
.end:
    stc
    ret

; ---- Lines ----

assemble:
    call next_line
    jnc .line
    dec byte [depth]            ; back to the file that included this one
    jz .done
    sub word [source], SRC_BYTES
    jmp assemble
.line:
    mov si, line
    call statement
    jmp assemble
.done:
    ret

skip:                           ; SI to the next character that is no space, which comes in AL
    lodsb
    cmp al, ' '
    je skip
    dec si
    ret

is_letter:                      ; carry if AL cannot be in a name
    cmp al, '_'
    je .yes
    cmp al, '0'
    jb .no
    cmp al, '9'
    jbe .yes
    cmp al, 'A'
    jb .no
    cmp al, 'Z'
    jbe .yes
    cmp al, 'a'
    jb .no
    cmp al, 'z'
    jbe .yes
.no:
    stc
    ret
.yes:
    clc
    ret

; Copies the word at SI to "name": its length in CX. A leading @ or . belongs to it.
word_:
    mov di, name
    mov al, [si]
    cmp al, '@'
    je .first
    cmp al, '.'
    jne .letter
.first:
    movsb
.letter:
    lodsb
    call is_letter
    jc .end
    cmp di, name + 31
    jae .long
    stosb
    jmp .letter
.end:
    dec si
    mov byte [di], 0
    mov cx, di
    sub cx, name
    ret
.long:
    mov dx, msg_long_name
    jmp error

statement:
    call skip
    test al, al
    jz .done
    cmp al, ':'
    jne .word
    inc si                      ; a label without a name
    mov bx, [unnamed]
    mov dx, msg_unnamed
    cmp bx, MOST_UNNAMED
    jae error
    shl bx, 1
    mov di, [segment_]
    mov ax, [di+SEG_PC]
    mov [unnamed_at+bx], ax
    inc word [unnamed]
    jmp statement
.word:
    push si
    call word_
    pop di                      ; where it began
    mov dx, msg_what
    jcxz .bad
    cmp byte [name], '.'
    je directive
    cmp byte [si], ':'          ; behind a space it would be a label without a name
    je .label
    call skip
    cmp al, '='
    je .constant
    jmp instruction
.bad:
    jmp error
.done:
    ret
.label:
    inc si
    cmp byte [name], '@'
    je .local
    inc word [scope]
.local:
    mov bx, [segment_]
    mov ax, [bx+SEG_PC]
    call define
    jmp statement
.constant:
    inc si
    push si
    mov si, name
    mov di, kept
    mov cx, 16
    rep movsw
    pop si
    call expression
    cmp byte [known], 0
    je .later                   ; made of something that comes later
    push si
    push ax
    mov si, kept
    mov di, name
    mov cx, 16
    rep movsw
    pop ax
    pop si
    call define
.later:
    jmp line_end

line_end:                       ; nothing more may follow. Keeps AX
    push ax
    call skip
    test al, al
    mov dx, msg_more
    jnz .bad
    pop ax
    ret
.bad:
    jmp error

; ---- Names ----

SYM_NEXT equ 0
SYM_VALUE equ 2
SYM_PASS equ 4
SYM_NAME equ 5                  ; the length first

; Prepares "key" from "name": what begins with @ belongs to the label before. DX = length, BX = place in "heads"
make_key:
    push si
    mov si, name
    mov di, key + 1
    cmp byte [si], '@'
    jne .copy
    mov ax, [scope]
    stosw
.copy:
    lodsb
    stosb
    test al, al
    jnz .copy
    lea dx, [di-2]
    sub dx, key
    mov [key], dl
    mov si, key
    mov cx, dx
    inc cx
    xor bx, bx
.sum:
    lodsb
    rol bl, 1
    add bl, al
    loop .sum
    shl bx, 1
    pop si
    ret

; Finds "name": DI = its entry in the segment of the symbols (ES), or carry. ES must be set back.
find:
    call make_key
    mov es, [symbols]
    mov di, [heads+bx]
.symbol:
    test di, di
    jz .none
    push si
    push di
    mov si, key
    add di, SYM_NAME
    mov cx, dx
    inc cx
    repe cmpsb
    pop di
    pop si
    je .found
    mov di, [es:di]
    jmp .symbol
.none:
    stc
    ret
.found:
    clc
    ret

define:                         ; "name" is AX
    push ax
    call find
    pop ax
    jc .new
    mov cl, [pass]
    cmp [es:di+SYM_PASS], cl
    je .twice
    mov [es:di+SYM_PASS], cl
    mov [es:di+SYM_VALUE], ax
    push ds
    pop es
    ret
.twice:
    push ds
    pop es
    mov dx, msg_twice
    jmp error
.new:
    push si
    mov di, [symbols_end]
    mov si, di
    xchg si, [heads+bx]         ; before the others with the same sum
    mov [es:di], si
    mov [es:di+SYM_VALUE], ax
    mov al, [pass]
    mov [es:di+SYM_PASS], al
    add di, SYM_NAME
    mov si, key
    mov cx, dx
    inc cx
    rep movsb
    mov [symbols_end], di
    push ds
    pop es
    pop si
    mov dx, msg_symbols
    cmp di, 7FC0h
    ja .bad
    ret
.bad:
    jmp error

; ---- Expressions ----

; At SI -> AX. "known" is 0 if a name in it has no value yet, "early" is 0 if one is defined further down.
expression:
    mov byte [known], 1
    mov byte [early], 1
sum:
    call product
.next:
    push ax
    call skip
    mov dl, al
    pop ax
    cmp dl, '+'
    je .operator
    cmp dl, '-'
    je .operator
    cmp dl, '|'
    je .operator
    ret
.operator:
    inc si
    push ax
    push dx
    call product
    pop dx
    mov bx, ax
    pop ax
    cmp dl, '-'
    je .minus
    cmp dl, '|'
    je .or
    add ax, bx
    jmp .next
.minus:
    sub ax, bx
    jmp .next
.or:
    or ax, bx
    jmp .next

product:
    call value
.next:
    push ax
    call skip
    mov dl, al
    pop ax
    cmp dl, '*'
    je .operator
    cmp dl, '/'
    je .operator
    cmp dl, '&'
    je .operator
    cmp dl, '^'
    je .operator
    cmp dl, '<'
    je .shift
    cmp dl, '>'
    je .shift
    ret
.shift:
    cmp [si+1], dl
    jne .wrong
    inc si
.operator:
    inc si
    push ax
    push dx
    call value
    pop dx
    mov bx, ax
    pop ax
    cmp dl, '*'
    je .times
    cmp dl, '/'
    je .divided
    cmp dl, '&'
    je .and
    cmp dl, '^'
    je .xor
    mov cx, bx
    cmp cx, 16
    jbe .few
    mov cx, 16
.few:
    cmp dl, '<'
    je .left
    shr ax, cl
    jmp .next
.left:
    shl ax, cl
    jmp .next
.times:
    mul bx
    jmp .next
.divided:
    test bx, bx
    jz .zero
    xor dx, dx
    div bx
    jmp .next
.zero:
    cmp byte [known], 0         ; it may get a value later
    je .next
    mov dx, msg_zero
    jmp error
.and:
    and ax, bx
    jmp .next
.xor:
    xor ax, bx
    jmp .next
.wrong:
    mov dx, msg_expression
    jmp error

value:
    call skip
    cmp al, '$'
    je .hex
    cmp al, '%'
    je .binary
    cmp al, "'"
    je .letter
    cmp al, '('
    je .brackets
    cmp al, '<'
    je .low
    cmp al, '>'
    je .high
    cmp al, '-'
    je .minus
    cmp al, '~'
    je .not
    cmp al, '*'
    je .here
    cmp al, ':'
    je .unnamed
    cmp al, '0'
    jb .name
    cmp al, '9'
    ja .name
    mov bx, 10
    jmp .number
.hex:
    inc si
    mov bx, 16
    jmp .number
.binary:
    inc si
    mov bx, 2
.number:
    xor di, di                  ; the number
    xor cx, cx                  ; its digits
.digit:
    lodsb
    call upper
    sub al, '0'
    jb .number_end
    cmp al, 9
    jbe .is_digit
    sub al, 7
    cmp al, 10
    jb .number_end
.is_digit:
    cmp al, bl
    jae .number_end
    inc cx
    xor ah, ah
    push ax
    mov ax, di
    mul bx
    pop di
    jc .large
    add di, ax
    jnc .digit
.large:
    mov dx, msg_large
    jmp error
.number_end:
    dec si
    mov ax, di
    jcxz .wrong
    ret
.wrong:
    mov dx, msg_expression
    jmp error
.letter:
    mov al, [si+1]
    test al, al
    jz .wrong
    cmp byte [si+2], "'"
    jne .wrong
    add si, 3
    xor ah, ah
    ret
.brackets:
    inc si
    call sum
    push ax
    call skip
    inc si
    cmp al, ')'
    pop ax
    jne .wrong
    ret
.low:
    inc si
    call value
    xor ah, ah
    ret
.high:
    inc si
    call value
    mov al, ah
    xor ah, ah
    ret
.minus:
    inc si
    call value
    neg ax
    ret
.not:
    inc si
    call value
    not ax
    ret
.here:
    inc si
    mov bx, [segment_]
    mov ax, [bx+SEG_PC]
    ret
.unnamed:
    inc si
    mov al, [si]
    mov bx, [unnamed]
    cmp al, '+'
    je .ahead
    cmp al, '-'
    jne .wrong
.back:
    dec bx
    js .no_label
    inc si
    cmp byte [si], '-'
    je .back
    jmp .got
.ahead:
    dec bx
    mov byte [early], 0
.further:
    inc bx
    inc si
    cmp byte [si], '+'
    je .further
    cmp byte [pass], 1
    jne .second
    mov byte [known], 0
    ret
.second:
    cmp bx, [unnamed_all]
    jae .no_label
.got:
    shl bx, 1
    mov ax, [unnamed_at+bx]
    ret
.no_label:
    mov dx, msg_no_label
    jmp error
.name:
    call word_
    test cx, cx
    jz .wrong
    push si
    call find
    jc .undefined
    mov ax, [es:di+SYM_VALUE]
    mov cl, [es:di+SYM_PASS]
    push ds
    pop es
    pop si
    cmp cl, [pass]
    je .defined
    mov byte [early], 0
.defined:
    ret
.undefined:
    push ds
    pop es
    pop si
    xor ax, ax
    mov byte [known], 0
    mov byte [early], 0
    cmp byte [pass], 1
    je .defined
    mov dx, msg_undefined
    jmp error

; ---- What goes into the cartridge ----

SEG_START equ 0                 ; the names are in a table of their own
SEG_SIZE equ 2
SEG_FILE equ 4                  ; add it to an address to get the place in the file
SEG_IN_FILE equ 6
SEG_PC equ 7
SEG_LEFT equ 9
SEG_BYTES equ 11

emit:                           ; AL. Keeps everything else
    push bx
    push di
    mov bx, [segment_]
    cmp word [bx+SEG_LEFT], 0
    je .full
    dec word [bx+SEG_LEFT]
    mov di, [bx+SEG_PC]
    inc word [bx+SEG_PC]
    cmp byte [bx+SEG_IN_FILE], 0
    je .memory
    cmp byte [pass], 3
    jne .done
    add di, [bx+SEG_FILE]
    push es
    mov es, [output]
    stosb
    pop es
.done:
    pop di
    pop bx
    ret
.memory:
    test al, al                 ; memory of the console begins with nothing
    jz .done
    mov dx, msg_memory_only
    jmp error
.full:
    mov dx, msg_full
    jmp error

; ---- Instructions ----

instruction:
    cmp cx, 3
    jne .unknown
    push si
    mov si, name
    mov cx, 3
.capital:
    lodsb
    call upper
    mov [si-1], al
    loop .capital
    mov bx, instructions
    mov ax, [name]
.find:
    cmp byte [bx], 0
    je .none
    cmp [bx], ax
    jne .next
    mov dl, [name+2]
    cmp [bx+2], dl
    je .found
.next:
    add bx, 16
    jmp .find
.none:
    pop si
.unknown:
    mov dx, msg_unknown
    jmp error
.found:
    pop si
    add bx, 3
    mov [opcodes], bx
    call skip
    test al, al
    jz .alone
    cmp al, '#'
    je .immediate
    cmp al, '('
    je .indirect
    call upper
    cmp al, 'A'
    jne .address
    mov al, [si+1]
    call is_letter
    jnc .address
    inc si
    call line_end
    mov al, ACC
    jmp only

.alone:
    mov al, IMP
    cmp byte [bx+IMP], 0FFh
    jne only
    mov al, ACC
    jmp only

.immediate:
    inc si
    call expression
    call line_end
    mov cx, ax
    mov al, IMM
    call opcode
    jmp byte_operand

.indirect:
    inc si
    call expression
    mov cx, ax
    call skip
    inc si
    cmp al, ','
    je .before
    cmp al, ')'
    jne .way
    call skip
    test al, al
    jz .jump
    cmp al, ','
    jne .way
    inc si
    call skip
    call upper
    cmp al, 'Y'
    jne .way
    inc si
    call line_end
    mov al, INDY
    call opcode
    jmp byte_operand
.jump:
    mov al, IND
    call opcode
    jmp word_operand
.before:
    call skip
    call upper
    cmp al, 'X'
    jne .way
    inc si
    call skip
    cmp al, ')'
    jne .way
    inc si
    call line_end
    mov al, INDX
    call opcode
    jmp byte_operand
.way:
    mov dx, msg_way
.bad:
    jmp error

.address:
    call expression
    mov cx, ax
    call skip
    xor bl, bl                  ; 1 with X, 2 with Y
    test al, al
    jz .direct
    cmp al, ','
    mov dx, msg_more
    jne .bad
    inc si
    call skip
    call upper
    inc si
    sub al, 'X'
    jb .way
    cmp al, 1
    ja .way
    inc al
    mov bl, al
    call line_end
    jmp .indexed
.direct:
    mov di, [opcodes]
    cmp byte [di+RELAT], 0FFh
    jne branch
.indexed:
    ; The first 256 addresses have a shorter form. It is only for what is defined before: else the length would change.
    mov di, [opcodes]
    xor bh, bh
    test ch, ch
    jnz .long
    cmp byte [early], 0
    je .long
.short:
    cmp byte [di+bx+ZP], 0FFh
    je .long_only
    mov al, bl
    add al, ZP
    call opcode
    jmp byte_operand
.long:
    cmp byte [di+bx+ABSOL], 0FFh
    je .short_only
.long_only:
    mov al, bl
    add al, ABSOL
    call opcode
    jmp word_operand
.short_only:
    cmp byte [di+bx+ZP], 0FFh
    jne .short
    jmp .way

branch:
    mov al, RELAT
    call opcode
    cmp byte [pass], 3
    jne .put
    mov bx, [segment_]
    sub cx, [bx+SEG_PC]
    dec cx
    mov ax, cx
    cbw
    cmp ax, cx
    mov dx, msg_far
    je .put
    jmp error
.put:
    mov al, cl
    jmp emit

only:                           ; an instruction without anything behind it
opcode:                         ; emits the opcode for the way AL
    mov di, [opcodes]
    xor ah, ah
    add di, ax
    mov al, [di]
    cmp al, 0FFh
    mov dx, msg_way
    je .bad
    jmp emit
.bad:
    jmp error

word_operand:                   ; CX
    mov al, cl
    call emit
    mov al, ch
    jmp emit

byte_operand:                   ; CX. Negative numbers are fine, too
    mov ax, cx
    call check_byte
    jmp emit

check_byte:                     ; AX must fit into a byte
    cmp byte [pass], 3
    jne .fits
    test ah, ah
    jz .fits
    cmp ax, 0FF80h
    jae .fits
    mov dx, msg_large
    jmp error
.fits:
    ret

; ---- Directives ----

directive:
    push si
    mov bx, directives
.next:
    mov si, name + 1
    mov dx, [bx]
    test dx, dx
    jz .unknown
    add bx, 2
.letter:
    lodsb
    call upper
    cmp al, [bx]
    jne .other
    inc bx
    test al, al
    jnz .letter
    pop si
    jmp dx
.other:
    inc bx
    cmp byte [bx-1], 0
    jne .other
    jmp .next
.unknown:
    pop si
    mov dx, msg_unknown
    jmp error

quoted:                         ; the text in quotes at SI, in capitals, to "text"
    call skip
    inc si
    cmp al, '"'
    mov dx, msg_quotes
    jne .bad
    mov di, text
.letter:
    lodsb
    test al, al
    jz .bad
    cmp al, '"'
    je .end
    call upper
    cmp di, text + 66
    jae .bad
    stosb
    jmp .letter
.end:
    mov byte [di], 0
    jmp line_end
.bad:
    jmp error

do_include:
    call quoted
    mov si, text
    jmp open_source

do_segment:
    call quoted
    mov bx, segment_names
.next:
    mov dx, [bx]
    test dx, dx
    jz .unknown
    add bx, 2
    mov si, text
.letter:
    lodsb
    cmp al, [bx]
    jne .other
    inc bx
    test al, al
    jnz .letter
    mov [segment_], dx
    ret
.other:
    inc bx
    cmp byte [bx-1], 0
    jne .other
    jmp .next
.unknown:
    mov dx, msg_segment
    jmp error

bad:
    jmp error

do_res:                         ; .res how many [, of what]
    call expression
    cmp byte [known], 0
    mov dx, msg_undefined
    je bad
    mov cx, ax
    push cx
    call skip
    xor bx, bx
    cmp al, ','
    jne .plain
    inc si
    call expression
    call check_byte
    mov bx, ax
.plain:
    call line_end
    pop cx
    mov al, bl
fill:                           ; CX times AL
    jcxz .done
.byte:
    call emit
    loop .byte
.done:
    ret

do_align:
    call expression
    call line_end
    mov cx, ax
    dec cx
    test ax, cx                 ; 256, 128, ...
    mov dx, msg_expression
    jnz bad
    mov bx, [segment_]
    mov ax, [bx+SEG_PC]
    neg ax
    and cx, ax
    xor al, al
    jmp fill

do_byte:
    call skip
    cmp al, '"'
    jne .number
    inc si
.letter:
    lodsb
    cmp al, '"'
    je .next
    test al, al
    mov dx, msg_quotes
    jz bad
    call emit
    jmp .letter
.number:
    call expression
    call check_byte
    call emit
.next:
    call more
    je do_byte
    ret

more:                           ; ZF if a comma comes, which is skipped. Else the line must end.
    call skip
    cmp al, ','
    jne .end
    inc si
    cmp al, al
    ret
.end:
    call line_end
    test sp, sp
    ret

do_word:
    call expression
    mov cx, ax
    call word_operand
    call more
    je do_word
    ret

do_lobytes:
    call expression
    call emit
    call more
    je do_lobytes
    ret

do_hibytes:
    call expression
    mov al, ah
    call emit
    call more
    je do_hibytes
    ret

; Pictures from a text: a number, then eight rows of . 1 2 3. The letters are ours.
do_tiles:
    call quoted
    mov bx, [segment_]
    mov dx, msg_segment
    cmp bx, seg_tiles
    jne .bad
    cmp word [bx+SEG_LEFT], 2000h
    jne .bad
    mov word [bx+SEG_LEFT], 0
    mov word [bx+SEG_PC], 2000h
    cmp byte [pass], 3
    je .make
    ret
.bad:
    jmp error
.make:
    mov si, text
    call open_source
    mov es, [output]
    mov di, 8010h + 32 * 16
    mov si, letters
    mov cx, 95
.glyph:
    push cx
    mov cx, 4
    rep movsw
    sub si, 8
    mov cx, 4
    rep movsw
    pop cx
    loop .glyph
    push ds
    pop es
.outside:
    call next_line
    jc .end
    mov si, line
    call skip
    cmp al, '0'
    jb .outside
    cmp al, '9'
    ja .outside
    call expression
    mov dx, msg_large
    cmp ax, 512
    jae .bad
    mov cl, 4
    shl ax, cl
    add ax, 8010h
    mov [tile], ax
    mov byte [rows], 8
.row:
    call next_line
    mov dx, msg_rows
    jc .bad
    mov si, line
    call skip
    test al, al
    jz .row
    mov cx, 8
    xor bx, bx
.dot:
    lodsb
    cmp al, '.'
    jne .colour
    mov al, '0'
.colour:
    sub al, '0'
    cmp al, 3
    ja .bad
    shr al, 1
    rcl bl, 1
    shr al, 1
    rcl bh, 1
    loop .dot
    call line_end
    mov di, [tile]
    inc word [tile]
    mov es, [output]
    mov [es:di], bl
    mov [es:di+8], bh
    push ds
    pop es
    dec byte [rows]
    jnz .row
    jmp .outside
.end:
    dec byte [depth]
    sub word [source], SRC_BYTES
    ret

%include "asm65.inc"

letters:
    incbin "font_8x8.bin", 32 * 8, 95 * 8

directives:
    dw do_byte
    db 'BYTE', 0
    dw do_word
    db 'WORD', 0
    dw do_res
    db 'RES', 0
    dw do_segment
    db 'SEGMENT', 0
    dw do_include
    db 'INCLUDE', 0
    dw do_tiles
    db 'TILES', 0
    dw do_align
    db 'ALIGN', 0
    dw do_lobytes
    db 'LOBYTES', 0
    dw do_hibytes
    db 'HIBYTES', 0
    dw 0

segment_names:
    dw seg_header
    db 'HEADER', 0
    dw seg_zeropage
    db 'ZEROPAGE', 0
    dw seg_bss
    db 'BSS', 0
    dw seg_battery
    db 'BATTERY', 0
    dw seg_code
    db 'CODE', 0
    dw seg_rodata
    db 'RODATA', 0
    dw seg_vectors
    db 'VECTORS', 0
    dw seg_tiles
    db 'TILES', 0
    dw 0

%macro SEG 5                    ; name, first address, size, what to add for the place in the file, is it in the file
%1: dw %2, %3, (%4) & 0FFFFh
    db %5
    dw 0, 0
%endmacro
segments:
    SEG seg_zeropage, 0, 100h, 0, 0
    SEG seg_bss, 300h, 500h, 0, 0
    SEG seg_battery, 6000h, 2000h, 0, 0
    SEG seg_header, 0, 10h, 0, 1
    SEG seg_code, 8000h, 7FFAh, 10h - 8000h, 1
    SEG seg_rodata, 8000h, 7FFAh, 10h - 8000h, 1
    SEG seg_vectors, 0FFFAh, 6, 10h - 8000h, 1
    SEG seg_tiles, 0, 2000h, 8010h, 1
segments_end:

symbols_end dw 2                ; 0 is no symbol
pass        db 0
file_count  db 0
code_size   dw 0
unnamed_all dw 0

msg_usage   db 'ASM65 GAME makes GAME.NES from GAME.ASM. See GAMES.TXT.', 13, 10, '$'
msg_line    db 13, 10, '$'
msg_in_line db ', line $'
msg_colon   db ': $'
msg_made    db ' is ready, $'
msg_free    db ' bytes are free.', 13, 10, '$'
msg_memory  db 'The memory is full$'
msg_disk    db 'The disk is full or makes trouble', 13, 10, '$'
kit_path    db '\GAMES\'
kit_file    times 68 db 0
msg_no_file db 'A file is missing$'
msg_many_files db 'Too many files$'
msg_deep    db 'Too many files inside each other$'
msg_long    db 'The line is too long$'
msg_long_name db 'The name is too long$'
msg_what    db 'What is this?$'
msg_more    db 'Something is wrong at the end$'
msg_unnamed db 'Too many labels without a name$'
msg_symbols db 'Too many names$'
msg_twice   db 'This name is already there$'
msg_undefined db 'A name in this line does not exist$'
msg_no_label db 'There is no such label :$'
msg_expression db 'The number is wrong$'
msg_zero    db 'Divided by nothing$'
msg_large   db 'The number is too large$'
msg_full    db 'The segment is full$'
msg_memory_only db 'This segment is memory: only .res fits here$'
msg_unknown db 'Unknown instruction$'
msg_way     db 'This instruction does not work with that$'
msg_far     db 'The branch is too far: 127 bytes at most. Use JMP$'
msg_quotes  db 'Quotes are missing$'
msg_segment db 'Not in this segment, or no such segment$'
msg_rows    db 'A picture has eight rows of . 1 2 3$'

section .bss
bss_start:
memory_end  resw 1
memory      resw 1              ; the first free paragraph
output      resw 1
symbols     resw 1
dot         resw 1              ; of the ending in main_name
segment_    resw 1
scope       resw 1              ; of labels with @
unnamed     resw 1              ; how many there were in this pass
source      resw 1
depth       resb 1
known       resb 1
early       resb 1
opcodes     resw 1
tile        resw 1
rows        resb 1
main_name   resb 72
text        resb 72
name        resb 36
kept        resb 36
key         resb 40
line        resb LINE + 2
heads       resw 256
files       resb MOST_FILES * FILE_BYTES
sources     resb 3 * SRC_BYTES
unnamed_at  resw MOST_UNNAMED
bss_end:
