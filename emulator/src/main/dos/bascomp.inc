; Translates programs for basrun.inc, and talks with whoever sits at the computer.
; With GAME defined it is a part of GBASIC, which makes games for the console: numbers have 16 bits there, texts are
; only behind PRINT, and other words are for the screen, sprites and gamepads. Then runner.asm runs the code.
; While it translates, SI is the place in the line `src`. Everything else may change from one routine to the next.
; Names are in lists by a small hash. A name of an array ends with "(", one of a label begins with ":".

NAMES_SIZE  equ 12288
BUCKETS     equ 32
BLOCKS      equ 24          ; one inside the other

T_END   equ 0
T_NUM   equ 1
T_STR   equ 2
T_NAME  equ 3
T_WORD  equ 4
T_SYM   equ 5

S_AND   equ 81h             ; signs behind the letters, and words that work like signs
S_OR    equ 82h
S_XOR   equ 83h
S_MOD   equ 84h
S_NOT   equ 85h
S_LE    equ 86h
S_GE    equ 87h
S_NE    equ 88h
S_THEN  equ 89h
S_ELSE  equ 8Ah
S_TO    equ 8Bh
S_STEP  equ 8Ch
S_AS    equ 8Dh
S_UNTIL equ 8Eh

E_NEXT  equ 0               ; an entry: the next in the list, kind, value, length, letters
E_KIND  equ 2
E_VALUE equ 3
E_NAME  equ 5
K_WORD  equ 1               ; kinds
K_VAR   equ 2
K_LABEL equ 3               ; value = where
K_AHEAD equ 4               ; value = the last place that needs it

B_IF    equ 1               ; blocks: kind, a, b, exits, line, c
B_FOR   equ 2
B_WHILE equ 3
B_DO    equ 4
BLOCK   equ 12
%ifdef GAME
NUMBER  equ 2               ; bytes
%else
NUMBER  equ 4
%endif

%macro EMIT 1
    mov al, OP_%1
    call emit_b
%endmacro
%macro FAIL 1               ; a message of the translator
    mov dx, %%text
    jmp compile_error
%%text db %1, '$'
%endmacro

%ifndef GAME
; ---- At the prompt ----

main:
    call reset_names
    mov si, 81h
.blank:
    lodsb
    cmp al, ' '
    je .blank
    cmp al, 13
    je talk
    cmp al, '/'
    jne .run
    lodsb
    and al, 0DFh
    cmp al, 'C'
    jne .usage
    call get_name
    jc .usage
    call load
    jc .failed
    call compile
    jc .failed
    call write_com
    jmp quit
.usage:
    mov dx, msg_usage
    call say
.failed:
    mov byte [status], 1
    jmp quit
.run:
    dec si
    call get_name
    jc .usage
    push si
    call load
    pop si
    jc .failed
    call set_command
    call compile
    jc .failed
    call run_code
    jmp quit

talk:
    mov dx, msg_hello
    call say
.ok:
    mov byte [status], 0
    call text_again
    cmp byte [column], 0
    je .prompt
    call new_line
.prompt:
    mov dx, msg_ok
    call say
.next:
    call read_line
    mov si, input
    lodsb
    mov cl, al
    xor ch, ch
    mov di, src
    rep movsb
    mov byte [di], 0
    mov si, src
    call blanks
    test al, al
    jz .next
    cmp al, '0'
    jb .now
    cmp al, '9'
    ja .now
    call store_line
    jnc .next
    jmp .ok
.now:
    mov bx, commands
.command:
    mov di, [bx]
    test di, di
    jz .statement
    call match
    jnc .found
    add bx, 4
    jmp .command
.found:
    call [bx+2]
    jmp .ok
.statement:
    call compile_direct
    jc .ok
    call run_code
    jmp .ok
%endif

blanks:                     ; AL = the first letter that is none, at SI
    mov al, [si]
    test al, al
    jz .done
    cmp al, ' '
    ja .done
    inc si
    jmp blanks
.done:
    ret

match:                      ; the word at DI is at SI: SI behind it, or carry
    push si
.next:
    mov al, [di]
    test al, al
    jz .end
    mov ah, [si]
    call upper_ah
    cmp al, ah
    jne .no
    inc si
    inc di
    jmp .next
.end:
    mov ah, [si]
    call upper_ah
    cmp ah, 'A'
    jb .yes
    cmp ah, 'Z'
    jbe .no
.yes:
    pop ax
    clc
    ret
.no:
    pop si
    stc
    ret
upper_ah:
    cmp ah, 'a'
    jb .done
    cmp ah, 'z'
    ja .done
    sub ah, 20h
.done:
    ret

%ifndef GAME
commands:
    dw c_run, do_run, c_list, do_list, c_new, do_new, c_load, do_load, c_save, do_save, c_edit, do_edit
    dw c_files, do_files, c_make, do_make, c_help, do_help, c_system, quit, c_exit, quit, c_bye, quit, 0
c_run    db 'RUN', 0
c_list   db 'LIST', 0
c_new    db 'NEW', 0
c_load   db 'LOAD', 0
c_save   db 'SAVE', 0
c_edit   db 'EDIT', 0
c_files  db 'FILES', 0
c_make   db 'MAKE', 0
c_help   db 'HELP', 0
c_system db 'SYSTEM', 0
c_exit   db 'EXIT', 0
c_bye    db 'BYE', 0

do_run:
    call get_name
    jc .this
    push si
    call load
    pop si
    jc .done
.this:
    call set_command_line
    call compile
    jc .done
    call run_code
    call close_all
.done:
    ret
set_command_line:           ; the rest of `src` for COMMAND$: it ends with 13 there
    mov di, si
.end:
    cmp byte [di], 0
    je .there
    inc di
    jmp .end
.there:
    mov byte [di], 13
    jmp set_command

do_new:
    mov word [source_len], 0
    mov byte [file_name], 0
    call new_program
    jmp reset_names

do_load:
    call get_name
    jc need_name
    jmp load
need_name:
    mov dx, msg_which
    jmp say

do_save:
    call get_name
    jnc save
    cmp byte [file_name], 0
    je need_name
save:
    mov dx, file_name
    xor cx, cx
    mov ah, 3Ch
    int 21h
    jc .failed
    mov bx, ax
    xor dx, dx
    mov cx, [source_len]
    push ds
    mov ds, [source]
    mov ah, 40h
    int 21h
    pop ds
    pushf
    push ax
    mov ah, 3Eh
    int 21h
    pop ax
    popf
    jc .failed
    cmp ax, [source_len]
    jne .failed
    clc
    ret
.failed:
    mov dx, msg_full
    call say
    call new_line
    stc
    ret

do_edit:
    call get_name
    jc .this
    call load
    jnc .open
    ret
.this:
    cmp byte [file_name], 0
    je need_name
    call save
    jc .done
.open:
    mov si, w_edit
    call shell_with
    jmp load
.done:
    ret
do_files:
    mov si, w_dir
    mov byte [shell_plain], 1
shell_with:                 ; SI = command, with the name of the file behind it
    mov di, shell_line+1
.next:
    lodsb
    test al, al
    jz .name
    stosb
    jmp .next
.name:
    cmp byte [shell_plain], 0
    mov byte [shell_plain], 0
    jne .end
    mov si, file_name
.letter:
    lodsb
    test al, al
    jz .end
    stosb
    jmp .letter
.end:
    mov byte [di], 13
    mov ax, di
    sub ax, shell_line+1
    mov [shell_line], al
    jmp run_shell
w_edit      db '/C EDIT ', 0
w_dir       db '/C DIR *.BAS /W', 0

do_make:
    call get_name
    jc .this
    call load
    jc .done
.this:
    cmp byte [file_name], 0
    je need_name
    call compile
    jc .done
    jmp write_com
.done:
    ret

do_help:
    mov dx, msg_help
    jmp say

do_list:                    ; from a line, if there is a number
    call blanks
    xor dx, dx
    call read_number
    mov [from], dx
    mov byte [listed], 0
    xor si, si
.line:
    cmp si, [source_len]
    jae .done
    mov di, si
    call source_number
    jc .show
    cmp ax, [from]
    jb .skip
.show:
    mov si, di
.letter:
    cmp si, [source_len]
    jae .line
    push es
    mov es, [source]
    es lodsb
    pop es
    call put_screen
    cmp al, 10
    jne .letter
    call check_break
    inc byte [listed]
    mov al, [listed]
    cmp al, [last_row]
    jb .line
    mov byte [listed], 0
    mov dx, msg_more
    call say
    call show_cursor
    xor ah, ah
    int 16h
    push ax
    mov byte [column], 0
    mov dx, msg_no_more
    call say
    pop ax
    cmp al, 27
    jne .line
.done:
    ret
.skip:
    mov si, di
    call next_line
    jmp .line

next_line:                  ; SI = behind the line at SI in the source
    push es
    mov es, [source]
.next:
    cmp si, [source_len]
    jae .done
    es lodsb
    cmp al, 10
    jne .next
.done:
    pop es
    ret

source_number:              ; AX = the number of the line at SI in the source, or carry
    push es
    mov es, [source]
    xor dx, dx
    xor cx, cx
.next:
    cmp si, [source_len]
    jae .end
    es lodsb
    sub al, '0'
    cmp al, 9
    ja .end
    inc cx
    cbw
    mov bx, ax
    mov ax, 10
    mul dx
    add ax, bx
    mov dx, ax
    jmp .next
.end:
    pop es
    mov ax, dx
    cmp cx, 1
    ret
%endif

%ifndef GAME
read_number:                ; DX = the number at SI, SI behind it. CX = digits
    xor dx, dx
    xor cx, cx
.next:
    mov al, [si]
    sub al, '0'
    cmp al, 9
    ja .done
    inc si
    inc cx
    cbw
    mov bx, ax
    mov ax, 10
    mul dx
    add ax, bx
    mov dx, ax
    jmp .next
.done:
    ret

store_line:                 ; the line at SI, with a number, into the program. Carry after a message
    mov [new_line_at], si
    call read_number
    cmp cx, 5
    ja .number
    mov [from], dx
    call blanks
    mov [rest_at], al       ; 0: nothing behind the number, so it goes away
    xor si, si
.look:
    cmp si, [source_len]
    jae .here
    mov di, si
    call source_number
    mov si, di
    jc .pass
    cmp ax, [from]
    ja .here
    je .same
.pass:
    call next_line
    jmp .look
.same:
    push si                 ; the old one goes
    call next_line
    pop di
    push di
    mov cx, [source_len]
    sub cx, si
    mov ax, si
    sub ax, di
    sub [source_len], ax
    push ds
    push es
    mov ax, [source]
    mov ds, ax
    mov es, ax
    rep movsb
    pop es
    pop ds
    pop si
.here:
    cmp byte [rest_at], 0
    je .done
    mov bx, [new_line_at]
    xor cx, cx
.length:
    cmp byte [bx], 0
    je .end
    inc bx
    inc cx
    jmp .length
.end:
    mov word [bx], 0A0Dh
    inc cx
    inc cx
    mov ax, [source_len]
    add ax, cx
    cmp ax, SOURCE_SIZE-2
    ja .full
    push cx
    push si
    mov di, ax              ; room for it
    mov cx, [source_len]
    sub cx, si
    mov si, [source_len]
    mov [source_len], ax
    dec si
    dec di
    push ds
    push es
    mov ax, [source]
    mov ds, ax
    mov es, ax
    std
    rep movsb
    cld
    pop es
    pop ds
    pop di
    pop cx
    mov si, [new_line_at]
    push es
    mov es, [source]
    rep movsb
    pop es
.done:
    clc
    ret
.number:
    mov dx, msg_line_number
    call say
    stc
    ret
.full:
    mov dx, msg_too_long
    call say
    stc
    ret
%endif

; ---- Files ----

get_name:                   ; a word at SI: file_name, .BAS if it has no dot. Carry if there is none
    call .skip
    mov al, [si]
    cmp al, ' '
    jb .none
    cmp al, '"'
    jne .copy
    inc si
.copy:
    mov di, file_name
    xor bx, bx              ; where the dot is
.next:
    mov al, [si]
    cmp al, ' '
    jbe .end
    cmp al, '"'
    je .quote
    cmp al, '/'
    je .end
    inc si
    cmp di, file_name+70
    jae .next
    mov [di], al
    cmp al, '\'
    jne .no_path
    xor bx, bx
.no_path:
    cmp al, '.'
    jne .no_dot
    mov bx, di
.no_dot:
    inc di
    jmp .next
.quote:
    inc si
.end:
    test bx, bx
    jnz .has
    mov word [di], '.B'
    mov word [di+2], 'AS'
    add di, 4
.has:
    mov byte [di], 0
    clc
    ret
.none:
    stc
    ret
.skip:
    cmp byte [si], ' '
    jne .there
    inc si
    jmp .skip
.there:
    ret

load:                       ; file_name into the source. Carry after a message
    mov word [source_len], 0
    mov dx, file_name
    mov ax, 3D00h
    int 21h
    mov dx, msg_no_program
    jc .failed
    mov bx, ax
    xor dx, dx
    mov cx, SOURCE_SIZE
    push ds
    mov ds, [source]
    mov ah, 3Fh
    int 21h
    pop ds
    pushf
    push ax
    mov ah, 3Eh
    int 21h
    pop ax
    popf
    mov dx, msg_no_program
    jc .failed
    cmp ax, SOURCE_SIZE-2
    mov dx, msg_too_long
    ja .failed
    mov cx, ax              ; up to Ctrl+Z
    push es
    mov es, [source]
    xor di, di
    jcxz .size
    mov al, 26
    repne scasb
    jne .size
    dec di
.size:
    test di, di             ; the last line has an end, too
    jz .set
    cmp byte [es:di-1], 10
    je .set
    mov ax, 0A0Dh
    stosw
.set:
    pop es
    mov [source_len], di
    clc
    ret
.failed:
    call say
    call new_line
    stc
    ret

%ifndef GAME
write_com:                  ; the translated program as a .COM next to the other one
    mov si, file_name
    mov di, name
    xor bx, bx
.next:
    lodsb
    stosb
    cmp al, '.'
    jne .no_dot
    mov bx, di
.no_dot:
    cmp al, '\'
    jne .no_path
    xor bx, bx
.no_path:
    test al, al
    jnz .next
    test bx, bx
    jz .name                ; get_name makes sure that there is one
    mov word [bx], 'CO'
    mov word [bx+2], 'M'
.name:
    mov dx, name
    xor cx, cx
    mov ah, 3Ch
    int 21h
    jc .failed
    mov bx, ax
    mov ax, [here]
    mov [packed], ax
    mov dx, 100h
    mov cx, runtime_end-100h
    mov ah, 40h
    int 21h
    mov word [packed], 0
    jc .failed
    cmp ax, cx
    jne .failed
    xor dx, dx
    mov cx, [here]
    push ds
    mov ds, [code]
    mov ah, 40h
    int 21h
    pop ds
    jc .failed
    cmp ax, cx
    jne .failed
    mov ah, 3Eh
    int 21h
    mov si, name
.show:
    lodsb
    test al, al
    jz .ready
    call put_screen
    jmp .show
.ready:
    mov dx, msg_ready
    jmp say
.failed:
    mov byte [status], 1
    mov dx, msg_full
    call say
    jmp new_line
%endif

; ---- Names ----

reset_names:
    mov di, buckets
    mov cx, BUCKETS
    xor ax, ax
    rep stosw
    mov word [names_top], names
    mov word [slot_top], slots
    mov bx, words
.next:
    mov cl, [bx]
    test cl, cl
    jz .done
    xor ch, ch
    mov si, bx
    mov di, token
    inc cx
    rep movsb
    push si                 ; its record
    call create
    mov byte [bx+E_KIND], K_WORD
    pop ax
    mov [bx+E_VALUE], ax
    add ax, 4
    mov bx, ax
    jmp .next
.done:
    ret

find:                       ; `token`: BX = its entry or 0, DI = its list. Keeps SI
    mov bl, [token]
    xor bh, bh
    mov al, [token+bx]
    add al, bl
    add al, [token+1]
    and al, BUCKETS-1
    xor ah, ah
    shl ax, 1
    add ax, buckets
    mov di, ax
    mov bx, [di]
.next:
    test bx, bx
    jz .done
    mov ax, [token]
    cmp ax, [bx+E_NAME]     ; length and first letter
    jne .other
    push si
    push di
    lea si, [bx+E_NAME+1]
    mov di, token+1
    mov cl, al
    xor ch, ch
    repe cmpsb
    pop di
    pop si
    je .done
.other:
    mov bx, [bx]
    jmp .next
.done:
    ret

create:                     ; a new entry BX for `token`
    call find
    mov bx, [names_top]
    mov al, [token]
    xor ah, ah
    mov cx, ax
    add ax, bx
    add ax, E_NAME+1
    cmp ax, names+NAMES_SIZE
    ja .full
    mov [names_top], ax
    mov ax, [di]
    mov [bx], ax
    mov [di], bx
    push si
    mov si, token
    lea di, [bx+E_NAME]
    inc cx
    rep movsb
    pop si
    ret
.full:
    FAIL 'There are too many names.'

new_slot:                   ; AX bytes: AX = where
    mov dx, [slot_top]
    add ax, dx
    cmp ax, slots+SLOTS
    ja .full
    mov [slot_top], ax
    mov ax, dx
    ret
.full:
    FAIL 'There are too many variables.'

; ---- Signs, numbers and words ----

advance:                    ; the next one: tok, and what belongs to it
    mov word [word_at], 0
    mov byte [sym], 0
    call blanks
    mov [tok_at], si
    cmp al, 0
    je .end
    cmp al, "'"
    je .end
    cmp al, '"'
    je .text
    cmp al, '0'
    jb .sign
    cmp al, '9'
    jbe .number
    mov ah, al
    call upper_ah
    cmp ah, 'A'
    jb .sign
    cmp ah, 'Z'
    ja .sign
    jmp .name
.end:
    mov byte [tok], T_END
    ret
.text:
    inc si
    mov [str_at], si
.letter:
    mov al, [si]
    test al, al
    jz .text_end
    inc si
    cmp al, '"'
    jne .letter
    dec si
.text_end:
    mov ax, si
    sub ax, [str_at]
    mov [str_len], ax
    cmp byte [si], 0
    je .open
    inc si
.open:
    mov byte [tok], T_STR
    ret
.sign:
    inc si
    cmp al, '&'
    je .hex
    cmp al, '.'
    je .whole
    mov ah, [si]
    cmp al, '<'
    jne .greater
    mov bl, S_LE
    cmp ah, '='
    je .two
    mov bl, S_NE
    cmp ah, '>'
    je .two
.greater:
    cmp al, '>'
    jne .one
    mov bl, S_GE
    cmp ah, '='
    jne .one
.two:
    inc si
    mov al, bl
.one:
    mov [sym], al
    mov byte [tok], T_SYM
    ret
.whole:
    FAIL 'Numbers are whole here, without a point.'
.hex:
    mov ah, [si]
    call upper_ah
    cmp ah, 'H'
    jne .one
    inc si
    xor ax, ax
    xor dx, dx
.hex_digit:
    mov bh, ah
    mov ah, [si]
    call upper_ah
    mov bl, ah
    mov ah, bh
    sub bl, '0'
    cmp bl, 9
    jbe .hex_add
    sub bl, 'A'-'0'
    cmp bl, 5
    ja .number_end
    add bl, 10
.hex_add:
    inc si
    mov cx, 4
.shift:
    shl ax, 1
    rcl dx, 1
    loop .shift
    or al, bl
    jmp .hex_digit
.number:
    xor ax, ax
    xor dx, dx
.digit:
    mov cl, [si]
    sub cl, '0'
    cmp cl, 9
    ja .number_whole
    inc si
    xor ch, ch
    mov bx, ax              ; times 10
    mov di, dx
    shl ax, 1
    rcl dx, 1
    shl ax, 1
    rcl dx, 1
    add ax, bx
    adc dx, di
    shl ax, 1
    rcl dx, 1
    add ax, cx
    adc dx, 0
    js .big
    cmp di, 0CCCh
    ja .big
    jmp .digit
.big:
    FAIL 'This number is too big. The biggest is 2147483647.'
.number_whole:
    cmp byte [si], '.'
    je .whole
.number_end:
    mov [num], ax
    mov [num+2], dx
    mov byte [tok], T_NUM
    ret
.name:
    mov di, token+1
.name_letter:
    mov ah, [si]
    call upper_ah
    mov al, ah
    cmp al, '_'
    je .take
    cmp al, '0'
    jb .last
    cmp al, '9'
    jbe .take
    cmp al, 'A'
    jb .last
    cmp al, 'Z'
    ja .last
.take:
    inc si
    cmp di, token+31
    jae .name_letter
    stosb
    jmp .name_letter
.last:
    cmp al, '$'
    je .mark
    cmp al, '%'
    jne .named
.mark:
    inc si
    stosb
.named:
    mov ax, di
    sub ax, token+1
    mov [token], al
    mov byte [tok], T_NAME
    call find
    test bx, bx
    jz .done
    cmp byte [bx+E_KIND], K_WORD
    jne .done
    mov bx, [bx+E_VALUE]
    mov ax, [bx]
    cmp ax, 100h
    jae .word
    test al, al
    jz .word
    mov [sym], al
    mov byte [tok], T_SYM
.done:
    ret
.word:
    mov [word_at], bx
    mov byte [tok], T_WORD
    ret

expect:                     ; the sign AL, and behind it
    cmp al, [sym]
    jne .missing
    jmp advance
.missing:
    push ax
    call error_place
    mov dx, msg_should
    call say
    pop ax
    cmp al, 80h
    jae .word
    mov ah, al
    mov al, "'"
    call put_screen
    mov al, ah
    call put_screen
    mov al, "'"
    call put_screen
    jmp .said
.word:
    mov bx, words
.look:
    mov cl, [bx]
    xor ch, ch
    mov di, bx
    add di, cx
    cmp word [di+1], 0
    je .other
    cmp al, [di+1]
    jne .other
    cmp byte [di+2], 0
    je .this
.other:
    lea bx, [di+5]
    cmp byte [bx], 0
    jne .look
    jmp .said
.this:
    inc bx
    mov al, [bx]
    call put_screen
    loop .this
.said:
    mov dx, msg_here
    jmp compile_error.say

at_end:                     ; ZF: the statement is over
    cmp byte [tok], T_END
    je .done
    cmp byte [sym], ':'
    je .done
    cmp byte [sym], S_ELSE
.done:
    ret

compile_error:              ; DX = what is wrong
    push dx
    call error_place
    pop dx
.say:
    call say
    call new_line
    mov si, src             ; and the line itself
.next:
    lodsb
    test al, al
    jz .done
    call put_screen
    jmp .next
.done:
    call new_line
    call show_cursor
    mov sp, [compile_sp]
    mov byte [status], 1
    stc
    ret
error_place:
    cmp byte [column], 0
    je .fresh
    call new_line
.fresh:
    mov ax, [cline]
    test ax, ax
    jz .done
    push ax
    mov dx, msg_line
    call say
    pop ax
    xor dx, dx
    call say_number
    mov dx, msg_colon
    call say
.done:
    ret

; ---- Code ----

emit_b:                     ; AL
    push es
    push di
    mov es, [code]
    mov di, [here]
    stosb
    mov [here], di
    cmp di, CODE_SIZE-16
    pop di
    pop es
    ja emit_full
    ret
emit_w:                     ; AX
    call emit_b
    mov al, ah
    jmp emit_b
emit_full:
    FAIL 'The program is too long.'

emit_number:                ; DX:AX
%ifdef GAME
    push ax
    push dx
    mov bx, dx
    cwd
    cmp bx, dx
    pop dx
    pop ax
    jne .large
%endif
    mov bx, ax
    push ax
    cbw
    cmp ax, bx
    jne .long
    push dx
    cwd
    mov cx, dx
    pop dx
    cmp cx, dx
    jne .long
    EMIT SMALL
    pop ax
    jmp emit_b
.long:
    EMIT NUM
    pop ax
%ifdef GAME
    jmp emit_w
.large:
    FAIL 'Numbers go from -32768 to 32767 here.'
%else
    push dx
    call emit_w
    pop ax
    jmp emit_w
%endif

emit_op_word:               ; AL, then BX
    push bx
    call emit_b
    pop ax
    jmp emit_w

patch:                      ; all places in the list AX lead to where we are
    push es
    mov es, [code]
    mov bx, ax
    mov ax, [here]
.next:
    test bx, bx
    jz .done
    xchg ax, [es:bx]
    xchg ax, bx             ; BX = the next, AX = the place now
    push ax
    pop dx
    mov ax, [here]
    jmp .next
.done:
    pop es
    ret

emit_chain:                 ; a place in the list at BX
    mov ax, [bx]
    mov dx, [here]
    mov [bx], dx
    jmp emit_w

make_label:                 ; `token` from the word or number here
    cmp byte [tok], T_NUM
    je .number
    cmp byte [tok], T_NAME
    jne .wrong
    mov bl, [token]
    xor bh, bh
    mov cx, bx
.shift:
    mov al, [token+bx]
    mov [token+bx+1], al
    dec bx
    loop .shift
    jmp .mark
.number:
    push si
    mov ax, [num]
    mov dx, [num+2]
    mov di, digits
    call to_digits
    mov si, digits
    lodsb
    mov cl, al
    xor ch, ch
    mov di, token
    stosb
    inc di
    rep movsb
    pop si
.mark:
    mov byte [token+1], ':'
    inc byte [token]
    ret
.wrong:
    FAIL 'Where to? There should be the number of a line or the name of a label.'

label_here:                 ; from the word or number
    call make_label
    call find
    test bx, bx
    jz .new
    cmp byte [bx+E_KIND], K_AHEAD
    jne .twice
    push bx
    mov ax, [bx+E_VALUE]
    call patch
    pop bx
    jmp .set
.new:
    call create
.set:
    mov byte [bx+E_KIND], K_LABEL
    mov ax, [here]
    mov [bx+E_VALUE], ax
    ret
.twice:
    FAIL 'This line or label is there already.'

label_there:                ; the place of a label into the code, and behind it
    cmp byte [direct], 0
    jne .direct
    call make_label
    call find
    test bx, bx
    jnz .have
    call create
    mov byte [bx+E_KIND], K_AHEAD
    mov word [bx+E_VALUE], 0
.have:
    cmp byte [bx+E_KIND], K_LABEL
    je .known
    add bx, E_VALUE
    call emit_chain
    jmp advance
.known:
    mov ax, [bx+E_VALUE]
    call emit_w
    jmp advance
.direct:
    FAIL 'This works in a program. RUN starts it.'

; ---- Formulas ----

number:                     ; a formula that gives a number
    call formula
    cmp byte [type], 0
    jne .wrong
    ret
.wrong:
    FAIL 'There should be a number, not a text.'
text:
    call formula
    cmp byte [type], 0
    je .wrong
    ret
.wrong:
    FAIL 'There should be a text, not a number.'

; sign, level, operation for numbers, for texts
%macro SIGN 4
    db %1, %2, OP_%3, %4
%endmacro
signs:
    SIGN S_OR, 1, OR, 0
    SIGN S_XOR, 1, XOR, 0
    SIGN S_AND, 2, AND, 0
    SIGN '=', 4, EQ, OP_TEQ
    SIGN S_NE, 4, NE, OP_TNE
    SIGN '<', 4, LT, OP_TLT
    SIGN '>', 4, GT, OP_TGT
    SIGN S_LE, 4, LE, OP_TLE
    SIGN S_GE, 4, GE, OP_TGE
    SIGN '+', 5, ADD, OP_CAT
    SIGN '-', 5, SUB, 0
    SIGN S_MOD, 6, MOD, 0
    SIGN '*', 7, MUL, 0
    SIGN '/', 7, DIV, 0
    SIGN '\', 7, DIV, 0
    db 0

formula:
    mov al, 1
levels:                     ; everything that binds as strong as AL or stronger. [type] = 1 for a text
    cmp sp, stack_top-900
    jb .deep
%ifdef GAME
    inc byte [nesting]
    cmp byte [nesting], 24  ; the console has room for 32 numbers
    ja .deep
%endif
    push ax
    cmp byte [sym], S_NOT
    jne .first
    call advance
    mov al, 4
    call levels
    call .numbers
    EMIT NOT
    jmp .next
.first:
    call one
.next:
    pop ax
    push ax
    mov ah, [sym]
    test ah, ah
    jz .done
    mov bx, signs
.look:
    cmp byte [bx], 0
    je .done
    cmp ah, [bx]
    je .sign
    add bx, 4
    jmp .look
.sign:
    cmp [bx+1], al
    jb .done
    mov al, [type]
    push ax
    push bx
    call advance
    pop bx
    push bx
    mov al, [bx+1]
    inc al
    call levels
    pop bx
    pop ax
    cmp al, [type]
    jne .mixed
    mov cl, [bx+2]
    test al, al
    jz .emit
    mov cl, [bx+3]
    test cl, cl
    jz .no_text
    cmp cl, OP_CAT
    je .emit
    mov byte [type], 0
.emit:
    mov al, cl
    call emit_b
    jmp .next
.done:
%ifdef GAME
    dec byte [nesting]
%endif
    pop ax
    ret
.numbers:
    cmp byte [type], 0
    jne .no_text
    ret
.mixed:
    FAIL 'A number and a text do not go together. VAL makes a number, STR$ a text.'
.no_text:
    FAIL 'This does not work with texts.'
.deep:
    FAIL 'This formula is too complicated.'

one:                        ; a number, text, variable, function or something in brackets
    mov al, [tok]
    cmp al, T_NUM
    je .number
    cmp al, T_STR
    je .text
    cmp al, T_NAME
    je .variable
    cmp al, T_WORD
    je .function
    mov al, [sym]
    cmp al, '('
    je .brackets
    cmp al, '-'
    je .minus
    cmp al, '+'
    je .plus
    FAIL 'Something is missing here: a number, a text or a variable.'
.plus:
    call advance
    jmp one
.number:
    mov byte [type], 0
    mov ax, [num]
    mov dx, [num+2]
    call emit_number
    jmp advance
.text:
    call emit_text
    mov byte [type], 1
    jmp advance
.brackets:
    call advance
    call formula
    mov al, ')'
    jmp expect
.minus:
    call advance
    cmp byte [tok], T_NUM
    je .negative
    mov al, 8
    call levels
    call levels.numbers
    EMIT NEG
    ret
.negative:
    mov byte [type], 0
    mov ax, [num]
    mov dx, [num+2]
    call negate
    call emit_number
    jmp advance
.variable:
    call variable
    mov [type], bl
    push bx
    push ax
    mov al, OP_LDN
    test bh, bh
    jz .simple
    mov al, OP_LDNA
.simple:
    test bl, bl
    jz .load
    add al, 2               ; LDT behind LDN and STN, LDTA behind LDNA and STNA
.load:
    call emit_b
    pop ax
    call emit_w
    pop bx
    mov al, bh
    test al, al
    jz .done
    jmp emit_b
.done:
    ret
.function:
    mov bx, [word_at]
    mov bx, [bx+2]
    test bx, bx
    jz .none
    push bx
    call advance
    pop bx
    mov ax, [bx]            ; operation, type of the result
%ifdef GAME
    cmp al, 0FFh
    je .constant
%endif
    push ax
    inc bx
    inc bx
    cmp byte [bx], 0
    je .call
    push bx
    mov al, '('
    call expect
    pop bx
.argument:
    push bx
    mov al, [bx]
    cmp al, 'T'
    je .a_text
    cmp al, 'C'
    je .a_letter
    cmp al, 'D'
    je .a_most
    cmp al, 'F'
    je .a_file
    call number
    jmp .argued
.a_text:
    call text
    jmp .argued
.a_letter:
    call formula
    cmp byte [type], 0
    jne .argued
    EMIT CHR
    jmp .argued
.a_most:
    mov ax, 255
    cmp byte [sym], ')'
    je .left_out
    call .comma
    call number
    jmp .argued
.a_file:
    xor ax, ax
    cmp byte [sym], ')'
    je .left_out
    call .comma
    call file_number
    jmp .argued
.left_out:
    cwd
    call emit_number
.argued:
    pop bx
    inc bx
    mov al, [bx]
    test al, al
    jz .close
    cmp al, 'D'
    je .argument
    cmp al, 'F'
    je .argument
    push bx
    call .comma
    pop bx
    jmp .argument
.comma:
    mov al, ','
    jmp expect
.close:
    mov al, ')'
    call expect
.call:
    pop ax
    mov [type], ah
    jmp emit_b
%ifdef GAME
.constant:                  ; a word for a number
    mov al, ah
    xor ah, ah
    cwd
    mov byte [type], 0
    jmp emit_number
%endif
.none:
    FAIL 'This word is no function.'

file_number:                ; with or without #
    cmp byte [sym], '#'
    jne number
    call advance
    jmp number

emit_text:                  ; the text that is the token
    EMIT TEXT
    mov al, [str_len]
    call emit_b
    push si
    mov si, [str_at]
    mov cx, [str_len]
    jcxz .done
.next:
    lodsb
    call emit_b
    loop .next
.done:
    pop si
    ret

variable:                   ; the name here, and code for its indexes: AX = slot, BL = 1 for a text, BH = indexes
    cmp byte [tok], T_NAME
    jne .wrong
    xor cl, cl
    mov bl, [token]
    xor bh, bh
    cmp byte [token+bx], '$'
    jne .number
%ifdef GAME
    FAIL 'Texts are only in quotes here, behind PRINT.'
%endif
    inc cx
.number:
    push cx                 ; the type
    call blanks
    cmp al, '('
    je .array
    call find
    test bx, bx
    jnz .have
    call create
    mov byte [bx+E_KIND], K_VAR
    pop cx
    push cx
    mov ax, NUMBER
    test cl, cl
    jz .room
    mov ax, 2
.room:
    push bx
    call new_slot
    pop bx
    mov [bx+E_VALUE], ax
.have:
    push word [bx+E_VALUE]
    call advance
    pop ax
    pop bx
    xor bh, bh
    ret
.array:
    call array
    push ax
    call advance            ; the bracket
    call advance
    call number
    mov bh, 1
    cmp byte [sym], ','
    jne .close
    call advance
    call number
    mov bh, 2
.close:
    push bx
    mov al, ')'
    call expect
    pop bx
    pop ax
    pop cx
    mov bl, cl
    ret
.wrong:
    FAIL 'There should be a variable here.'

array:                      ; AX = slot of the array with this name
    mov bl, [token]
    xor bh, bh
    inc bx
    mov byte [token+bx], '('
    mov [token], bl
    call find
    test bx, bx
    jnz .have
    call create
    mov byte [bx+E_KIND], K_VAR
    push bx
    mov ax, 6
    call new_slot
    pop bx
    mov [bx+E_VALUE], ax
.have:
    mov ax, [bx+E_VALUE]
    ret

store:                      ; into the variable AX, BX
    push bx
    push ax
    mov al, OP_STN
    test bh, bh
    jz .simple
    mov al, OP_STNA
.simple:
    test bl, bl
    jz .emit
    add al, 2
.emit:
    call emit_b
    pop ax
    call emit_w
    pop bx
    mov al, bh
    test al, al
    jz .done
    jmp emit_b
.done:
    ret

; ---- Statements ----

compile:                    ; the source. Carry after a message
    mov [compile_sp], sp
    call reset_names
    call new_program
    mov byte [direct], 0
    call begin_code
    mov word [source_at], 0
    mov word [physical], 0
.line:
    call read_source
    jc .end
    call compile_line
    jmp .line
.end:
    mov bx, [block]
    cmp bx, blocks
    je .closed
    mov ax, [bx-BLOCK+8]
    mov [cline], ax
    mov byte [src], 0
    FAIL 'This IF, FOR, WHILE or DO has no end.'
.closed:
    EMIT END
    mov bx, names           ; is every label there?
.name:
    cmp bx, [names_top]
    jae .good
    cmp byte [bx+E_KIND], K_AHEAD
    je .missing
    mov al, [bx+E_NAME]
    xor ah, ah
    add bx, ax
    add bx, E_NAME+1
    jmp .name
.missing:
    push bx
    mov dx, msg_no_label
    call say
    pop bx
    mov cl, [bx+E_NAME]
    xor ch, ch
    dec cx
    add bx, E_NAME+2
.letter:
    mov al, [bx]
    call put_screen
    inc bx
    loop .letter
    call new_line
    mov byte [status], 1
    stc
    ret
.good:
    clc
    ret

compile_direct:             ; only the line `src`
    mov [compile_sp], sp
    mov byte [direct], 1
    call begin_code
    mov word [cline], 0
    mov si, src
    call advance
    call compile_line.statements
    cmp word [block], blocks
    jne .open
    EMIT END
    clc
    ret
.open:
    FAIL 'Here the end has to be in the same line, with : between the statements.'

begin_code:
    push es
    mov es, [code]
    mov word [es:0], 0
    mov word [es:2], 0
    mov word [es:4], 6
    pop es
    mov word [here], 6
    mov word [data_link], 2
    mov word [block], blocks
    ret

read_source:                ; the next line to `src`, or carry
    mov si, [source_at]
    mov cx, [source_len]
    cmp si, cx
    jae .end
    inc word [physical]
    mov ax, [physical]
    mov [cline], ax
    mov di, src
    push ds
    mov ds, [source]
.next:
    cmp si, cx
    jae .done
    lodsb
    cmp al, 10
    je .done
    cmp al, 13
    je .next
    test al, al
    jz .next
    cmp di, src+255
    jae .long
    stosb
    jmp .next
.done:
    pop ds
    mov byte [di], 0
    mov [source_at], si
    clc
    ret
.end:
    stc
    ret
.long:
    pop ds
    mov byte [di], 0
    FAIL 'A line cannot be longer than 254 letters.'

compile_line:
    mov si, src
    call advance
    cmp byte [tok], T_NUM
    jne .no_number
    mov ax, [num]
    mov [cline], ax
    call label_here
    call advance
.no_number:
    cmp byte [tok], T_NAME
    jne .statements
    cmp byte [si], ':'
    jne .statements
    call label_here
    call advance            ; the colon
.statements:
    call statements
    cmp byte [sym], S_ELSE
    jne .done
    mov bx, [block]         ; ELSE of an IF with many lines
    cmp bx, blocks
    je .no_if
    cmp byte [bx-BLOCK], B_IF
    jne .no_if
    call other_way
    call advance
    jmp .statements
.no_if:
    FAIL 'There is no IF for this ELSE.'
.done:
    ret

statements:                 ; up to the end of the line or ELSE
    cmp byte [tok], T_END
    je .done
    cmp byte [sym], S_ELSE
    je .done
    cmp byte [sym], ':'
    jne .one
    call advance
    jmp statements
.one:
%ifdef GAME
    mov byte [nesting], 0
%endif
    mov al, OP_STMT
    mov bx, [cline]
    call emit_op_word
    call statement
    call at_end
    je statements
.rest:
    FAIL 'The rest of this line cannot be understood.'
.done:
    ret

statement:
    cmp byte [tok], T_NAME
    je assign
    cmp byte [sym], '?'
    je s_print
    cmp byte [tok], T_WORD
    jne .none
    mov bx, [word_at]
    mov ax, [bx]
    test ax, ax
    jz .none
    jmp ax
.none:
    FAIL 'A statement cannot begin like this.'

s_let:
    call advance
assign:
    call variable
    push ax
    push bx
    mov al, '='
    call expect
    pop bx
    push bx
    call value_for
    pop bx
    pop ax
    jmp store
value_for:                  ; a formula of the type BL
    test bl, bl
    jz number
    jmp text

s_rem:
    mov byte [tok], T_END
    mov byte [sym], 0
    mov word [word_at], 0
    ret

s_print:
    call advance
%ifndef GAME
    cmp byte [sym], '#'
    jne .screen
    call file_number
    EMIT OUTPUT
    call at_end
    je .screen
    mov al, ','
    call expect
.screen:
%endif
    mov byte [newline], 1
.next:
    call at_end
    je .end
    cmp byte [sym], ';'
    je .close
    cmp byte [sym], ','
    je .tab
    call formula
    mov byte [newline], 1
    mov al, OP_PRN
    cmp byte [type], 0
    je .emit
    mov al, OP_PRT
.emit:
    call emit_b
    jmp .next
.tab:
    EMIT TAB
.close:
    mov byte [newline], 0
    call advance
    jmp .next
.end:
    cmp byte [newline], 0
    je .done
    EMIT CRLF
.done:
    ret

%ifndef GAME
s_input:
    call advance
    cmp byte [sym], '#'
    je .file
    call prompt
    jmp .fields
.file:
    call file_number
    EMIT READLINE
    mov al, ','
    call expect
.fields:
    call variable
    push ax
    push bx
    EMIT FIELD
    pop bx
    pop ax
    call store_field
    cmp byte [sym], ','
    jne .done
    call advance
    jmp .fields
.done:
    ret
store_field:                ; a text for the variable AX, BX
    test bl, bl
    jnz .text
    push ax
    push bx
    EMIT VAL
    pop bx
    pop ax
.text:
    jmp store

prompt:                     ; a text and what is behind it, then code that asks
    mov byte [ask], 1
    cmp byte [tok], T_STR
    jne .ask
    call emit_text
    EMIT PRT
    call advance
    cmp byte [sym], ','
    jne .question
    mov byte [ask], 0
    call advance
    jmp .ask
.question:
    mov al, ';'
    call expect
.ask:
    EMIT ASK
    mov al, [ask]
    jmp emit_b

s_line:
    call advance
    cmp word [word_at], W_INPUT
    je .input
    call point
    mov al, '-'
    call expect
    call point
    mov ax, 15
    mov byte [box], 0
    cmp byte [sym], ','
    jne .default
    call advance
    cmp byte [sym], ','
    je .default_box
    call number
    cmp byte [sym], ','
    jne .emit
    jmp .box
.default_box:
    mov ax, 15
    cwd
    call emit_number
.box:
    call advance
    cmp byte [token+1], 'B'
    jne .no_box
    cmp byte [tok], T_NAME
    jne .no_box
    inc byte [box]
    cmp byte [token], 1
    je .boxed
    cmp word [token], 'B'*256+2
    jne .no_box
    cmp byte [token+2], 'F'
    jne .no_box
    inc byte [box]
.boxed:
    call advance
    jmp .emit
.no_box:
    FAIL 'Behind the colour there can be B for a box or BF for a full one.'
.default:
    cwd
    call emit_number
.emit:
    EMIT LINE
    mov al, [box]
    jmp emit_b
.input:                     ; the whole line, with its commas
    call advance
    cmp byte [sym], '#'
    je .file
    mov byte [ask], 0
    cmp byte [tok], T_STR
    jne .ask
    call prompt             ; without a question mark
    push es
    mov es, [code]
    mov bx, [here]
    mov byte [es:bx-1], 0
    pop es
    jmp .variable
.ask:
    EMIT ASK
    xor al, al
    call emit_b
    jmp .variable
.file:
    call file_number
    EMIT READLINE
    mov al, ','
    call expect
.variable:
    call variable
    push ax
    push bx
    EMIT WHOLE
    pop bx
    pop ax
    jmp store_field

point:                      ; (x, y)
    mov al, '('
    call expect
    call number
    mov al, ','
    call expect
    call number
    mov al, ')'
    jmp expect
colour_or:                  ; ", colour" or white
    cmp byte [sym], ','
    jne .none
    call advance
    jmp number
.none:
    mov ax, 15
    cwd
    jmp emit_number

s_pset:
    call advance
    call point
    call colour_or
    EMIT PSET
    ret
s_circle:
    call advance
    call point
    mov al, ','
    call expect
    call number
    call colour_or
    EMIT CIRCLE
    ret
%endif

s_if:
    call advance
    call number
    EMIT JZ
    push word [here]
    xor ax, ax
    call emit_w
    cmp word [word_at], W_GOTO
    je .inline
    mov al, S_THEN
    call expect
    cmp byte [tok], T_END
    jne .inline
    mov al, B_IF            ; many lines
    call open_block
    pop ax
    mov [bx+2], ax
    ret
.inline:
    push word [block]
    call .part
    pop bx
    pop ax
    push bx
    cmp byte [sym], S_ELSE
    je .else
    pop bx
    jmp patch
.else:
    push ax
    EMIT JMP
    pop ax
    push word [here]
    push ax
    xor ax, ax
    call emit_w
    pop ax
    call patch
    call advance
    call .part
    pop ax
    pop bx
    jmp patch
.part:                      ; statements, or a line to go to
    push word [block]
    cmp byte [tok], T_NUM
    jne .statements
    EMIT JMP
    call label_there
    call at_end
    je .statements
    jmp statements.rest
.statements:
    call statements
    pop ax
    cmp ax, [block]
    je .good
    FAIL 'What begins in an IF with one line has to end there.'
.good:
    ret

other_way:                  ; the block BX-BLOCK is an IF: its first part ends here
    sub bx, BLOCK
    cmp word [bx+2], 0
    je .twice
    push bx
    EMIT JMP
    pop bx
    push bx
    add bx, 6
    call emit_chain
    pop bx
    mov ax, [bx+2]
    mov word [bx+2], 0
    jmp patch
.twice:
    FAIL 'This IF has an ELSE already.'

s_elseif:
    mov al, B_IF
    call top_block
    add bx, BLOCK
    call other_way
    call advance
    call number
    EMIT JZ
    mov bx, [block]
    mov ax, [here]
    mov [bx-BLOCK+2], ax
    xor ax, ax
    call emit_w
    mov al, S_THEN
    call expect
    ret

s_end:
    call advance
    cmp word [word_at], W_IF
    je .if
    EMIT END
    ret
.if:
    mov al, B_IF
    call top_block
    mov ax, [bx+2]
    call patch
    call close_block
    jmp advance

open_block:                 ; of the kind AL: BX
    mov bx, [block]
    cmp bx, blocks+BLOCKS*BLOCK
    jae .deep
    add word [block], BLOCK
    xor ah, ah
    mov [bx], ax
    xor ax, ax
    mov [bx+2], ax
    mov [bx+6], ax
    mov ax, [cline]
    mov [bx+8], ax
    ret
.deep:
    FAIL 'Too many blocks inside each other.'
top_block:                  ; BX = the last block, which has to be of the kind AL
    mov bx, [block]
    cmp bx, blocks
    je .none
    sub bx, BLOCK
    cmp al, [bx]
    jne .none
    ret
.none:
    FAIL 'Its beginning is missing: IF, FOR, WHILE or DO.'
close_block:                ; the last one: what leaves it leads here
    sub word [block], BLOCK
    mov bx, [block]
    mov ax, [bx+6]
    jmp patch

s_for:
    call advance
    call variable
    test bx, bx
    jnz .wrong
    push ax
    mov al, '='
    call expect
    call number
    pop bx
    push bx
    mov al, OP_STN
    call emit_op_word
    mov al, S_TO
    call expect
    call number
    mov ax, 2*NUMBER
    call new_slot
    push ax
    mov bx, ax
    mov al, OP_STN
    call emit_op_word
    cmp byte [sym], S_STEP
    jne .by_one
    call advance
    call number
    jmp .step
.by_one:
    EMIT SMALL
    mov al, 1
    call emit_b
.step:
    pop bx
    push bx
    add bx, NUMBER
    mov al, OP_STN
    call emit_op_word
    mov al, B_FOR
    call open_block
    pop word [bx+10]
    pop word [bx+4]
    mov ax, [here]
    mov [bx+2], ax
    push bx
    mov bx, [bx+4]
    mov al, OP_FORTEST
    call emit_op_word
    pop bx
    push bx
    mov ax, [bx+10]
    call emit_w
    pop bx
    add bx, 6
    jmp emit_chain
.wrong:
    FAIL 'FOR needs a simple variable for numbers.'

s_next:
    call advance
.one:
    mov al, B_FOR
    call top_block
    cmp byte [tok], T_NAME
    jne .any
    push bx
    call variable
    pop bx
    cmp ax, [bx+4]
    jne .other
.any:
    push bx
    mov bx, [bx+4]
    mov al, OP_FORNEXT
    call emit_op_word
    pop bx
    push bx
    mov ax, [bx+10]
    call emit_w
    pop bx
    mov ax, [bx+2]
    call emit_w
    call close_block
    cmp byte [sym], ','
    jne .done
    call advance
    jmp .one
.done:
    ret
.other:
    FAIL 'The last FOR has another variable.'

leave:                      ; code that leaves the block BX when the number is 0
    push bx
    EMIT JZ
    pop bx
    add bx, 6
    jmp emit_chain
turn:                       ; true to false
    EMIT SMALL
    xor al, al
    call emit_b
    EMIT EQ
    ret

s_while:
    mov al, B_WHILE
    call open_block
    mov ax, [here]
    mov [bx+2], ax
    push bx
    call advance
    call number
    pop bx
    jmp leave
s_wend:
    call advance
    mov al, B_WHILE
    call top_block
    push bx
    mov bx, [bx+2]
    mov al, OP_JMP
    call emit_op_word
    pop bx
    jmp close_block
s_do:
    mov al, B_DO
    call open_block
    mov ax, [here]
    mov [bx+2], ax
    push bx
    call advance
    cmp word [word_at], W_WHILE
    je .while
    cmp byte [sym], S_UNTIL
    pop bx
    jne .done
    push bx
    call advance
    call number
    call turn
    jmp .leave
.while:
    call advance
    call number
.leave:
    pop bx
    jmp leave
.done:
    ret
s_loop:
    mov al, B_DO
    call top_block
    push bx
    call advance
    mov al, OP_JMP
    cmp word [word_at], W_WHILE
    je .while
    cmp byte [sym], S_UNTIL
    jne .emit
    call advance
    call number
    mov al, OP_JZ
    jmp .emit
.while:
    call advance
    call number
    call turn
    mov al, OP_JZ
.emit:
    pop bx
    mov bx, [bx+2]
    call emit_op_word
    jmp close_block

s_exit:
    call advance
    mov al, B_FOR
    cmp word [word_at], W_FOR
    je .look
    mov al, B_DO
    cmp word [word_at], W_DO
    je .look
    mov al, B_WHILE
    cmp word [word_at], W_WHILE
    jne .what
.look:
    mov bx, [block]
.next:
    cmp bx, blocks
    je .none
    sub bx, BLOCK
    cmp al, [bx]
    jne .next
    push bx
    EMIT JMP
    pop bx
    add bx, 6
    call emit_chain
    jmp advance
.what:
    FAIL 'EXIT FOR, EXIT DO or EXIT WHILE?'
.none:
    FAIL 'There is nothing to leave here.'

s_goto:
    call advance
    EMIT JMP
    jmp label_there
s_gosub:
    call advance
    EMIT GOSUB
    jmp label_there
s_return:
    EMIT RETURN
    jmp advance

s_on:                       ; ON number GOTO or GOSUB one, two, three
    call advance
    call number
    mov ax, NUMBER
    call new_slot
    push ax
    mov bx, ax
    mov al, OP_STN
    call emit_op_word
    mov dl, OP_JMP
    cmp word [word_at], W_GOTO
    je .kind
    mov dl, OP_GOSUB
    cmp word [word_at], W_GOSUB
    je .kind
    FAIL 'There should be GOTO or GOSUB here.'
.kind:
    mov [on_kind], dl
    mov byte [on_count], 0
    mov word [on_exits], 0
.next:
    call advance
    inc byte [on_count]
    pop bx
    push bx
    mov al, OP_LDN
    call emit_op_word
    EMIT SMALL
    mov al, [on_count]
    call emit_b
    EMIT EQ
    EMIT JZ
    push word [here]
    xor ax, ax
    call emit_w
    mov al, [on_kind]
    call emit_b
    call label_there
    EMIT JMP
    mov bx, on_exits
    call emit_chain
    pop ax
    call patch
    cmp byte [sym], ','
    je .next
    pop bx
    mov ax, [on_exits]
    jmp patch

s_dim:
    call advance
    cmp byte [tok], T_NAME
    jne .wrong
    mov bl, [token]
    xor bh, bh
    mov al, NUMBER
    cmp byte [token+bx], '$'
    jne .size
    mov al, 2
.size:
    push ax
    call blanks
    cmp al, '('
    jne .simple
    call array
    push ax
    call advance
    call advance
    call number
    mov dl, 1
    cmp byte [sym], ','
    jne .one
    call advance
    call number
    mov dl, 2
.one:
    push dx
    mov al, ')'
    call expect
    EMIT DIM
    pop dx
    pop ax
    push dx
    call emit_w
    pop dx
    pop ax
    mov ah, al
    mov al, dl
    call emit_w
.more:
    cmp byte [sym], ','
    je s_dim
    ret
.simple:
    pop ax
    call variable
    jmp .more
.wrong:
    jmp variable.wrong

%ifndef GAME
s_data:                     ; raw: SI is right behind the word
    EMIT JMP
    push word [here]
    xor ax, ax
    call emit_w
    push es
    mov es, [code]
    mov bx, [data_link]
    mov ax, [here]
    mov [es:bx], ax
    pop es
.item:
    call blanks
    mov bx, si
    xor dx, dx
    cmp al, '"'
    je .quoted
.letter:
    mov al, [si]
    test al, al
    jz .cut
    cmp al, ','
    je .cut
    cmp al, ':'
    je .cut
    inc si
    jmp .letter
.cut:
    mov cx, si
    sub cx, bx
.blank:                     ; none at the end
    jcxz .emit
    mov di, bx
    add di, cx
    cmp byte [di-1], ' '
    ja .emit
    dec cx
    jmp .blank
.quoted:
    inc si
    mov bx, si
.in_quotes:
    mov al, [si]
    test al, al
    jz .end_quotes
    cmp al, '"'
    je .end_quotes
    inc si
    jmp .in_quotes
.end_quotes:
    mov cx, si
    sub cx, bx
    test al, al
    jz .emit
    inc si
.emit:
    mov al, cl
    call emit_b
    jcxz .emitted
.copy:
    mov al, [bx]
    inc bx
    call emit_b
    loop .copy
.emitted:
    call blanks
    cmp al, ','
    jne .end
    inc si
    jmp .item
.end:
    mov al, 0FFh
    call emit_b
    mov ax, [here]
    mov [data_link], ax
    xor ax, ax
    call emit_w
    pop ax
    call patch
    jmp advance

s_read:
    call advance
.next:
    call variable
    push ax
    push bx
    EMIT READ
    pop bx
    pop ax
    call store_field
    cmp byte [sym], ','
    jne .done
    call advance
    jmp .next
.done:
    ret
%else
s_data:                     ; numbers: how many, two bytes for each
    EMIT JMP
    push word [here]
    xor ax, ax
    call emit_w
    push es
    mov es, [code]
    mov bx, [data_link]
    mov ax, [here]
    mov [es:bx], ax
    pop es
    push ax
    xor al, al
    mov [on_count], al
    call emit_b
.item:
    call advance
    mov byte [box], 0
    cmp byte [sym], '-'
    jne .number
    inc byte [box]
    call advance
.number:
    cmp byte [tok], T_NUM
    jne .wrong
    mov ax, [num]
    mov bx, [num+2]
    cmp byte [box], 0
    je .plus
    neg ax
    not bx
    cmc
    adc bx, 0
.plus:
    cwd
    cmp bx, dx
    jne emit_number.large
    call emit_w
    inc byte [on_count]
    call advance
    cmp byte [sym], ','
    je .item
    mov ax, [here]
    mov [data_link], ax
    xor ax, ax
    call emit_w
    pop bx
    mov al, [on_count]
    push es
    mov es, [code]
    mov [es:bx], al
    pop es
    pop ax
    jmp patch
.wrong:
    FAIL 'DATA has only numbers here.'

s_read:
    call advance
.next:
    call variable
    push ax
    push bx
    EMIT READ
    pop bx
    pop ax
    call store
    cmp byte [sym], ','
    jne .done
    call advance
    jmp .next
.done:
    ret
%endif

s_restore:
    call advance
    EMIT RESTORE
    call at_end
    je .first
    jmp label_there
.first:
    xor ax, ax
    jmp emit_w

%ifndef GAME
s_open:                     ; OPEN name FOR INPUT, OUTPUT or APPEND AS #1; without FOR for a port
    call advance
    call text
    mov byte [box], 3
    cmp word [word_at], W_FOR
    jne .as
    call advance
    mov byte [box], 0
    cmp word [word_at], W_INPUT
    je .way
    inc byte [box]
    cmp word [word_at], W_OUTPUT
    je .way
    inc byte [box]
    cmp word [word_at], W_APPEND
    je .way
    FAIL 'FOR INPUT, FOR OUTPUT or FOR APPEND?'
.way:
    call advance
.as:
    mov al, S_AS
    call expect
    mov al, [box]
    push ax
    call file_number
    EMIT OPEN
    pop ax
    jmp emit_b
s_close:
    call advance
    call at_end
    jne .next
    EMIT CLOSEALL
    ret
.next:
    call file_number
    EMIT CLOSE
    cmp byte [sym], ','
    jne .done
    call advance
    jmp .next
.done:
    ret
%endif

s_locate:
    mov cx, OP_LOCATE
    jmp two_or_none
%ifndef GAME
s_color:
    mov cx, OP_COLOR
%endif

two_or_none:                ; two numbers, 0 for one that is left out
    push cx
    call advance
    cmp byte [sym], ','
    je .no_first
    call number
    jmp .second
.no_first:
    call zero
.second:
    cmp byte [sym], ','
    jne .no_second
    call advance
    call number
    jmp .emit
.no_second:
    call zero
.emit:
    pop ax
    jmp emit_b
zero:
    xor ax, ax
    cwd
    jmp emit_number

%macro WITH_NUMBERS 3       ; statement, operation, how many numbers
s_%1:
    mov cx, OP_%2+%3*256
    jmp with_numbers
%endmacro
%ifdef GAME
    WITH_NUMBERS tile, TILE, 3
    WITH_NUMBERS paint, PAINT, 3
    WITH_NUMBERS palette, PALETTE, 4
    WITH_NUMBERS background, BACKGROUND, 1
    WITH_NUMBERS sound, SOUND, 1
    WITH_NUMBERS record, KEEP, 2
%else
    WITH_NUMBERS screen, SCREEN, 1
    WITH_NUMBERS sound, SOUND, 2
    WITH_NUMBERS sleep, SLEEP, 1
    WITH_NUMBERS pause, PAUSE, 1
    WITH_NUMBERS out, OUT, 2
    WITH_NUMBERS poke, POKE, 3
%endif
with_numbers:
    push cx
    call advance
.next:
    call number
    pop cx
    dec ch
    jz .emit
    push cx
    mov al, ','
    call expect
    jmp .next
.emit:
    mov al, cl
    jmp emit_b

s_cls:
    EMIT CLS
    jmp advance
%ifndef GAME
s_beep:
    EMIT BEEP
    jmp advance
s_randomize:
    call advance
    call at_end
    je .clock
    call number
    jmp .emit
.clock:
    EMIT TICKS
.emit:
    EMIT RANDOMIZE
    ret
s_shell:
    call advance
    call text
    EMIT SHELL
    ret
%else
s_sprite:                   ; which, x, y, picture and, if it is there, look. Only which: away with it
    call advance
    call number
    cmp byte [sym], ','
    je .show
    EMIT AWAY
    ret
.show:
    mov byte [on_count], 3
.next:
    mov al, ','
    call expect
    call number
    dec byte [on_count]
    jnz .next
    cmp byte [sym], ','
    je .look
    call zero
    jmp .emit
.look:
    call advance
    call number
.emit:
    EMIT SPRITE
    ret
s_wait:
    call advance
    call at_end
    je .one
    call number
    jmp .emit
.one:
    mov ax, 1
    cwd
    call emit_number
.emit:
    EMIT WAIT
    ret
s_music:                    ; ON, OFF or a number
    call advance
    mov ax, 1
    cmp word [word_at], W_ON
    je .word
    dec ax
    cmp byte [tok], T_NAME
    jne .number
    cmp word [token], 'O'*256+3
    jne .number
    cmp word [token+2], 'FF'
    jne .number
.word:
    cwd
    call emit_number
    call advance
    jmp .emit
.number:
    call number
.emit:
    EMIT MUSIC
    ret
s_foreign:
    FAIL 'The console does not know this word. GBASIC.TXT has all that it knows.'
%endif

; ---- Words ----

%macro WORD_ 3              ; name, statement or sign, function
    db %%end-%%begin
%%begin:
    db %1
%%end:
    dw %2, %3
%endmacro
%macro FUNCTION 4           ; name, operation, type, arguments
    db %%end-%%begin
%%begin:
    db %1
%%end:
    dw 0, %%info
    [section .functions]
%%info:
    db OP_%2, %3, %4, 0
    __?SECT?__
%endmacro

%macro BOTH 4               ; name, statement, operation and arguments of the function
    db %%end-%%begin
%%begin:
    db %1
%%end:
    dw %2, %%info
    [section .functions]
%%info:
    db OP_%3, 0, %4, 0
    __?SECT?__
%endmacro
%macro CONSTANT 2           ; name, number up to 255
    db %%end-%%begin
%%begin:
    db %1
%%end:
    dw 0, %%info
    [section .functions]
%%info:
    db 0FFh, %2
    __?SECT?__
%endmacro

section .functions follows=.text align=1
section .text

words:
    WORD_ 'AND', S_AND, 0
    WORD_ 'OR', S_OR, 0
    WORD_ 'XOR', S_XOR, 0
    WORD_ 'MOD', S_MOD, 0
    WORD_ 'NOT', S_NOT, 0
    WORD_ 'THEN', S_THEN, 0
    WORD_ 'ELSE', S_ELSE, 0
    WORD_ 'TO', S_TO, 0
    WORD_ 'STEP', S_STEP, 0
    WORD_ 'UNTIL', S_UNTIL, 0
    WORD_ 'LET', s_let, 0
    WORD_ 'REM', s_rem, 0
    WORD_ 'PRINT', s_print, 0
    WORD_ 'IF', s_if, 0
W_IF equ $-4
    WORD_ 'ELSEIF', s_elseif, 0
    WORD_ 'END', s_end, 0
    WORD_ 'STOP', s_end, 0
    WORD_ 'FOR', s_for, 0
W_FOR equ $-4
    WORD_ 'NEXT', s_next, 0
    WORD_ 'WHILE', s_while, 0
W_WHILE equ $-4
    WORD_ 'WEND', s_wend, 0
    WORD_ 'DO', s_do, 0
W_DO equ $-4
    WORD_ 'LOOP', s_loop, 0
    WORD_ 'EXIT', s_exit, 0
    WORD_ 'GOTO', s_goto, 0
W_GOTO equ $-4
    WORD_ 'GOSUB', s_gosub, 0
W_GOSUB equ $-4
    WORD_ 'RETURN', s_return, 0
    WORD_ 'ON', s_on, 0
W_ON equ $-4
    WORD_ 'DIM', s_dim, 0
    WORD_ 'DATA', s_data, 0
    WORD_ 'READ', s_read, 0
    WORD_ 'RESTORE', s_restore, 0
    WORD_ 'LOCATE', s_locate, 0
    WORD_ 'CLS', s_cls, 0
    FUNCTION 'ABS', ABS, 0, 'N'
    FUNCTION 'SGN', SGN, 0, 'N'
    FUNCTION 'RND', RND, 0, 'N'
    FUNCTION 'TICKS', TICKS, 0, ''
%ifndef GAME
    WORD_ 'AS', S_AS, 0
    WORD_ 'INPUT', s_input, 0
W_INPUT equ $-4
    WORD_ 'LINE', s_line, 0
    WORD_ 'PSET', s_pset, 0
    WORD_ 'CIRCLE', s_circle, 0
    WORD_ 'SYSTEM', s_end, 0
    WORD_ 'OPEN', s_open, 0
    WORD_ 'OUTPUT', 0, 0
W_OUTPUT equ $-4
    WORD_ 'APPEND', 0, 0
W_APPEND equ $-4
    WORD_ 'CLOSE', s_close, 0
    WORD_ 'COLOR', s_color, 0
    WORD_ 'SCREEN', s_screen, 0
    WORD_ 'BEEP', s_beep, 0
    WORD_ 'SOUND', s_sound, 0
    WORD_ 'SLEEP', s_sleep, 0
    WORD_ 'PAUSE', s_pause, 0
    WORD_ 'RANDOMIZE', s_randomize, 0
    WORD_ 'OUT', s_out, 0
    WORD_ 'POKE', s_poke, 0
    WORD_ 'SHELL', s_shell, 0
    FUNCTION 'LEN', LEN, 0, 'T'
    FUNCTION 'ASC', ASC, 0, 'T'
    FUNCTION 'VAL', VAL, 0, 'T'
    FUNCTION 'CHR$', CHR, 1, 'N'
    FUNCTION 'STR$', STR, 1, 'N'
    FUNCTION 'HEX$', HEX, 1, 'N'
    FUNCTION 'LEFT$', LEFT, 1, 'TN'
    FUNCTION 'RIGHT$', RIGHT, 1, 'TN'
    FUNCTION 'MID$', MID, 1, 'TND'
    FUNCTION 'INSTR', INSTR, 0, 'TT'
    FUNCTION 'UCASE$', UCASE, 1, 'T'
    FUNCTION 'LCASE$', LCASE, 1, 'T'
    FUNCTION 'SPACE$', SPACE, 1, 'N'
    FUNCTION 'STRING$', STRING, 1, 'NC'
    FUNCTION 'INKEY$', INKEY, 1, ''
    FUNCTION 'INPUT$', INPUTS, 1, 'NF'
    FUNCTION 'TIMER', TIMER, 0, ''
    FUNCTION 'TIME$', TIMES, 1, ''
    FUNCTION 'DATE$', DATES, 1, ''
    FUNCTION 'COMMAND$', COMMAND, 1, ''
    FUNCTION 'INP', INP, 0, 'N'
    FUNCTION 'PEEK', PEEK, 0, 'NN'
    FUNCTION 'POINT', POINT, 0, 'NN'
    FUNCTION 'EOF', EOF, 0, 'N'
    FUNCTION 'LOC', LOC, 0, 'N'
%else
    WORD_ 'INPUT', s_foreign, 0
    WORD_ 'LINE', s_foreign, 0
    WORD_ 'PSET', s_foreign, 0
    WORD_ 'CIRCLE', s_foreign, 0
    WORD_ 'COLOR', s_foreign, 0
    WORD_ 'SCREEN', s_foreign, 0
    WORD_ 'BEEP', s_foreign, 0
    WORD_ 'SLEEP', s_foreign, 0
    WORD_ 'PAUSE', s_foreign, 0
    WORD_ 'RANDOMIZE', s_foreign, 0
    WORD_ 'OUT', s_foreign, 0
    WORD_ 'POKE', s_foreign, 0
    WORD_ 'SHELL', s_foreign, 0
    WORD_ 'OPEN', s_foreign, 0
    WORD_ 'CLOSE', s_foreign, 0
    WORD_ 'SYSTEM', s_foreign, 0
    WORD_ 'AS', s_foreign, 0
    WORD_ 'PAINT', s_paint, 0
    WORD_ 'PALETTE', s_palette, 0
    WORD_ 'BACKGROUND', s_background, 0
    WORD_ 'SPRITE', s_sprite, 0
    WORD_ 'WAIT', s_wait, 0
    WORD_ 'MUSIC', s_music, 0
    WORD_ 'SOUND', s_sound, 0
    BOTH 'TILE', s_tile, LOOK, 'NN'
    BOTH 'RECORD', s_record, BEST, 'N'
    FUNCTION 'PAD', PAD, 0, 'N'
    FUNCTION 'HIT', HIT, 0, 'N'
    FUNCTION 'TOUCH', TOUCH, 0, 'NN'
    CONSTANT 'BUTTON_A', 1
    CONSTANT 'BUTTON_B', 2
    CONSTANT 'SELECT', 4
    CONSTANT 'START', 8
    CONSTANT 'UP', 16
    CONSTANT 'DOWN', 32
    CONSTANT 'LEFT', 64
    CONSTANT 'RIGHT', 128
%endif
    db 0

%ifndef GAME
msg_hello   db 'Hayloft BASIC. HELP shows how it works, SYSTEM goes back to DOS.', 13, 10, '$'
msg_ok      db 'Ok', 13, 10, '$'
msg_usage   db 'BASIC            at once', 13, 10
            db 'BASIC GAME       runs GAME.BAS', 13, 10
            db 'BASIC /C GAME    makes GAME.COM, which needs no BASIC', 13, 10, '$'
msg_which   db 'Which file? Write its name, too.', 13, 10, '$'
msg_ready   db ' is ready.', 13, 10, '$'
msg_line_number db 'Lines have numbers up to 65535.', 13, 10, '$'
msg_more    db '-- any key: more, Esc: enough --$'
msg_no_more db '                                ', 13, '$'
msg_help    db 'A line works at once:    PRINT 6*7', 13, 10
            db 'With a number it goes into the program:', 13, 10
            db '                         10 FOR I=1 TO 5', 13, 10
            db '                         20 PRINT "Hello", I', 13, 10
            db '                         30 NEXT I', 13, 10
            db 'RUN     starts it        LIST    shows it, LIST 100 from line 100', 13, 10
            db 'NEW     forgets it       SAVE GAME, LOAD GAME    a file GAME.BAS', 13, 10
            db 'FILES   what there is    EDIT GAME               in the editor', 13, 10
            db 'MAKE GAME                makes GAME.COM for everybody', 13, 10
            db 'SYSTEM  back to DOS      Ctrl+C                  stops a program', 13, 10
            db 'Programs from a file need no numbers in front. All words are in BASIC.TXT.', 13, 10, '$'
%endif
msg_no_program db 'There is no such program.$'
msg_too_long db 'The program is too long: 40 KB at most.', 13, 10, '$'
msg_should  db 'There should be $'
msg_here    db ' here.$'
msg_no_label db 'There is no line or label $'

section .bss
buckets     resw BUCKETS
names_top   resw 1
slot_top    resw 1
source_len  resw 1
source_at   resw 1
physical    resw 1
cline       resw 1
compile_sp  resw 1
here        resw 1
data_link   resw 1
block       resw 1
blocks      resb BLOCKS*BLOCK
tok         resb 1
tok_at      resw 1
sym         resb 1
word_at     resw 1
num         resd 1
str_at      resw 1
str_len     resw 1
token       resb 40
type        resb 1
newline     resb 1
ask         resb 1
box         resb 1
direct      resb 1
on_kind     resb 1
nesting     resb 1
on_count    resb 1
on_exits    resw 1
from        resw 1
listed      resb 1
rest_at     resb 1
new_line_at resw 1
shell_plain resb 1
file_name   resb 80
src         resb 262
names       resb NAMES_SIZE
section .text
