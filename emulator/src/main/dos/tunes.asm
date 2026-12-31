; TUNES: writes the music and the sounds of games for the 8-bit console. TUNES CAVES opens CAVES.SNG, a text that
; GBASIC and ASM65 read. The letters on the keyboard are a piano. Works with every video card; the speaker of the
; computer plays the melody, a sound card the bass, too.
; Build with emulator/tools/build_dos.sh.

cpu 8086
org 100h
%define FILE_KIND 'SNG'

MOST_STEPS       equ 448         ; the most that a song has: seven screens
SHOWN       equ 64          ; four columns of sixteen
HELD        equ 0           ; in a cell: what sounds goes on
SILENT        equ 0FEh
HIGHEST     equ 48          ; notes are 1 to 48
TICK        equ 19886       ; clocks of the timer for 1/60 s

PLAIN       equ 07h
BRIGHT      equ 0Fh
NOTE        equ 0Eh
TITLE       equ 70h

start:
    cld
    mov sp, stack_top
    mov di, bss_begin
    mov cx, stack_top-256
    sub cx, di
    xor al, al
    rep stosb
    call file_named
    call song_begin
    mov word [length], 32
    mov byte [speed], 8
    mov byte [octave], 3
    mov si, starter_effects
    mov di, song+2*SONG_SIZE
    mov cx, SONG_EFFECTS/2
    rep movsw
    call file_load
    mov si, msg_new
    jc .opened
    xor si, si
    call song_read
    push cs
    pop es
    jnc .read
    jmp file_wrong
.read:
    call unpack
    mov si, msg_empty
.opened:
    push si
    mov ah, 0Fh
    int 10h
    mov [old_mode], al
    mov dx, 0B000h
    cmp al, 7
    je .mono
    mov ax, 3
    int 10h
    mov dx, 0B800h
.mono:
    mov [video], dx
    mov ah, 1               ; no cursor
    mov cx, 2000h
    int 10h
    call find_card
    jc .no_card
    inc byte [card]
    mov si, voice_melody
    xor bl, bl
    call instrument
    mov si, voice_bass
    mov bl, 1
    call instrument
.no_card:
    push es
    mov ax, 3508h
    int 21h
    mov [old_timer], bx
    mov [old_timer+2], es
    pop es
    mov dx, on_timer
    mov ax, 2508h
    int 21h
    mov cx, TICK
    call set_timer
    call draw_all
    pop si
    call say

; ---- What the user does ----

loop_:
    mov ah, 1
    int 16h
    jnz .key
    call test_off
    hlt
    jmp loop_
.key:
    xor ah, ah
    int 16h
    push ax
    mov si, msg_empty
    call say
    pop ax
    mov bx, song_keys
    cmp byte [sounds], 0
    je .look
    mov bx, sound_keys
.look:
    mov cx, [bx]
    jcxz .piano
    test ch, ch             ; a scan code, or else a letter
    jz .letter
    cmp ah, ch
    je .this
    jmp .other
.letter:
    cmp al, cl
    je .this
.other:
    add bx, 4
    jmp .look
.this:
    call [bx+2]
    jmp loop_
.piano:
    cmp byte [sounds], 0
    jne loop_
    or al, 20h
    mov di, piano
    mov cx, piano_end-piano
    repne scasb
    jne loop_
    sub di, piano+1         ; half tones above C
    mov al, [octave]
    dec al
    mov ah, 12
    mul ah
    add ax, di
    sub ax, 8
    cmp ax, 1
    jl .no_note
    cmp ax, HIGHEST
    jg .no_note
    push ax
    call put_cell
    pop ax
    mov bl, [voice]
    call note_on
    mov word [test_left], 15
    jmp loop_
.no_note:
    mov si, msg_no_note
    call say
    jmp loop_

song_keys:
    dw 4800h, k_up, 5000h, k_down, 4B00h, k_left, 4D00h, k_right, 0F00h, k_voice
    dw 4900h, k_page_up, 5100h, k_page_down, 4700h, k_home, 4F00h, k_end
    dw 5300h, k_hold, 5200h, k_insert, 0E00h, k_remove, ' ', k_rest, '-', k_lower, '+', k_higher, '=', k_higher
    dw 3C00h, save, 3D00h, k_slower, 3E00h, k_faster, 3F00h, k_play, 4000h, k_play_here, 4100h, k_length
    dw 4200h, k_sounds, 4300h, k_copy, 4400h, k_paste, 0100h, k_quit, 0
sound_keys:
    dw 4800h, s_up, 5000h, s_down, 4B00h, s_left, 4D00h, s_right, '-', s_less, '+', s_more, '=', s_more
    dw 4900h, s_much_more, 5100h, s_much_less
    dw 1C00h, s_play, ' ', s_play, 3F00h, s_play, 3C00h, save, 4200h, k_sounds, 0100h, k_quit, 0
piano       db 'zsxdcvgbhnjmq2w3er5t6y7ui9o0p'
piano_end:

k_up:
    mov ax, -1
    jmp move
k_down:
    mov ax, 1
move:                       ; the cursor AX steps further
    add ax, [step]
go_to:
    test ax, ax
    jge .low
    xor ax, ax
.low:
    cmp ax, MOST_STEPS-1
    jle .high
    mov ax, MOST_STEPS-1
.high:
    mov bx, ax
    xchg bx, [step]
    push bx
    xor bx, ax
    test bx, -SHOWN
    pop bx
    jz .same
    jmp draw_song
.same:
    mov ax, bx
    call draw_step
    mov ax, [step]
    jmp draw_step
k_left:
    cmp byte [voice], 1
    je k_voice
    cmp word [step], 16
    jb nothing
    mov byte [voice], 1
    mov ax, -16
    jmp move
k_right:
    cmp byte [voice], 0
    je k_voice
    cmp word [step], MOST_STEPS-16
    jae nothing
    mov byte [voice], 0
    mov ax, 16
    jmp move
k_voice:
    xor byte [voice], 1
    mov ax, [step]
    jmp draw_step
nothing:
    ret
k_page_up:
    mov ax, -SHOWN
    jmp move
k_page_down:
    mov ax, SHOWN
    jmp move
k_home:
    xor ax, ax
    jmp go_to
k_end:
    mov ax, [length]
    dec ax
    jmp go_to
k_lower:
    cmp byte [octave], 1
    jbe nothing
    dec byte [octave]
    jmp draw_title
k_higher:
    cmp byte [octave], 5
    jae nothing
    inc byte [octave]
    jmp draw_title
k_slower:
    cmp byte [speed], 60
    jae nothing
    inc byte [speed]
    jmp short speed_changed
k_faster:
    cmp byte [speed], 2
    jb nothing
    dec byte [speed]
speed_changed:
    mov byte [changed], 1
    jmp draw_title
k_length:                   ; the song ends behind the cursor
    mov ax, [step]
    inc ax
    mov [length], ax
    mov byte [changed], 1
    jmp draw_song

cell:                       ; BX = the cell AX of the voice DL
    mov bx, ax
    add bx, cells
    test dl, dl
    jz .melody
    add bx, MOST_STEPS
.melody:
    ret

k_rest:
    mov al, SILENT
    jmp put_cell
k_hold:
    mov al, HELD
put_cell:                   ; AL under the cursor, and one step down
    mov cl, al
    mov ax, [step]
    mov dl, [voice]
    call cell
    mov [bx], cl
    mov byte [changed], 1
    mov ax, [step]
    cmp ax, [length]
    jb k_down
    or al, 15               ; the song grows, by whole columns
    inc ax
    mov [length], ax
    mov ax, 1
    add [step], ax
    cmp word [step], MOST_STEPS
    jb .drawn
    dec word [step]
.drawn:
    jmp draw_song

k_insert:                   ; an empty step here, in both voices
    std
    mov dl, 0
.voice:
    mov ax, MOST_STEPS-1
    call cell
    mov di, bx
    lea si, [bx-1]
    mov cx, MOST_STEPS-1
    sub cx, [step]
    rep movsb
    mov byte [di], HELD
    inc dl
    cmp dl, 2
    jb .voice
    cld
    cmp word [length], MOST_STEPS
    jae both_changed
    inc word [length]
both_changed:
    mov byte [changed], 1
    jmp draw_song
k_remove:
    mov dl, 0
.voice:
    mov ax, [step]
    call cell
    mov di, bx
    lea si, [bx+1]
    mov cx, MOST_STEPS-1
    sub cx, [step]
    rep movsb
    mov byte [di], HELD
    inc dl
    cmp dl, 2
    jb .voice
    cmp word [length], 1
    jbe both_changed
    dec word [length]
    jmp both_changed

k_copy:                     ; the sixteen steps of this column
    mov dx, cells
    mov ax, clip
    call sixteen
    mov byte [have_clip], 1
    mov si, msg_copied
    jmp say
k_paste:
    cmp byte [have_clip], 0
    je .none
    mov si, clip
    mov di, [step]
    and di, -16
    push di
    add di, cells
    mov cx, 8
    rep movsw
    add di, MOST_STEPS-16
    mov cx, 8
    rep movsw
    pop ax
    add ax, 16
    cmp ax, [length]
    jbe both_changed
    mov [length], ax
    jmp both_changed
.none:
    ret
sixteen:                    ; from the cells to AX
    mov di, ax
    mov si, [step]
    and si, -16
    add si, dx
    mov cx, 8
    rep movsw
    add si, MOST_STEPS-16
    mov cx, 8
    rep movsw
    ret

k_sounds:
    xor byte [sounds], 1
    jmp draw_all

; ---- Playing ----

on_timer:                   ; 60 times a second; the clock of the computer goes on at its own pace
    push ax
    inc word [cs:frames]
    add word [cs:passed], TICK
    pop ax
    jc .clock
    push ax
    mov al, 20h
    out 20h, al
    pop ax
    iret
.clock:
    jmp far [cs:old_timer]

set_timer:                  ; CX = clocks
    mov al, 36h
    out 43h, al
    mov al, cl
    out 40h, al
    mov al, ch
    out 40h, al
    ret

wait_frame:                 ; until 1/60 s has gone since the last time. Zero: no key was pressed
    mov ax, [frames]
    cmp ax, [seen]
    jne .gone
    hlt
    jmp wait_frame
.gone:
    inc word [seen]
    mov ah, 1
    int 16h
    ret

test_off:                   ; a note that was only for trying ends
    cmp word [test_left], 0
    je .done
    mov ax, [frames]
    cmp ax, [seen]
    je .done
    mov [seen], ax
    dec word [test_left]
    jnz .done
    call all_off
.done:
    ret

k_play:
    xor ax, ax
    jmp short play
k_play_here:
    mov ax, [step]
    cmp ax, [length]
    jb play
    xor ax, ax
play:                       ; from the step AX until a key is pressed
    push word [step]
    push ax
    mov si, msg_playing
    call say
    call all_off
    pop ax
    mov bx, [frames]
    mov [seen], bx
.step:
    push ax
    call go_to
    pop ax
    push ax
    xor dl, dl
    call .voice
    inc dl
    call .voice
    mov cl, [speed]
.frame:
    push cx
    call wait_frame
    pop cx
    jnz .key
    dec cl
    jnz .frame
    pop ax
    inc ax
    cmp ax, [length]
    jb .step
    xor ax, ax
    jmp .step
.key:
    pop ax
    xor ah, ah
    int 16h
    call all_off
    mov si, msg_empty
    call say
    pop ax
    jmp go_to
.voice:                     ; the cell AX of the voice DL. Keeps both
    push ax
    push dx
    call cell
    mov al, [bx]
    mov bl, dl
    cmp al, HELD
    je .same
    cmp al, SILENT
    je .rest
    call note_on
    jmp .same
.rest:
    call note_off
.same:
    pop dx
    pop ax
    ret

all_off:
    mov word [test_left], 0
    mov bl, 1
    call note_off
    xor bl, bl
note_off:                   ; the voice BL
    cmp byte [card], 0
    je .speaker
    mov al, 0B0h
    add al, bl
    xor ah, ah
    jmp synth
.speaker:
    test bl, bl
    jnz speaker_done
speaker_off:
    in al, 61h
    and al, 0FCh
    out 61h, al
speaker_done:
    ret

note_on:                    ; the note AL for the voice BL
    push ax
    call note_off
    pop ax
    dec al
    xor ah, ah
    mov cl, 12
    div cl                  ; AL = octave above 55 Hz, AH = half tones above A
    mov cl, al
    mov al, ah
    xor ah, ah
    shl ax, 1
    mov si, ax
    cmp byte [card], 0
    je .speaker
    mov dx, [synth_notes+si]
    sub cl, bl              ; the bass sounds an octave lower, as in the console
    inc cl
    shl cl, 1
    shl cl, 1
    or dh, cl
    or dh, 20h
    mov al, 0A0h
    add al, bl
    mov ah, dl
    call synth
    mov al, 0B0h
    add al, bl
    mov ah, dh
    jmp synth
.speaker:
    test bl, bl             ; it has only one voice
    jnz speaker_done
    mov ax, [speaker_notes+si]
    shr ax, cl
speaker_on:                 ; AX = clocks of one wave
    push ax
    mov al, 0B6h
    out 43h, al
    pop ax
    out 42h, al
    mov al, ah
    out 42h, al
    in al, 61h
    or al, 3
    out 61h, al
    ret

instrument:                 ; the numbers at SI for the voice BL
    mov dl, 20h
.pair:
    lodsw
    push ax
    mov ah, al
    mov al, dl
    add al, bl
    call synth
    pop ax
    mov al, dl
    add al, bl
    add al, 3
    call synth
    add dl, 20h
    cmp dl, 0A0h
    jne .pair
    mov al, 0C0h
    add al, bl
    mov ah, [si]
    jmp synth

; A, A sharp, B ... : clocks of the timer at 55 Hz, and what a synthesizer wants
speaker_notes dw 21694, 20477, 19327, 18243, 17219, 16252, 15340, 14479, 13667, 12899, 12175, 11492
synth_notes dw 290, 307, 326, 345, 365, 387, 410, 435, 460, 488, 517, 547
voice_melody db 22h,21h, 18h,04h, 0F0h,0F3h, 09h,09h, 0
voice_bass  db 01h,01h, 10h,00h, 0F3h,0F2h, 53h,68h, 0Ah

; ---- The eight sounds: four numbers each, as the chip in the console wants them ----

effect_at:                  ; BX = the one under the cursor
    mov bl, [effect]
    xor bh, bh
    shl bx, 1
    shl bx, 1
    add bx, song+2*SONG_SIZE
    ret

s_up:
    mov al, -1
    jmp short s_move
s_down:
    mov al, 1
s_move:
    add al, [effect]
    and al, 7
    mov [effect], al
    jmp draw_sounds
s_left:
    mov al, -1
    jmp short s_field
s_right:
    mov al, 1
s_field:
    add al, [field]
    jns .low
    mov al, 4
.low:
    cmp al, 4
    jbe .high
    xor al, al
.high:
    mov [field], al
    jmp draw_sounds
s_much_more:
    mov cx, 12
    jmp short s_many
s_much_less:
    mov cx, 12
    mov al, -1
    jmp short s_times
s_many:
    mov al, 1
    jmp short s_times
s_less:
    mov al, -1
    jmp short s_once
s_more:
    mov al, 1
s_once:
    mov cx, 1
s_times:
    cmp byte [field], 1     ; only for how high it is
    je .next
    mov cx, 1
.next:
    push cx
    push ax
    mov bl, [field]
    xor bh, bh
    shl bx, 1
    mov si, [field_changes+bx]
    call effect_at
    call si
    pop ax
    pop cx
    loop .next
    mov byte [changed], 1
    call draw_sounds
s_play:
    call effect_at
    jmp play_effect

field_changes dw change_kind, change_height, change_slide, change_fade, change_length

kind:                       ; AL = of the sound BX: 0 soft, 1 sharp, 2 thin, 3 noise, 4 buzz. Changes AH
    mov al, [bx]
    test al, al
    jz .noise
    mov cl, 6
    shr al, cl
    mov ah, al
    mov al, 2
    sub al, ah
    jnc .done
    xor al, al
.done:
    ret
.noise:
    mov al, 3
    cmp byte [bx+2], 80h
    cmc
    adc al, 0
    ret

change_kind:                ; AL = 1 or -1
    push ax
    call kind
    pop dx
    mov ah, al              ; the old one
    add al, dl
    jns .low
    mov al, 4
.low:
    cmp al, 4
    jbe .high
    xor al, al
.high:
    cmp al, 3
    jae .noise
    cmp ah, 3
    jb .shape
    mov dl, [bx+1]          ; noise becomes a tone, with the same fading
    and dl, 0Fh
    mov [bx], dl
    mov byte [bx+1], 8
    mov byte [bx+2], 0FDh
    and byte [bx+3], 0F8h
.shape:
    mov dl, 2
    sub dl, al
    mov cl, 6
    shl dl, cl
    and byte [bx], 0Fh
    or [bx], dl
    cmp byte [bx], 0        ; that would be noise
    jne .done
    mov byte [bx], 10h
    ret
.noise:
    cmp ah, 3
    jae .buzz
    mov dl, [bx]
    and dl, 0Fh
    mov [bx+1], dl
    mov byte [bx], 0
    mov byte [bx+2], 7
.buzz:
    and byte [bx+2], 0Fh
    cmp al, 4
    jne .done
    or byte [bx+2], 80h
.done:
    ret

period:                     ; DX = of the tone BX
    mov dx, [bx+2]
    and dh, 7
    ret
note_of:                    ; AX = the note next to the period DX, 1 to 48
    push si
    push cx
    mov cx, dx
    xor si, si
.next:
    call period_of
    cmp ax, cx
    jbe .found
    inc si
    cmp si, HIGHEST
    jb .next
    dec si
.found:
    mov ax, si
    inc ax
    pop cx
    pop si
    ret
period_of:                  ; AX = of the note SI, 0 to 47. As the library has them: clocks * 3 / 32
    push bx
    push cx
    push dx
    mov ax, si
    mov cl, 12
    div cl
    mov cl, al
    mov bl, ah
    xor bh, bh
    shl bx, 1
    mov ax, [speaker_notes+bx]
    mov dx, 3
    mul dx
    add cl, 5
.half:
    shr dx, 1
    rcr ax, 1
    dec cl
    jnz .half
    adc ax, 0
    dec ax
    pop dx
    pop cx
    pop bx
    ret

change_height:
    cmp byte [bx], 0
    je .noise
    push ax
    call period
    call note_of
    pop dx
    add al, dl
    jz .done
    cmp al, HIGHEST
    ja .done
    dec al
    xor ah, ah
    mov si, ax
    call period_of
    mov [bx+2], al
    and byte [bx+3], 0F8h
    or [bx+3], ah
.done:
    ret
.noise:                     ; 15 is the highest here, 0 in the chip
    mov ah, [bx+2]
    and ah, 0Fh
    sub ah, al
    cmp ah, 15
    ja .done
    and byte [bx+2], 80h
    or [bx+2], ah
    ret

slide:                      ; AL = -7 to 7
    mov ah, [bx+1]
    xor al, al
    cmp byte [bx], 0
    je .none
    test ah, 80h
    jz .none
    test ah, 7
    jz .none
    mov al, ah
    and al, 7
    neg al
    add al, 8
    test ah, 8
    jnz .none
    neg al
.none:
    ret
change_slide:
    cmp byte [bx], 0
    je .none
    push ax
    call slide
    pop dx
    add al, dl
    cmp al, 7
    jg .none
    cmp al, -7
    jl .none
    mov ah, 8               ; no sliding
    test al, al
    jz .set
    mov ah, 98h             ; up, at every second chance
    jns .up
    mov ah, 90h
    neg al
.up:
    neg al
    add al, 8
    or ah, al
.set:
    mov [bx+1], ah
.none:
    ret

fade_at:                    ; BX = where the fading is
    cmp byte [bx], 0
    jne .tone
    inc bx
.tone:
    ret
change_fade:
    call fade_at
    mov ah, [bx]
    and ah, 0Fh
    add ah, al
    cmp ah, 15
    ja .none
    and byte [bx], 0F0h
    or [bx], ah
    cmp byte [bx], 0
    jne .none
    call effect_at
    cmp byte [bx], 0
    jne .none
    cmp byte [bx+1], 0      ; a thin tone may not become noise
    je .none
    mov byte [bx], 10h
.none:
    ret

length_place:               ; SI = the place of its length in the table
    mov al, [bx+3]
    mov cl, 3
    shr al, cl
    mov si, lengths
.next:
    cmp [si], al
    je .found
    add si, 2
    cmp si, lengths_end-2
    jb .next
.found:
    ret
change_length:
    cbw
    shl ax, 1
    push ax
    call length_place
    pop ax
    add si, ax
    cmp si, lengths
    jb .none
    cmp si, lengths_end
    jae .none
    mov al, [si]
    mov cl, 3
    shl al, cl
    and byte [bx+3], 7
    or [bx+3], al
.none:
    ret
; the number in the chip, and what it means in 1/120 s
lengths     db 3,2, 5,4, 7,6, 9,8, 11,10, 13,12, 15,14, 17,16, 19,18, 21,20, 23,22, 25,24, 27,26, 29,28, 31,30
            db 30,32, 4,40, 18,48, 10,60, 26,72, 6,80, 20,96, 8,160, 22,192, 24,193, 1,254
lengths_end:

play_effect:                ; the sound BX on the speaker. It knows no loudness, so this is only like it
    call all_off
    mov ax, [frames]
    mov [seen], ax
    call length_place
    mov al, [si+1]
    xor ah, ah
    shr ax, 1
    push ax                 ; frames until its end
    push bx
    call fade_at
    mov al, [bx]
    pop bx
    test al, 10h            ; it does not fade
    mov cx, 0FFFFh
    jnz .faded
    and al, 0Fh
    inc al
    mov ah, 4
    mul ah
    mov cx, ax
.faded:
    pop ax
    cmp cx, ax
    jbe .short
    mov cx, ax
.short:
    inc cx
    call period
.frame:
    push cx
    cmp byte [bx], 0
    je .noise
    cmp dx, 8
    jb .end
    test dh, 0F8h
    jnz .end
    mov ax, dx
    inc ax
    mov cx, 32
    push dx
    mul cx
    mov cx, 3
    div cx
    call speaker_on
    pop dx
    call slide
    test al, al
    jz .wait
    push ax
    mov ch, [bx+1]          ; how often in 1/120 s
    mov cl, 4
    shr ch, cl
    and ch, 7
    inc ch
    pop ax
    add byte [slide_left], 2
    cmp [slide_left], ch
    jb .wait
    mov byte [slide_left], 0
    mov cl, [bx+1]
    and cl, 7
    mov si, dx
    shr si, cl
    test al, al
    jns .up
    add dx, si
    jmp .wait
.up:
    sub dx, si
    jmp .wait
.noise:
    mov ax, [random]
    mov cx, 25173
    push dx
    mul cx
    pop dx
    add ax, 13849
    mov [random], ax
    mov cl, 5
    shr ax, cl
    mov cl, [bx+2]
    and cl, 0Fh
    inc cl
    mov ch, 0
    push dx
    xor dx, dx
    mul cx
    mov cx, 8
    div cx
    pop dx
    add ax, 200
    call speaker_on
.wait:
    push dx
    push bx
    call wait_frame
    pop bx
    pop dx
    jnz .end
    pop cx
    dec cx
    jz .over
    jmp .frame
.over:
    jmp speaker_off
.end:
    pop cx
    jmp speaker_off

; ---- The screen ----

draw_all:
    mov es, [video]
    xor di, di
    mov cx, 24*80
    mov ax, PLAIN*256+' '
    rep stosw
    push cs
    pop es
    mov byte [said], 1
    call draw_title
    cmp byte [sounds], 0
    je .song
    mov si, sound_help
    call draw_texts
    jmp draw_sounds
.song:
    mov si, song_help
    call draw_texts
draw_song:
    call draw_title
    mov ax, [step]
    and ax, -SHOWN
    mov cx, SHOWN
.next:
    push ax
    push cx
    call draw_step
    pop cx
    pop ax
    inc ax
    loop .next
    ret

draw_texts:                 ; at SI: place on the screen, colour, text; until a place is 0
    lodsw
    test ax, ax
    jz .done
    mov di, ax
    lodsb
    mov ah, al
    call write
    jmp draw_texts
.done:
    ret

write:                      ; SI at DI with the colour AH. DI = behind it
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

draw_title:
    mov es, [video]
    xor di, di
    mov ax, TITLE*256+' '
    mov cx, 80
    rep stosw
    push cs
    pop es
    mov si, file_name
    mov di, 2
    mov ah, TITLE
    call write
    mov si, msg_effects
    cmp byte [sounds], 0
    jne .last
    mov si, msg_speed
    mov di, 30*2
    mov al, [speed]
    call .number
    mov si, msg_octave
    mov di, 44*2
    mov al, [octave]
    call .number
    mov si, msg_steps
    mov di, 58*2
    mov ax, [length]
    call .long
    ret
.last:
    mov di, 30*2
    mov ah, TITLE
    jmp write
.number:
    xor ah, ah
.long:
    push ax
    mov ah, TITLE
    call write
    pop ax
    push di
    mov di, line
    call to_digits
    mov byte [di], 0
    pop di
    mov si, line
    mov ah, TITLE
    jmp write

draw_step:                  ; the step AX
    mov [drawing], ax
    mov bx, ax
    and ax, 15
    add ax, 3
    mov dl, 160
    mul dl
    mov di, ax
    mov ax, bx
    and ax, SHOWN-1
    mov cl, 4
    shr ax, cl
    mov dl, 38              ; 19 letters to the next column
    mul dl
    add di, ax
    add di, 4
    mov ax, bx              ; its number
    inc ax
    mov cl, 100
    div cl
    mov cl, ah
    mov bh, BRIGHT
    test bl, 3
    jz .beat
    mov bh, PLAIN
.beat:
    mov es, [video]
    call .digit
    mov al, cl
    xor ah, ah
    mov cl, 10
    div cl
    mov cl, ah
    call .digit
    mov al, cl
    call .digit
    add di, 4
    xor dl, dl
    call .cell
    add di, 4
    inc dl
    call .cell
    push cs
    pop es
    ret
.digit:
    add al, '0'
    mov ah, bh
    stosw
    ret
.cell:
    mov ax, [drawing]
    call cell
    mov al, [bx]
    mov bx, [drawing]
    mov dh, PLAIN
    mov si, msg_hold
    cmp al, HELD
    je .text
    mov si, msg_rest
    cmp al, SILENT
    je .text
    mov dh, NOTE
    push di
    push es
    push cs
    pop es
    mov di, line
    push di
    call note_name
    pop si
    pop es
    pop di
.text:
    cmp bx, [length]
    jb .inside
    mov si, msg_outside
    mov dh, PLAIN
.inside:
    cmp bx, [step]
    jne .no_cursor
    cmp dl, [voice]
    jne .no_cursor
    mov dh, TITLE
.no_cursor:
    mov ah, dh
    mov cx, 3
.letter:
    lodsb
    stosw
    loop .letter
    ret

note_name:                  ; the note AL at DI, three letters like C-4 or C#4
    add al, 8
    xor ah, ah
    mov cl, 12
    div cl
    push ax
    mov al, ah
    xor ah, ah
    shl ax, 1
    mov si, ax
    mov ax, [note_names+si]
    stosw
    pop ax
    add al, '1'
    stosb
    ret
note_names  db 'C-C#D-D#E-F-F#G-G#A-A#B-'

draw_sounds:
    xor ax, ax
.next:
    push ax
    call .one
    pop ax
    inc ax
    cmp ax, 8
    jb .next
    ret
.one:
    mov [drawing], ax
    mov bx, ax
    shl bx, 1
    shl bx, 1
    add bx, song+2*SONG_SIZE
    mov dl, 160
    mul dl
    add ax, 5*160+8
    mov di, ax
    mov ax, [drawing]       ; the number that GBASIC knows
    add ax, 8
    mov dh, 0FFh
    call .value
    xor dh, dh              ; the kind
    call kind
    xor ah, ah
    mov cl, 7
    mul cl
    add ax, kinds
    mov si, ax
    call .show
    cmp byte [bx], 0        ; how high
    je .noise
    push dx
    call period
    call note_of
    pop dx
    push di
    mov di, line
    call note_name
    mov byte [di], 0
    pop di
    mov si, line
    call .show
    call slide
    test al, al
    jz .no_slide
    push di
    mov di, line
    mov ah, '+'
    jns .sign
    mov ah, '-'
    neg al
.sign:
    xchg al, ah
    stosb
    mov al, ah
    add al, '0'
    stosb
    mov byte [di], 0
    pop di
    mov si, line
    call .show
    jmp .fade
.noise:
    mov al, [bx+2]
    and al, 0Fh
    neg al
    add al, 15
    xor ah, ah
    call .value
.no_slide:
    mov si, msg_dash
    call .show
.fade:
    push bx
    call fade_at
    mov al, [bx]
    pop bx
    and ax, 0Fh
    call .value
    call length_place
    mov al, [si+1]
    mov cl, 5               ; in 1/100 s
    mul cl
    mov cl, 6
    div cl
    xor ah, ah
.value:                     ; AX as a number
    push di
    push bx
    push dx
    mov di, line
    call to_digits
    mov byte [di], 0
    pop dx
    pop bx
    pop di
    mov si, line
.show:                      ; SI at DI, column DH; both go on
    mov ah, PLAIN
    cmp dh, 0FFh
    je .colour
    mov ah, NOTE
    mov al, [effect]
    cmp al, [drawing]
    jne .colour
    cmp dh, [field]
    jne .colour
    mov ah, TITLE
.colour:
    mov es, [video]
    mov cx, 10
.letter:
    lodsb
    test al, al
    jnz .put
    dec si
    mov al, ' '
.put:
    stosw
    loop .letter
    add di, 4
    inc dh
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
    jmp write
.done:
    ret

; ---- The file ----

save:
    mov si, msg_saving
    call say
    call all_off
    mov es, [text]
    xor di, di
    mov si, header
    call .text
    mov al, [speed]
    call .number
    mov si, header_melody
    call .text
    xor dl, dl
    call .voice
    mov si, header_bass
    call .text
    mov dl, 1
    call .voice
    mov si, header_effects
    call .text
    mov si, song+2*SONG_SIZE
    mov cx, 8
.effect:
    push cx
    push si
    mov si, msg_byte
    call .text
    pop si
    mov cx, 4
.byte:
    lodsb
    call .number
    dec cx
    jz .effect_done
    mov ax, ', '
    stosw
    jmp .byte
.effect_done:
    call .new_line
    pop cx
    loop .effect
    push cs
    pop es
    mov [size], di
    mov dx, file_name
    xor cx, cx
    mov ah, 3Ch
    int 21h
    jc .failed
    mov bx, ax
    mov cx, [size]
    push ds
    mov ds, [text]
    xor dx, dx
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
    cmp ax, [size]
    jne .failed
    mov byte [changed], 0
    mov si, msg_saved
    call say
    clc
    ret
.failed:
    mov si, msg_not_saved
    call say
    stc
    ret

.voice:                     ; the notes of the voice DL
    mov byte [in_line], 0
    xor ax, ax
.note:
    call cell
    mov cl, [bx]
    cmp cl, HELD            ; nothing at the beginning is silence
    jne .is_note
    mov cl, SILENT
.is_note:
    xor ch, ch              ; how long, in 1/60 s
    mov [this_note], cl
.longer:
    add ch, [speed]
    inc ax
    cmp ax, [length]
    jae .long
    inc bx
    cmp byte [bx], HELD
    jne .long
    mov cl, ch
    add cl, [speed]
    jnc .longer             ; a very long one is several
    mov cl, [this_note]     ; which begin again
    mov [bx], cl
.long:
    push ax
    push cx
    mov si, msg_comma
    cmp byte [in_line], 0
    jne .comma
    mov si, msg_byte
.comma:
    call .text
    mov al, [this_note]
    call .name
    mov si, msg_comma
    call .text
    pop cx
    mov al, ch
    call .number
    inc byte [in_line]
    cmp byte [in_line], 8
    jb .same_line
    mov byte [in_line], 0
    call .new_line
.same_line:
    pop ax
    cmp ax, [length]
    jae .last
    jmp .note
.last:
    cmp byte [in_line], 0
    je .end
    call .new_line
.end:
    mov si, msg_end
    jmp .text

.name:                      ; the note AL as GBASIC and ASM65 know it
    cmp al, SILENT
    jne .sounds
    mov al, '0'
    stosb
    ret
.sounds:
    push dx
    push es
    push di
    push cs
    pop es
    mov di, line
    call note_name
    pop di
    pop es
    pop dx
    mov al, [line]
    stosb
    mov al, [line+2]
    stosb
    cmp byte [line+1], '#'
    jne .texted
    mov ax, '+1'
    stosw
    ret
.number:                    ; AL
    push bx
    push dx
    xor ah, ah
    call to_digits
    pop dx
    pop bx
    ret
.new_line:
    mov ax, 0A0Dh
    stosw
    ret
.text:                      ; SI with the ends of lines as DOS has them
    lodsb
    test al, al
    jz .texted
    cmp al, 10
    jne .plain
    call .new_line
    jmp .text
.plain:
    stosb
    jmp .text
.texted:
    ret

unpack:                     ; the song as steps
    mov byte [divide], 0
    mov si, song
    call .common
    mov si, song+SONG_SIZE
    call .common
    mov al, [song_speed]
    test al, al
    jz .guess
    mov ah, al              ; every length can be divided by it?
    mov bl, [divide]
    test bl, bl
    jz .speed
    mov al, bl
    xor ah, ah
    div byte [song_speed]
    test ah, ah
    mov al, [song_speed]
    jz .speed
.guess:
    mov al, [divide]
.smaller:
    cmp al, 30
    jbe .speed
    shr al, 1
    jnc .smaller
    rcl al, 1
.speed:
    test al, al
    jnz .has_speed
    mov al, 8
.has_speed:
    mov [speed], al
    mov si, song
    mov di, cells
    call .voice
    mov [length], ax
    mov si, song+SONG_SIZE
    mov di, cells+MOST_STEPS
    call .voice
    cmp ax, [length]
    jbe .longest
    mov [length], ax
.longest:
    cmp word [length], 0
    jne .some
    mov word [length], 32
.some:
    mov di, cells
    mov ax, [steps_melody]
    call .repeat
    mov di, cells+MOST_STEPS
    mov ax, [steps_bass]
.repeat:                    ; AX steps at DI again and again, up to the length
    test ax, ax
    jz .full
    mov cx, [length]
    sub cx, ax
    jbe .full
    mov si, di
    add di, ax
    rep movsb
.full:
    ret

.common:                    ; the largest number that divides all lengths of SI
    lodsw
    cmp al, 0FFh
    je .full
    mov al, [divide]
.divide:                    ; AL and AH
    test ah, ah
    jz .divided
    mov bl, ah
    xor ah, ah
    div bl                  ; AH = what is left
    mov al, bl
    jmp .divide
.divided:
    mov [divide], al
    jmp .common

.voice:                     ; the notes at SI as cells at DI. AX = how many
    mov bx, di
    add bx, MOST_STEPS           ; not behind this
    push di
.note:
    lodsw
    cmp al, 0FFh
    je .voiced
    mov dl, al
    test al, al
    jnz .sounding
    mov dl, SILENT
.sounding:
    mov al, ah
    xor ah, ah
    div byte [speed]
    test al, al
    jz .note
    mov cl, al
    xor ch, ch
    lea ax, [di]
    add ax, cx
    cmp ax, bx
    ja .too_long
    mov al, dl
    stosb
    dec cx
    mov al, HELD
    rep stosb
    jmp .note
.voiced:
    pop ax
    push ax
    sub di, ax
    pop bx
    mov ax, di
    cmp bx, cells
    jne .is_bass
    mov [steps_melody], ax
    ret
.is_bass:
    mov [steps_bass], ax
    ret
.too_long:
    mov dx, msg_too_fine
    jmp quit_with

k_quit:
    cmp byte [changed], 0
    je quit
    mov si, msg_save
    call say
.ask:
    xor ah, ah
    int 16h
    cmp al, 27
    je .stay
    and al, 0DFh
    cmp al, 'N'
    je quit
    cmp al, 'Y'
    jne .ask
    call save
    jnc quit
    ret
.stay:
    mov si, msg_empty
    jmp say
quit:
    call all_off
    cmp byte [card], 0
    je .no_card
    call quiet
.no_card:
    xor cx, cx
    call set_timer
    push ds
    lds dx, [old_timer]
    mov ax, 2508h
    int 21h
    pop ds
    mov al, [old_mode]
    xor ah, ah
    int 10h
    mov ax, 4C00h
    int 21h

%include "synth.inc"
%include "songfile.inc"
%include "textfile.inc"

msg_usage   db 'TUNES CAVES writes the music and the sounds in CAVES.SNG for a game of the console.', 13, 10, '$'
msg_too_fine db 'This song is too long or too fine for TUNES. EDIT can change it.', 13, 10, '$'
msg_speed   db 'Speed ', 0
msg_octave  db 'Octave ', 0
msg_steps   db 'Steps ', 0
msg_effects db 'Sounds for SOUND 8 to 15', 0
msg_hold    db ' . '
msg_rest    db '---'
msg_outside db '   '
msg_dash    db '-', 0
kinds       db 'soft', 0, 0, 0, 'sharp', 0, 0, 'thin', 0, 0, 0, 'noise', 0, 0, 'buzz', 0, 0, 0
msg_new     db 'A new song. Press a few letters, then F5.', 0
msg_no_note db 'The console has no such note. - and + change the octave.', 0
msg_playing db 'Any key stops.', 0
msg_copied  db 'Go to another column and press F10 to put these 16 steps there.', 0
msg_saving  db 'Saving...', 0
msg_saved   db 'Saved', 0
msg_not_saved db 'Not saved! Is the disk full?', 0
msg_save    db 'Save it? Y or N', 0
msg_empty   db 0

%macro AT 3                 ; row, column, colour
    dw (%1)*160+(%2)*2
    db %3
%endmacro
song_help:
    AT 2, 2, PLAIN
    db 'Step Melody Bass', 0
    AT 2, 21, PLAIN
    db 'Step Melody Bass', 0
    AT 2, 40, PLAIN
    db 'Step Melody Bass', 0
    AT 2, 59, PLAIN
    db 'Step Melody Bass', 0
    AT 20, 2, BRIGHT
    db 'Piano:   S D   G H J     2 3   5 6 7     9 0', 0
    AT 21, 2, BRIGHT
    db '        Z X C V B N M   Q W E R T Y U   I O P       - + octave', 0
    AT 22, 2, PLAIN
    db 'Space:silence  Del:empty  Ins Backspace:step in, out  Tab:voice  Esc:exit', 0
    AT 23, 2, PLAIN
    db 'F2:save F3:slower F4:faster F5:play F6:from here F7:end F8:sounds F9 F10:copy', 0
    dw 0
sound_help:
    AT 3, 4, PLAIN
    db 'SOUND       Kind        Height      Slide       Fading      1/100 s', 0
    AT 15, 4, PLAIN
    db 'Arrows: another one     - + : less, more     PgUp PgDn: an octave', 0
    AT 16, 4, PLAIN
    db 'Enter:play again     F2:save     F8:back to the music     Esc:exit', 0
    AT 18, 4, PLAIN
    db 'In GBASIC write SOUND 8. The speaker is not as good as the console, so', 0
    AT 19, 4, PLAIN
    db 'listen to it with TRY, too. 0 fades at once, 15 slowly.', 0
    dw 0

header      db '; Music and sounds from TUNES. A note, then how long it is, in 1/60 s. 0 is silence.', 10, '; speed ', 0
header_melody db 10, 10, 'song_melody:', 10, 0
header_bass db 10, 'song_bass:', 10, 0
header_effects db 10, 'song_effects:', 10, 0
msg_byte    db '    .byte ', 0
msg_comma   db ', ', 0
msg_end     db '    .byte END', 10, 0
starter_effects:
    db 83h, 08h, 7Ch, 29h   ; a coin
    db 82h, 9Ah, 0FDh, 31h  ; a jump
    db 44h, 92h, 0A9h, 49h  ; a fall
    db 0, 04h, 05h, 9 << 3  ; a shot
    db 0, 0Ah, 0Ch, 20 << 3 ; an explosion
    db 02h, 08h, 0C9h, 30h  ; a click
    db 86h, 9Bh, 0ABh, 49h  ; up
    db 0, 08h, 84h, 9 << 3  ; a motor

section .bss
bss_begin:
video       resw 1
step        resw 1
length      resw 1
drawing     resw 1
frames      resw 1
seen        resw 1
passed      resw 1
test_left   resw 1
old_timer   resw 2
random      resw 1
size        resw 1
steps_melody resw 1
steps_bass  resw 1
voice       resb 1          ; 0 melody, 1 bass
speed       resb 1          ; of a step, in 1/60 s
octave      resb 1
sounds      resb 1          ; the other page
effect      resb 1          ; 0 to 7
field       resb 1          ; 0 to 4
card        resb 1
changed     resb 1
have_clip   resb 1
said        resb 1
old_mode    resb 1
divide      resb 1
in_line     resb 1
this_note   resb 1
slide_left  resb 1
clip        resb 32
cells       resb 2*MOST_STEPS
            resb 512
stack_top:
section .text
