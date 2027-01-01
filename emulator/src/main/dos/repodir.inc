; What REPO does with directories: it builds a program before it sends it, and it puts others where DOS finds them.
; The archive only says what a directory is for. Nothing that it or a stranger sends can choose another place.

FOR_GAMES   equ 1           ; \GAMES, for all of them
FOR_PROGRAM equ 2           ; \NAME
FOR_SOURCE  equ 3           ; NAME in this directory, or this one when it has the name already. We stay there

where_am_i:                 ; to DI, with a 0. Its end in DI
    push ax
    push dx
    push si
    mov ah, 19h
    int 21h
    add al, 'A'
    stosb
    mov ax, ':\'
    stosw
    mov si, di
    xor dl, dl
    mov ah, 47h
    int 21h
.end:
    cmp byte [di], 0
    je .done
    inc di
    jmp .end
.done:
    pop si
    pop dx
    pop ax
    ret

go_back_there:              ; where we began
    mov dl, [old_place]
    sub dl, 'A'
    mov ah, 0Eh
    int 21h
    mov dx, old_place
    mov ah, 3Bh
    int 21h
    ret

enter_folder:               ; DX = directory, which it makes if necessary. Carry when that does not work
    mov ah, 3Bh
    int 21h
    jnc .done
    push dx
    mov ah, 39h
    int 21h
    pop dx
    jc .done
    mov ah, 3Bh
    int 21h
.done:
    ret

good_name:                  ; SI. Carry when it is more than a plain name of a directory. Keeps SI
    push si
    mov cx, 9
.next:
    lodsb
    test al, al
    jz .end
    cmp al, '-'
    je .good
    cmp al, '_'
    je .good
    cmp al, '0'
    jb .bad
    cmp al, '9'
    jbe .good
    cmp al, 'A'
    jb .bad
    cmp al, 'Z'
    ja .bad
.good:
    loop .next
.bad:
    pop si
    stc
    ret
.end:
    cmp cx, 9               ; empty?
    je .bad
    pop si
    clc
    ret

answer_folder:              ; the question at SI. Carry when it does not work, or [target] = where we are now
    lodsb
    mov bl, al
    call good_name
    jc .done
    cmp bl, FOR_SOURCE
    je .source
    push ds                 ; programs live on the hard disk, if there is one
    mov ax, 40h
    mov ds, ax
    mov al, [75h]
    pop ds
    test al, al
    jz .drive
    mov dl, 2
    mov ah, 0Eh
    int 21h
.drive:
    mov dx, path_root
    mov ah, 3Bh
    int 21h
    mov dx, path_games
    cmp bl, FOR_GAMES
    je .enter
.named:
    mov dx, si
.enter:
    call enter_folder
    jc .done
.there:
    mov di, target
    call where_am_i
    clc
.done:
    ret
.source:
    mov byte [stay], 1
    mov di, target          ; do we stand in it already?
    call where_am_i
.back:
    dec di
    cmp byte [di], '\'
    jne .back
    inc di
    push si
.letter:
    lodsb
    cmp al, [di]
    jne .other
    inc di
    test al, al
    jnz .letter
    pop si
    jmp .there
.other:
    pop si
    jmp .named

; ---- A name that starts it, and an icon ----

exists:                     ; DX. Carry when there is no such file
    push cx
    mov ax, 4300h
    int 21h
    pop cx
    ret

add_word:                   ; SI to DI without its 0
    lodsb
    test al, al
    jz .done
    stosb
    jmp add_word
.done:
    ret

make_starter:               ; for the name at SI, whose program is at SI+9. AL = 0 when it starts from everywhere, AH = 0 with an icon
    mov word [made], 0101h
    mov byte [si+21], 0
    mov byte [si+8], 0
    call good_name
    jc .done
    mov [starter], si
    cmp byte [target], 'C'
    jne .done
    mov dx, path_freedos
    call exists
    jc .done
    mov bx, dot_com         ; another program with this name comes first
    call .path
    call exists
    jnc .done
    mov bx, dot_exe
    call .path
    call exists
    jnc .done
    mov bx, dot_bat
    call .path
    mov ax, 3D00h
    int 21h
    jc .write
    mov bx, ax              ; one of ours may go
    push dx
    mov dx, text_line
    mov cx, mark_size
    mov ah, 3Fh
    int 21h
    call close
    pop dx
    push dx
    mov si, text_line
    mov di, starter_text
    mov cx, mark_size
    repe cmpsb
    pop dx
    jne .icon
.write:
    xor cx, cx
    mov ah, 3Ch
    int 21h
    jc .icon
    mov bx, ax
    mov di, text_line
    mov si, starter_text
    call add_word
    mov si, [starter]
    call add_word
    mov ax, 0A0Dh
    stosw
    mov si, [starter]
    add si, 9
.main:                      ; without its ending
    lodsb
    cmp al, '.'
    je .arguments
    test al, al
    jz .arguments
    stosb
    jmp .main
.arguments:
    mov si, starter_end
    call add_word
    mov dx, text_line
    mov cx, di
    sub cx, dx
    mov ah, 40h
    int 21h
    pushf
    call close
    popf
    jc .icon
    mov byte [made], 0
.icon:
    call make_icon
.done:
    mov ax, [made]
    ret
.path:                      ; DX = C:\FREEDOS\NAME and the ending BX
    mov di, text_path
    mov si, path_freedos
    call add_word
    mov al, '\'
    stosb
    mov si, [starter]
    call add_word
    mov si, bx
    call add_word
    mov byte [di], 0
    mov dx, text_path
    ret

LINKS       equ 900         ; about as much as Vikna reads

make_icon:                  ; a line in VIKNA.INI
    mov dx, path_vikna
    call exists
    jc .done
    mov di, text_line       ; the line: our place and the program
    mov si, target
    call add_word
    mov al, '\'
    stosb
    mov si, [starter]
    add si, 9
    call add_word
    mov ax, 0A0Dh
    stosw
    sub di, text_line
    mov [line_size], di
    mov dx, path_ini
    mov ax, 3D02h
    int 21h
    jnc .open
    mov dx, path_ini
    xor cx, cx
    mov ah, 3Ch
    int 21h
    jc .done
    mov bx, ax
    mov dx, text_pattern
    mov cx, 3
    mov ah, 40h
    int 21h
    jmp .add
.open:
    mov bx, ax
    mov dx, output          ; our last answer has arrived
    mov cx, LINKS
    mov ah, 3Fh
    int 21h
    jc .close
    cmp ax, LINKS
    jae .close
    mov si, output          ; is it there?
    mov cx, ax
.look:
    cmp cx, [line_size]
    jb .add
    push cx
    push si
    mov di, text_line
    mov cx, [line_size]
    repe cmpsb
    pop si
    pop cx
    je .there
    inc si
    loop .look
.add:
    mov dx, text_line
    mov cx, [line_size]
    mov ah, 40h
    int 21h
    jc .close
.there:
    mov byte [made+1], 0
.close:
    call close
.done:
    ret

; ---- Building ----

is_command:                 ; SI = a word in capitals. Zero flag when the command begins with it
    mov di, command
.next:
    lodsb
    mov ah, [di]
    test al, al
    jz .end
    cmp ah, 'a'
    jb .same
    and ah, 0DFh
.same:
    inc di
    cmp al, ah
    je .next
    ret
.end:
    cmp ah, ' '
    jbe .yes
    ret
.yes:
    cmp al, al
    ret

build_first:                ; REPO BUILD, and REPO COMMIT when something is new. Carry when it failed, zero flag after REPO BUILD
    mov byte [forced], 1
    mov si, word_build
    call is_command
    je .look
    mov byte [forced], 0
    mov si, word_commit
    call is_command
    jne .nothing
.look:
    mov dx, state_name      ; PROGRAM NAME game
    mov ax, 3D00h
    int 21h
    jc .no_program
    mov bx, ax
    mov dx, text_line
    mov cx, 30
    mov ah, 3Fh
    int 21h
    call close
    mov si, text_line
    mov di, word_program
    mov cx, 8
    repe cmpsb
    jne .no_program
    mov di, project
    mov cx, 8
.name:
    lodsb
    cmp al, ' '
    jbe .named
    stosb
    loop .name
    lodsb
.named:
    mov byte [di], 0
    mov al, [si]
    mov [is_game], al
    mov word [ending], dot_com
    cmp al, 'g'
    jne .ending
    mov word [ending], dot_nes
.ending:
    mov dx, file_build      ; what the author wants
    mov bp, cmd_build
    call exists
    jnc .found
    mov bx, dot_bas
    call project_file
    call exists
    mov bp, commands
    jnc .kind
    mov bx, dot_asm
    call project_file
    call exists
    jc .no_source
    mov bp, commands+4
.kind:
    cmp byte [is_game], 'g'
    je .command
    inc bp
    inc bp
.command:
    mov bp, [ds:bp]
.found:
    cmp byte [forced], 0
    jne .build
    call is_old
    jc .nothing
.build:
    mov dx, msg_building
    call print
    mov si, bp
    call run
    jc .failed
    cmp bp, cmd_build
    je .built
    mov bx, [ending]
    call project_file
    call exists
    jc .failed
.built:
    cmp byte [forced], 0
    je .nothing
    mov dx, msg_built
    call print
.end:
    cmp al, al              ; zero, no carry
    ret
.nothing:
    or al, 1
    ret
.no_program:
    mov dx, msg_no_program
    jmp .without
.no_source:
    mov dx, msg_no_source
.without:
    cmp byte [forced], 0
    je .nothing
    call print
    stc
    ret
.failed:
    mov dx, msg_failed
    call print
    stc
    ret

project_file:               ; DX = name of the project with the ending BX
    mov di, text_path
    mov si, project
    call add_word
    mov si, bx
    call add_word
    mov byte [di], 0
    mov dx, text_path
    ret

is_old:                     ; no carry when a file here is as new as the program, or there is no program
    mov dx, transfer_area
    mov ah, 1Ah
    int 21h
    mov bx, [ending]
    call project_file
    xor cx, cx
    mov ah, 4Eh
    int 21h
    jc .old
    mov ax, [transfer_area+16h]
    mov [built], ax
    mov ax, [transfer_area+18h]
    mov [built+2], ax
    mov dx, all_files
    xor cx, cx
    mov ah, 4Eh
.next:
    int 21h
    jc .done
    mov si, transfer_area+1Eh
    mov di, text_repo
    mov cx, 5
    repe cmpsb
    je .other
    mov si, transfer_area+1Eh
    mov di, text_path
.letter:
    lodsb
    cmp al, [di]
    jne .compare
    inc di
    test al, al
    jnz .letter
    jmp .other              ; the program itself
.compare:
    mov ax, [transfer_area+18h]
    cmp ax, [built+2]
    ja .old
    jb .other
    mov ax, [transfer_area+16h]
    cmp ax, [built]
    jae .old
.other:
    mov ah, 4Fh
    jmp .next
.old:
    clc
.done:
    ret

run:                        ; the command at SI for COMMAND.COM, with the project for each %. Carry when it failed
    push bp
    mov di, shell_tail+1
    mov dx, si
    mov si, slash_c
    call add_word
    mov si, dx
.next:
    lodsb
    test al, al
    jz .ready
    cmp al, '%'
    je .name
    stosb
    jmp .next
.name:
    push si
    mov si, project
    call add_word
    pop si
    jmp .next
.ready:
    mov byte [di], 13
    mov ax, di
    sub ax, shell_tail+1
    mov [shell_tail], al
    push es                 ; where COMMAND.COM is
    mov es, [2Ch]
    xor di, di
.variable:
    mov si, comspec
    mov bx, di
.compare:
    lodsb
    test al, al
    jz .found
    cmp al, [es:di]
    jne .skip
    inc di
    jmp .compare
.skip:
    mov di, bx
    xor al, al
    mov cx, 0FFFFh
    repne scasb
    cmp byte [es:di], 0
    jne .variable
    pop es
    pop bp
    stc
    ret
.found:
    mov dx, di
    mov ax, es
    pop es
    mov [parameters+4], cs
    mov [parameters+8], cs
    mov [parameters+12], cs
    push ds
    push es
    mov [kept], sp
%ifdef WINDOW
    push ax
    push dx
    call vk_close           ; it needs the whole screen
    pop dx
    pop ax
%endif
    mov ds, ax
    mov bx, parameters
    mov ax, 4B00h
    int 21h
    cli                     ; an old DOS does not keep the stack
    mov cx, cs
    mov ss, cx
    mov sp, [cs:kept]
    sti
    pop es
    pop ds
    pop bp
    cld
    jc .over
    mov ah, 4Dh             ; how it ended
    int 21h
    cmp al, 1
    cmc
.over:
%ifdef WINDOW
    pushf
    jnc .open
    mov dx, msg_key         ; people want to read what is wrong
    mov ah, 9
    int 21h
    xor ah, ah
    int 16h
.open:
    push bp
    call vk_open
    pop bp
    mov byte [pane_new], 1
    popf
%endif
    ret
%ifdef WINDOW
msg_key     db 13, 10, 'Press any key.$'
%endif

kept        dw 0
parameters  dw 0, shell_tail, 0, 5Ch, 0, 6Ch, 0
comspec     db 'COMSPEC=', 0
slash_c     db ' /C ', 0
path_root   db '\', 0
path_games  db 'GAMES', 0
path_freedos db 'C:\FREEDOS', 0
path_vikna  db 'C:\FREEDOS\VIKNA.COM', 0
path_ini    db 'C:\FREEDOS\VIKNA.INI', 0
text_pattern db 0B1h, 13, 10
starter_text db '@rem REPO', 13, 10
mark_size   equ $-starter_text
            db '@echo off', 13, 10, 'C:', 13, 10, 'cd \', 0
starter_end db ' %1 %2 %3 %4 %5 %6 %7 %8 %9', 13, 10, 0
state_name  db 'REPO.DAT', 0
word_program db 'PROGRAM '
word_build  db 'BUILD', 0
word_commit db 'COMMIT', 0
text_repo   db 'REPO.'
dot_bas     db '.BAS', 0
dot_asm     db '.ASM', 0
dot_com     db '.COM', 0
dot_exe     db '.EXE', 0
dot_bat     db '.BAT', 0
dot_nes     db '.NES', 0
file_build  db 'BUILD.BAT', 0
cmd_build   db 'BUILD %', 0
commands    dw cmd_gbasic, cmd_basic, cmd_asm65, cmd_tinyasm
cmd_gbasic  db 'GBASIC %', 0
cmd_basic   db 'BASIC /C %', 0
cmd_asm65   db 'ASM65 %', 0
cmd_tinyasm db 'TINYASM -f bin %.ASM -o %.COM', 0
msg_building db 'Building...', 13, 10, '$'
msg_built   db 'It is ready.', 13, 10, '$'
msg_failed  db 'It could not be built, so nothing was sent.', 13, 10
            db 'GBASIC and ASM65 come with the game kit, BASIC and TINYASM with the programming', 13, 10, 'kit.', 13, 10, '$'
msg_no_program db 'This directory has no program from REPO NEW.', 13, 10, '$'
msg_no_source db 'There is no .BAS, .ASM or BUILD.BAT with its name here.', 13, 10, '$'

section .bss
old_place   resb 72
target      resb 72
text_path   resb 32
text_line   resb 150
line_size   resw 1
starter     resw 1
made        resw 1
project     resb 9
is_game     resb 1
forced      resb 1
ending      resw 1
built       resd 1
shell_tail        resb 80
stay        resb 1
run_after   resb 1
section .text
