; GAME: the desk of someone who makes games for the 8-bit console. Shows the games of this directory and calls
; EDIT, TILES, TUNES, GBASIC or ASM65, TRY, BURN, LABEL and REPO for the one that is chosen.
; Build with emulator/tools/build_dos.sh.

cpu 8086
org 100h

GAMES       equ 64          ; the most that are listed
ENTRY       equ 12          ; name with 0, kind, what there is
KIND        equ 9           ; 0 BASIC, 1 assembler
HAS         equ 10          ; 1 pictures, 2 music, 4 cartridge
SHOWN       equ 12
PLAIN       equ 07h
BRIGHT      equ 0Fh
TITLE       equ 70h

start:
    cld
    mov sp, stack_top
    mov bx, stack_top+15
    mov cl, 4
    shr bx, cl
    mov ah, 4Ah
    int 21h
    mov di, bss_begin
    mov cx, stack_top-256
    sub cx, di
    xor al, al
    rep stosb
    mov dx, on_error        ; an error of a disk fails, without a question of DOS
    mov ax, 2524h
    int 21h
    mov dx, on_break
    mov ax, 2523h
    int 21h
    mov dx, transfer
    mov ah, 1Ah
    int 21h
    call read_games
    cmp word [count], 0
    jne .there
    mov dx, folder          ; where INSTALL puts them
    mov ah, 3Bh
    int 21h
    jc .there
    call read_games
.there:
    call desk
    jmp loop_

on_error:
    mov al, 3
on_break:
    iret

loop_:
    call draw_list
    xor ah, ah
    int 16h
    push ax
    mov si, msg_empty
    call say
    pop ax
    mov bx, keys
.look:
    mov cx, [bx]
    jcxz loop_
    test ch, ch             ; a scan code, or else a letter
    jz .letter
    cmp ah, ch
    je .this
.other:
    add bx, 4
    jmp .look
.letter:
    push ax
    or al, 20h
    cmp al, cl
    pop ax
    jne .other
.this:
    mov bx, [bx+2]
    cmp word [count], 0
    jne .do
    cmp bx, k_edit          ; without a game only a few of them work
    jb .do
    mov si, msg_none
    call say
    jmp loop_
.do:
    call bx
    jmp loop_
keys:
    dw 4800h, k_up, 5000h, k_down, 0100h, k_quit, 'n', k_new, 'h', k_help, 1C00h, k_edit, 'e', k_edit
    dw 'p', k_pictures, 'm', k_music, 'b', k_build, 't', k_try, 'w', k_write, 'l', k_label, 's', k_share, 0

k_quit:
    call text_mode
    mov ax, 4C00h
    int 21h
k_up:
    cmp word [chosen], 0
    je nothing
    dec word [chosen]
nothing:
    ret
k_down:
    mov ax, [chosen]
    inc ax
    cmp ax, [count]
    jae nothing
    mov [chosen], ax
    ret

k_help:
    mov si, cmd_help
    jmp run_quiet

k_new:
    mov si, msg_name
    mov cx, 8
    call ask
    jc nothing
    mov si, answer          ; only what every file name may have
.check:
    lodsb
    test al, al
    jz .checked
    cmp al, '_'
    je .check
    cmp al, '-'
    je .check
    cmp al, '0'
    jb .bad
    cmp al, '9'
    jbe .check
    cmp al, 'A'
    jb .bad
    cmp al, 'Z'
    jbe .check
.bad:
    mov si, msg_bad_name
    jmp say
.checked:
    mov si, msg_language
    call say
.language:
    xor ah, ah
    int 16h
    cmp al, 27
    je .stop
    or al, 20h
    cmp al, 'b'
    mov bl, 0
    je .chosen
    cmp al, 'a'
    jne .language
    inc bx
.chosen:
    mov si, answer
    mov di, new
    mov cx, 9
    rep movsb
    mov [new+KIND], bl
    mov si, new
    mov bx, dot_bas
    call exists
    jnc .there
    mov si, new
    mov bx, dot_asm
    call exists
    jnc .there
    mov si, cmd_new_basic
    cmp byte [new+KIND], 0
    je .copy
    mov si, cmd_new_asm
.copy:
    mov bx, new
    call run
    call read_games
    mov si, new             ; and choose it
    call choose
    call desk
    mov si, msg_made
    jmp say
.there:
    mov si, msg_there
    jmp say
.stop:
    mov si, msg_empty
    jmp say

k_edit:                     ; what stands before here works without a game
    mov si, cmd_edit_basic
    call game
    cmp byte [bx+KIND], 0
    je run_quiet
    mov si, cmd_edit_asm
    jmp run_quiet
k_pictures:
    mov si, cmd_tiles
    jmp run_quiet
k_music:
    mov si, cmd_tunes
    jmp run_quiet
k_share:
    mov si, cmd_share
    call game
    call run
    call pause
    jmp back
k_build:
    call build
    call pause
    jmp back
k_try:
    call build
    jc .bad
    mov si, cmd_try
    call game
    call run
    jnc back
.bad:
    call pause
    jmp back
k_write:
    mov si, msg_chips
    mov cx, 2
    call ask
    jc nothing
    call build
    jc .bad
    mov si, cmd_burn
    call game
    call run
.bad:
    call pause
    jmp back

k_label:
    call game
    mov si, bx
    mov bx, dot_bmp
    call exists
    mov si, msg_no_picture
    jc .say
    mov si, msg_labels
    mov cx, 2
    call ask
    jc .done
    mov si, cmd_label
    call game
    call run
    call pause
    jmp back
.say:
    jmp say
.done:
    ret

build:                      ; carry when there is a mistake in it
    call game
    mov si, cmd_gbasic
    cmp byte [bx+KIND], 0
    je run
    mov si, cmd_asm65
    jmp run

run_quiet:                  ; a program that needs the whole screen; wait only when something went wrong
    call game
    call run
    jnc back
    call pause
back:                       ; from a program: the files may be others now
    mov si, new
    call game_name
    call read_games
    mov si, new
    call choose
    jmp desk

game:                       ; BX = the one that is chosen. Keeps SI
    mov ax, ENTRY
    mul word [chosen]
    add ax, games
    mov bx, ax
    ret
game_name:                  ; remembers it at NEW
    cmp word [count], 0
    je .done
    call game
    mov si, bx
    mov di, new
    mov cx, KIND+1
    rep movsb
.done:
    ret
choose:                     ; the game with the name and the kind at NEW
    mov bx, games
    xor dx, dx
.next:
    cmp dx, [count]
    jae .none
    mov si, new
    mov di, bx
    mov cx, KIND+1
.letter:
    lodsb
    cmp al, [di]
    jne .other
    inc di
    test al, al
    jnz .letter
    mov al, [new+KIND]
    cmp al, [bx+KIND]
    je .this
.other:
    add bx, ENTRY
    inc dx
    jmp .next
.none:
    xor dx, dx
.this:
    mov [chosen], dx
    ret

; ---- Other programs ----

run:                        ; the command at SI, with the name at BX for each %, the answer for each #
    mov di, tail+1
    mov dx, si
    mov si, slash_c
    call .copy
    mov si, dx
.next:
    lodsb
    cmp al, '%'
    je .name
    cmp al, '#'
    je .answer
    stosb
    test al, al
    jnz .next
    dec di
    mov byte [di], 13
    mov ax, di
    sub ax, tail+1
    mov [tail], al
    call text_mode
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
    cld
    pushf
    mov dx, transfer
    mov ah, 1Ah
    int 21h
    popf
    jc .done
    mov ah, 4Dh             ; how it ended
    int 21h
    cmp al, 1
    cmc
.done:
    ret
.name:
    push si
    mov si, bx
    call .copy
    pop si
    jmp .next
.answer:
    push si
    mov si, answer
    call .copy
    pop si
    jmp .next
.copy:
    lodsb
    test al, al
    jz .copied
    stosb
    jmp .copy
.copied:
    ret

pause:
    mov dx, msg_key
    mov ah, 9
    int 21h
    xor ah, ah
    int 16h
    ret

text_mode:
    mov ax, 3
    cmp word [video], 0B000h
    jne .set
    mov ax, 7
.set:
    int 10h
    ret

; ---- The files ----

read_games:
    mov word [count], 0
    mov dx, all_bas
    mov byte [kind], 0
    call .read
    mov dx, all_asm
    inc byte [kind]
.read:
    xor cx, cx
    mov ah, 4Eh
.next:
    int 21h
    jc .done
    mov ax, [count]
    cmp ax, GAMES
    jae .done
    mov dx, ENTRY
    mul dx
    add ax, games
    mov di, ax
    push di
    mov si, transfer+30
.letter:
    lodsb
    cmp al, '.'
    je .name
    test al, al
    jz .name
    stosb
    jmp .letter
.name:
    xor al, al
    stosb
    pop di
    mov al, [kind]
    mov [di+KIND], al
    mov byte [di+HAS], 0
    mov si, di
    mov bx, dot_til
    call exists
    jc .no_pictures
    or byte [di+HAS], 1
.no_pictures:
    mov bx, dot_sng
    call exists
    jc .no_music
    or byte [di+HAS], 2
.no_music:
    mov bx, dot_nes
    call exists
    jc .no_cartridge
    or byte [di+HAS], 4
.no_cartridge:
    inc word [count]
    mov ah, 4Fh
    jmp .next
.done:
    ret

exists:                     ; carry: there is no file with the name at SI and the ending at BX. Keeps SI, DI
    push si
    push di
    mov di, path
.name:
    lodsb
    stosb
    test al, al
    jnz .name
    dec di
    mov si, bx
    mov cx, 5
    rep movsb
    mov dx, path
    mov ax, 4300h
    int 21h
    pop di
    pop si
    ret

; ---- The screen ----

desk:
    mov ah, 0Fh
    int 10h
    mov dx, 0B000h
    cmp al, 7
    je .mono
    mov ax, 3
    int 10h
    mov dx, 0B800h
.mono:
    mov [video], dx
    mov ah, 1
    mov cx, 2000h
    int 10h
    mov es, dx
    xor di, di
    mov ax, TITLE*256+' '
    mov cx, 80
    rep stosw
    mov ax, PLAIN*256+' '
    mov cx, 24*80
    rep stosw
    push cs
    pop es
    mov byte [said], 0
    mov si, texts
.next:
    lodsw
    test ax, ax
    jz .done
    mov di, ax
    lodsb
    mov ah, al
    call write
    jmp .next
.done:
    ret

write:                      ; SI at DI with the colour AH
    mov es, [video]
.next:
    lodsb
    test al, al
    jz .done
    stosw
    jmp .next
.done:
    push cs
    pop es
    ret

draw_list:
    mov ax, [chosen]        ; scroll as far as needed
    cmp ax, [first]
    jae .not_above
    mov [first], ax
.not_above:
    sub ax, SHOWN-1
    jle .not_below
    cmp ax, [first]
    jbe .not_below
    mov [first], ax
.not_below:
    mov cx, SHOWN
    mov bp, [first]
    mov di, 4*160+4
.next:
    push cx
    push di
    mov dl, PLAIN
    cmp bp, [chosen]
    jne .colour
    mov dl, TITLE
.colour:
    mov si, blank
    mov bx, blank
    cmp bp, [count]
    jae .line
    mov ax, ENTRY
    push dx
    mul bp
    pop dx
    add ax, games
    mov bx, ax
    mov si, ax
    jmp .there
.line:
    mov dl, PLAIN
.there:
    mov cx, 11
    call .field
    mov si, msg_blank
    cmp bx, blank
    je .kind
    mov si, msg_basic
    cmp byte [bx+KIND], 0
    je .kind
    mov si, msg_asm
.kind:
    mov cx, 12
    call .field
    mov dh, [bx+HAS]
    mov si, msg_pictures
    mov cx, 11
    call .flag
    mov si, msg_music
    mov cx, 8
    call .flag
    mov si, msg_cartridge
    mov cx, 11
    call .flag
    pop di
    pop cx
    add di, 160
    inc bp
    loop .next
    ret
.flag:                      ; the word SI when the lowest bit of DH is set
    shr dh, 1
    jc .field
    mov si, msg_blank
.field:                     ; SI in CX letters
    mov ah, dl
    mov es, [video]
.letter:
    lodsb
    test al, al
    jnz .put
    dec si
    mov al, ' '
.put:
    stosw
    loop .letter
    push cs
    pop es
    ret

say:                        ; the line at the bottom
    mov al, [si]
    or al, [said]
    jz .done
    mov al, [si]
    mov [said], al
    mov es, [video]
    mov di, 24*160
    mov ax, PLAIN*256+' '
    mov cx, 80
    rep stosw
    mov di, 24*160+4
    mov ah, BRIGHT
    call write
.done:
    ret

ask:                        ; the question SI: up to CX letters to answer, in capitals. Carry: Esc
    mov [most], cx
    call say
    mov [place], di
    mov word [length], 0
.show:
    mov di, [length]
    mov byte [answer+di], '_'
    mov word [answer+di+1], ' '
    mov byte [answer+di+2], 0
    mov si, answer
    mov di, [place]
    mov ah, BRIGHT
    call write
    xor ah, ah
    int 16h
    mov di, [length]
    cmp al, 27
    je .stop
    cmp al, 13
    je .enter
    cmp al, 8
    je .back
    cmp al, ' '
    jbe .show
    cmp di, [most]
    jae .show
    cmp al, 'a'
    jb .capital
    cmp al, 'z'
    ja .capital
    sub al, 20h
.capital:
    mov [answer+di], al
    inc word [length]
    jmp .show
.back:
    test di, di
    jz .show
    dec word [length]
    jmp .show
.enter:
    test di, di
    jz .show
    mov byte [answer+di], 0
    mov si, msg_empty
    call say
    clc
    ret
.stop:
    mov si, msg_empty
    call say
    stc
    ret

kept        dw 0
parameters  dw 0, tail, 0, 5Ch, 0, 6Ch, 0
comspec     db 'COMSPEC=', 0
slash_c     db ' /C ', 0
folder      db '\GAMES', 0
all_bas     db '*.BAS', 0
all_asm     db '*.ASM', 0
dot_bas     db '.BAS', 0
dot_asm     db '.ASM', 0
dot_til     db '.TIL', 0
dot_sng     db '.SNG', 0
dot_nes     db '.NES', 0
dot_bmp     db '.BMP', 0
cmd_help    db 'EDIT GBASIC.TXT', 0
cmd_new_basic db 'COPY HELLO.BAS %.BAS', 0
cmd_new_asm db 'COPY EMPTY.* %.*', 0
cmd_edit_basic db 'EDIT %.BAS', 0
cmd_edit_asm db 'EDIT %.ASM', 0
cmd_tiles   db 'TILES %', 0
cmd_tunes   db 'TUNES %', 0
cmd_gbasic  db 'GBASIC %', 0
cmd_asm65   db 'ASM65 %', 0
cmd_try     db 'TRY %', 0
cmd_burn    db 'BURN % #', 0
cmd_label   db 'LABEL % #', 0
cmd_share   db 'SHARE %', 0

msg_basic   db 'BASIC', 0
msg_asm     db 'assembler', 0
msg_pictures db 'pictures', 0
msg_music   db 'music', 0
msg_cartridge db 'cartridge', 0
msg_blank   db 0
msg_empty   db 0
msg_none    db 'There is no game in this directory. N makes a new one.', 0
msg_name    db 'Its name, up to 8 letters: ', 0
msg_bad_name db 'Only letters, digits, - and _ please.', 0
msg_language db 'In BASIC, which is easy, or in assembler, which is fast? B or A', 0
msg_there   db 'There is a game with this name.', 0
msg_made    db 'Here it is. T plays it at once, E opens the program.', 0
msg_chips   db 'How many chips? ', 0
msg_labels  db 'How many stickers? ', 0
msg_no_picture db 'Paint its picture first and save it here with the name of the game and .BMP.', 0
msg_key     db 13, 10, 'Press any key.$'

%macro AT 3                 ; row, column, colour
    dw (%1)*160+(%2)*2
    db %3
%endmacro
texts:
    AT 0, 2, TITLE
    db 'Pixelon GAME', 0
    AT 2, 2, BRIGHT
    db 'Games in this directory', 0
    AT 18, 2, BRIGHT
    db 'E or Enter  the program        B  build the cartridge     N  new game', 0
    AT 19, 2, BRIGHT
    db 'P  pictures                    T  build and try           S  share on GitHub', 0
    AT 20, 2, BRIGHT
    db 'M  music and sounds            W  write chips             H  help   Esc  exit', 0
    AT 23, 2, PLAIN
    db 'T needs a developer cartridge, W a chip programmer, S an ender archive.', 0
    AT 21, 2, BRIGHT
    db 'L  print stickers for cartridges', 0
    dw 0

section .bss
bss_begin:
video       resw 1
count       resw 1
chosen      resw 1
first       resw 1
length      resw 1
most        resw 1
place       resw 1
kind        resb 1
said        resb 1
new         resb ENTRY
blank       resb ENTRY
answer      resb 16
path        resb 16
tail        resb 80
transfer    resb 44
games       resb GAMES*ENTRY
            resb 512
stack_top:
section .text
