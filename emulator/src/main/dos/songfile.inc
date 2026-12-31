; Reads .SNG files, which TUNES writes. They are also a part of a program for ASM65:
;   song_melody:             or song_bass: or song_effects:
;       .byte E4, 12, 0, 6, END
; Notes are a letter and an octave, + 1 is a half tone higher; behind each stands how long it is, in 1/60 s.

SONG_SIZE equ 1024          ; of each voice
SONG_EFFECTS equ 32

song_begin:                 ; nothing yet
    mov di, song
    mov cx, (2*SONG_SIZE+SONG_EFFECTS)/2
    xor ax, ax
    push es
    push ds
    pop es
    rep stosw
    pop es
    mov byte [song], 0FFh
    mov byte [song+SONG_SIZE], 0FFh
    mov byte [song_speed], 0
    ret

song_read:                  ; the text at ES:SI up to DI. Carry: AX = the line that is wrong
    mov word [song_line], 0
    mov word [song_to], 0
.line:
    inc word [song_line]
    call .blanks
    jc .good
    cmp al, ' '
    jb .next
    cmp al, ';'
    je .remark
    cmp al, '.'
    je .bytes
    push di                 ; a name with a colon
    mov bx, song_names
.name:
    mov di, [bx]
    test di, di
    jz .bad_name
    push si
.letter:
    mov al, [di]
    test al, al
    jz .found
    cmp al, [es:si]
    jne .other
    inc si
    inc di
    jmp .letter
.other:
    pop si
    add bx, 6
    jmp .name
.found:
    pop ax
    pop di
    mov ax, [bx+2]
    mov [song_to], ax
    mov ax, [bx+4]
    mov [song_end], ax
.next:
    cmp si, di
    jae .good
    mov al, [es:si]
    inc si
    cmp al, 10
    jne .next
    jmp .line
.good:
    clc
    ret
.bad_name:
    pop di
.bad:
    mov ax, [song_line]
    stc
    ret
.remark:                    ; "; speed 12" is what TUNES wants to know
    push si
    add si, 2
    push di
    mov di, song_word
.speed:
    mov al, [di]
    test al, al
    jz .is_speed
    cmp al, [es:si]
    jne .no_speed
    inc si
    inc di
    jmp .speed
.is_speed:
    call .number
    mov [song_speed], dl
.no_speed:
    pop di
    pop si
    jmp .next
.bytes:
    mov cx, 5
    add si, cx              ; .byte
    cmp word [song_to], 0
    je .bad
.item:
    call .value
    jc .bad
    mov bx, [song_to]
    cmp bx, [song_end]
    jae .bad
    mov [bx], dl
    inc word [song_to]
    call .blanks
    jc .good
    cmp al, ','
    jne .next
    inc si
    jmp .item

.blanks:                    ; AL = the first letter that is none, at SI. Carry at the end
    cmp si, di
    cmc
    jc .blank
    mov al, [es:si]
    cmp al, ' '
    je .one_blank
    cmp al, 9
    clc
    jne .blank
.one_blank:
    inc si
    jmp .blanks
.blank:
    ret

.value:                     ; DL = a sum of notes and numbers. Carry when it is none
    call .part
    jc .valued
.more:
    push dx
    call .blanks
    pop dx
    jc .alone
    cmp al, '+'
    jne .alone
    inc si
    push dx
    call .part
    pop ax
    jc .valued
    add dl, al
    jmp .more
.alone:
    clc
.valued:
    ret
.part:
    call .blanks
    jc .valued
    cmp al, '$'
    je .hex
    cmp al, '0'
    jb .none
    cmp al, '9'
    jbe .number
    cmp al, 'A'
    jb .none
    cmp word [es:si], 'EN'
    je .end
    cmp al, 'G'
    ja .none
    sub al, 'A'
    mov bx, song_steps
    xlatb
    mov dl, al
    mov al, [es:si+1]
    sub al, '1'
    cmp al, 4
    ja .none
    mov ah, 12
    mul ah
    add dl, al
    add si, 2
    clc
    ret
.end:
    add si, 3
    mov dl, 0FFh
    clc
    ret
.none:
    stc
    ret
.number:
    xor dl, dl
.digit:
    mov al, [es:si]
    sub al, '0'
    cmp al, 9
    ja .alone
    inc si
    mov ah, al
    mov al, 10
    push ax
    mul dl
    mov dl, al
    pop ax
    add dl, ah
    jmp .digit
.hex:
    inc si
    xor dl, dl
.hex_digit:
    mov al, [es:si]
    sub al, '0'
    cmp al, 9
    jbe .hex_add
    sub al, 'A'-'0'
    cmp al, 5
    ja .alone
    add al, 10
.hex_add:
    inc si
    mov cl, 4
    shl dl, cl
    or dl, al
    jmp .hex_digit

song_names  dw .melody, song, song+SONG_SIZE, .bass, song+SONG_SIZE, song+2*SONG_SIZE
            dw .effects, song+2*SONG_SIZE, song+2*SONG_SIZE+SONG_EFFECTS, 0
.melody     db 'song_melody', 0
.bass       db 'song_bass', 0
.effects    db 'song_effects', 0
song_word   db 'speed ', 0
song_steps  db 1, 3, -8, -6, -4, -3, -1    ; A1 is 1; C belongs to the octave above it, so that C2 is 4

section .bss
song_line   resw 1
song_to     resw 1
song_end    resw 1
song_speed  resb 1
song        resb 2*SONG_SIZE+SONG_EFFECTS
section .text
