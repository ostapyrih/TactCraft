; GBASIC: BASIC for the 8-bit console. GBASIC SNAKE makes the cartridge SNAKE.NES of SNAKE.BAS, with the pictures
; in SNAKE.TIL and the music in SNAKE.SNG, if they are there.
; The translator is that of our BASIC for computers. The cartridge has a program that runs its code: runner.asm.
; Build with emulator/tools/build_dos.sh.

cpu 8086
org 100h
%define GAME

%include "gamedev/runner.inc"

CODE_SIZE   equ 0FFFAh-GAME_CODE
SOURCE_SIZE equ 40960
SLOTS       equ GAME_SLOTS_END-GAME_SLOTS
slots       equ GAME_SLOTS
RUNNER_SIZE equ 2010h       ; with the header of the file
EXTRA_SIZE  equ GAME_CODE-GAME_MELODY

; There are no texts in games
OP_TEQ equ 0
OP_TNE equ 0
OP_TLT equ 0
OP_TGT equ 0
OP_TLE equ 0
OP_TGE equ 0
OP_CAT equ 0
OP_CHR equ 0

section .bss
bss_begin:
section .text

start:
    cld
    mov sp, stack_top
    mov di, bss_begin
    mov cx, stack_top-512
    sub cx, di
    xor al, al
    rep stosb
    mov bx, 1000h           ; what we need ourselves
    mov ah, 4Ah
    int 21h
    mov dx, msg_memory
    jc quit_with
    mov bx, (CODE_SIZE+15)/16
    call allocate
    mov [code], ax
    mov es, ax
    xor di, di
    mov cx, CODE_SIZE/2
    xor ax, ax
    rep stosw
    push cs
    pop es
    mov bx, SOURCE_SIZE/16
    call allocate
    mov [source], ax

    mov si, 81h
.blank:
    lodsb
    cmp al, ' '
    je .blank
    dec si
    mov dx, msg_usage
    cmp al, '/'
    je quit_with
    call get_name
    mov dx, msg_usage
    jc quit_with
    mov si, file_name       ; in capitals
.capital:
    lodsb
    mov ah, al
    call upper_ah
    mov [si-1], ah
    test al, al
    jnz .capital
    call load
    jc failed
    call compile
    jc failed

    call tiles_begin
    mov si, starter
    mov di, starter_end
    call tiles_read
    call song_begin
    mov ax, 'TI'
    mov bl, 'L'
    call beside
    jc .no_pictures
    call tiles_begin
    mov es, [source]
    xor si, si
    mov di, [source_len]
    call tiles_read
    push cs
    pop es
    jc wrong_line
.no_pictures:
    mov ax, 'SN'
    mov bl, 'G'
    call beside
    jc .no_song
    mov es, [source]
    xor si, si
    mov di, [source_len]
    call song_read
    push cs
    pop es
    jc wrong_line
.no_song:

    ; Between the runner and the code
    mov si, song
    mov di, extra
    mov cx, (2*SONG_SIZE+SONG_EFFECTS)/2
    rep movsw
    mov cx, 16
    mov si, colours
    rep movsw
    xor dx, dx              ; a sum of the code
    xor si, si
    mov cx, [here]
    push ds
    mov ds, [code]
.sum:
    lodsb
    rol dx, 1
    add dl, al
    adc dh, 0
    loop .sum
    pop ds
    mov [extra+GAME_MARK-GAME_MELODY], dx
    cmp byte [song], 0FFh
    je .silent
    inc byte [extra+GAME_HAS_MUSIC-GAME_MELODY]
.silent:

    mov ax, 'NE'
    mov bl, 'S'
    call other_file
    mov dx, file_name
    xor cx, cx
    mov ah, 3Ch
    int 21h
    mov dx, msg_disk
    jc quit_with
    mov bx, ax
    mov dx, runner
    mov cx, RUNNER_SIZE
    call write
    mov dx, extra
    mov cx, EXTRA_SIZE
    call write
    push ds
    mov ds, [code]
    xor dx, dx
    mov cx, CODE_SIZE
    call write
    pop ds
    mov dx, vectors
    mov cx, 6
    call write
    mov dx, tiles
    mov cx, TILES_SIZE
    call write
    mov ah, 3Eh
    int 21h
    mov dx, msg_disk
    jc quit_with
    mov si, file_name
    call print
    mov dx, msg_ready
    call say
    mov ax, CODE_SIZE
    sub ax, [here]
    xor dx, dx
    call say_number
    mov dx, msg_free
    call say
    mov ax, 4C00h
    int 21h

wrong_line:                 ; AX in the file that has just been read
    push ax
    mov si, file_name
    call print
    mov dx, msg_in_line
    call say
    pop ax
    xor dx, dx
    call say_number
    mov dx, msg_wrong
quit_with:
    call say
failed:
    mov ax, 4C01h
    int 21h

allocate:                   ; BX paragraphs: AX
    mov ah, 48h
    int 21h
    mov dx, msg_memory
    jc quit_with
    ret

write:                      ; CX bytes at DS:DX
    mov ah, 40h
    int 21h
    jc .full
    cmp ax, cx
    jne .full
    ret
.full:
    push cs
    pop ds
    mov dx, msg_disk
    jmp quit_with

other_file:                 ; the name with another ending: two letters AX and BL. get_name makes sure that there is one
    push ax
    xor di, di
    mov si, file_name
.next:
    lodsb
    cmp al, '\'
    jne .no_path
    xor di, di
.no_path:
    cmp al, '.'
    jne .no_dot
    mov di, si
.no_dot:
    test al, al
    jnz .next
    pop ax
    mov [di], ax
    mov [di+2], bl
    mov byte [di+3], 0
    ret

beside:                     ; the file next to the program into the source. Carry when there is none
    call other_file
    mov dx, file_name
    mov ax, 3D00h
    int 21h
    jc .none
    mov bx, ax
    xor dx, dx
    mov cx, SOURCE_SIZE
    push ds
    mov ds, [source]
    mov ah, 3Fh
    int 21h
    pop ds
    mov dx, msg_disk
    jc quit_with
    cmp ax, SOURCE_SIZE
    mov dx, msg_too_long
    je quit_with
    mov [source_len], ax
    mov ah, 3Eh
    int 21h
    clc
.none:
    ret

; ---- What bascomp.inc needs ----

new_program:
show_cursor:
    ret

put_screen:                 ; AL. Keeps all registers
    push ax
    push dx
    mov dl, al
    mov ah, 2
    int 21h
    inc byte [column]
    cmp dl, 10
    jne .done
    mov byte [column], 0
.done:
    pop dx
    pop ax
    ret
new_line:
    push ax
    mov al, 13
    call put_screen
    mov al, 10
    call put_screen
    pop ax
    ret
say:                        ; DX up to $
    push si
    push ax
    mov si, dx
.next:
    lodsb
    cmp al, '$'
    je .done
    call put_screen
    jmp .next
.done:
    pop ax
    pop si
    ret
print:                      ; SI up to 0
    lodsb
    test al, al
    jz .done
    call put_screen
    jmp print
.done:
    ret
say_number:                 ; DX:AX, up to 65535
    push si
    mov di, digits
    call to_digits
    mov si, digits+1
    mov cl, [digits]
    xor ch, ch
.next:
    lodsb
    call put_screen
    loop .next
    pop si
    ret
to_digits:                  ; AX to DI, with the length in front
    push si
    push di
    xor cx, cx
    mov bx, 10
.divide:
    xor dx, dx
    div bx
    push dx
    inc cx
    test ax, ax
    jnz .divide
    mov [di], cl
.show:
    pop ax
    add al, '0'
    inc di
    mov [di], al
    loop .show
    pop di
    pop si
    ret
negate:
    not dx
    neg ax
    sbb dx, -1
    ret

%include "bascomp.inc"
%include "tilfile.inc"
%include "songfile.inc"

msg_usage   db 'GBASIC SNAKE makes the cartridge SNAKE.NES for the console, of', 13, 10
            db '  SNAKE.BAS   the game: GBASIC.TXT has all words', 13, 10
            db '  SNAKE.TIL   pictures from TILES, if you have some', 13, 10
            db '  SNAKE.SNG   music and sounds from TUNES, if you have some', 13, 10
            db 'Then TRY SNAKE plays it, and BURN SNAKE 5 writes five chips.', 13, 10, '$'
msg_memory  db 'Not enough memory.', 13, 10, '$'
msg_disk    db 'The file cannot be read or written. Is the disk full?', 13, 10, '$'
msg_line    db 'Line $'
msg_colon   db ': $'
msg_in_line db ', line $'
msg_wrong   db ': this cannot be understood.', 13, 10, '$'
msg_ready   db ' is ready. There is room for $'
msg_free    db ' bytes more.', 13, 10, '$'

; The first of each four is what is behind everything. Letters have the last one
colours     db 0Fh,10h,00h,30h, 0Fh,1Ah,0Ah,2Ah, 0Fh,17h,07h,27h, 0Fh,11h,01h,21h
            db 0Fh,27h,16h,30h, 0Fh,2Ah,1Ah,30h, 0Fh,21h,11h,30h, 0Fh,28h,18h,30h
vectors     db GAME_VECTORS
tile_font:  incbin "font_8x8.bin", 32*8, 95*8
starter:    incbin "gamedev/starter.til"
starter_end:
runner:     incbin "gamedev/runner.bin"
            times RUNNER_SIZE-($-runner) db 0

section .bss
extra       resb EXTRA_SIZE
code        resw 1
source      resw 1
column      resb 1
status      resb 1
digits      resb 8
            resb 1500
stack_top:
section .text
