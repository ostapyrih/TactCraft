; PLAY: music and recordings for the Sound Blinchyk. By Blinchyk Labs, 1990.
;   PLAY            shows the .TUN, .IMF, .WLF and .WAV files of this directory
;   PLAY file       plays one and ends; a key stops it. Good for batch files.
; TUN is text, see SONG.TXT. IMF and WLF are writes to the synthesizer. WAV has to be mono, 8 bits, up to 23000 Hz.
; With WINDOW defined it becomes VPLAY, which runs in Vikna. Build with emulator/tools/build_dos.sh.
cpu 8086
org 100h
%ifdef WINDOW
%include "vikna.inc"
%endif

MOST        equ 80          ; files in the list
ROWS        equ 14
NAME        equ 13
TEXT_MOST   equ 65000       ; bytes of a file with music
NOTES       equ 18000       ; bytes of the notes made from a text
HALF        equ 8192        ; of the memory from which the card takes a recording
UNITS       equ 192         ; in a whole note
VOICES      equ 9
DRUMS       equ 9           ; number of that instrument
SYNTH       equ 388h
DSP         equ 220h

struc VOICE
.next       resw 1          ; its place in the notes, 0 when it has ended
.left       resw 1          ; units of the note that is sounding
.gap        resb 1          ; units before the end when it is released
.held       resb 1          ; what to write into B0h to release it, or 0
endstruc

start:
    cld
    mov sp, stack_top
    push cs
    pop es
    mov di, bss_start
    mov cx, stack_top-256
    sub cx, di
    xor al, al
    rep stosb
    mov bx, stack_top+15
    mov cl, 4
    shr bx, cl
    mov ah, 4Ah
    int 21h
    mov dx, disk_error      ; DOS must not stop everything to ask about a disk
    mov ax, 2524h
    int 21h
    mov dx, on_break
    mov ax, 2523h
    int 21h
    mov bx, TEXT_MOST/16+1
    mov ah, 48h
    int 21h
    jc .no_memory
    mov [text_seg], ax
    mov bx, HALF*4/16
    mov ah, 48h
    int 21h
    jc .no_memory
    mov bx, ax              ; the card cannot go over a border of 64 KB
    and bx, 0FFFh
    cmp bx, 1000h-HALF*2/16
    jbe .fits
    add ax, HALF*2/16
.fits:
    mov [sample_seg], ax
    call find_card
    mov si, msg_no_card
    jc .bad
    mov si, 81h             ; a file in the command?
.blank:
    lodsb
    cmp al, 13
    je menu
    cmp al, ' '
    jbe .blank
    dec si
    mov di, path
.letter:
    lodsb
    cmp al, ' '
    jbe .named
    cmp di, path+79
    jae .letter
    stosb
    jmp .letter
.named:
    mov byte [di], 0
    mov si, path
    call play
    jc .bad
.playing:
    call work
    mov cx, 1
    call vk_event
    jnc .stop
    cmp byte [playing], 0
    jne .playing
.stop:
    call stop
    mov ax, 4C00h
    int 21h
.no_memory:
    mov si, msg_memory
.bad:                       ; SI = why
%ifdef WINDOW
    call vk_desk
    call vk_message
%else
.char:
    lodsb
    test al, al
    jz .said
    int 29h
    jmp .char
.said:
    mov al, 13
    int 29h
    mov al, 10
    int 29h
%endif
    mov ax, 4C01h
    int 21h

disk_error:
    mov al, 3
on_break:
    iret

; ---- The list ----

menu:
    call read_names
    mov word [message], msg_help
    cmp word [names], 0
    jne .draw
    mov word [message], msg_nothing
.draw:
    call draw
.wait:
    call work
    mov cx, 1
    call vk_event
    jnc .key
    mov al, [playing]
    cmp al, [shown]
    jne .draw
    call seconds
    cmp ax, [shown_seconds]
    jne .draw
    jmp .wait
.key:
    cmp ah, 4
    jae .row
    cmp ax, 27
    je .exit
    cmp ax, 13
    je .play
    cmp ax, ' '
    je .stop
    mov bx, -1
    cmp ax, 148h
    je .move
    neg bx
    cmp ax, 150h
    je .move
    mov bx, ROWS
    cmp ax, 151h
    je .move
    neg bx
    cmp ax, 149h
    jne .wait
.move:
    add bx, [chosen]
    jns .not_first
    xor bx, bx
.not_first:
    cmp bx, [names]
    jb .place
    mov bx, [names]
    dec bx
    jns .place
    xor bx, bx
.place:
    mov [chosen], bx
    jmp .draw
.row:
    sub ax, 401h
    add ax, [first]
    cmp ax, [names]
    jae .wait
    mov [chosen], ax
    cmp bh, 2
    jne .draw
.play:
    mov ax, [chosen]
    cmp ax, [names]
    jae .wait
    call name
    call play
    jnc .draw
    mov [message], si
    jmp .draw
.stop:
    call stop
    jmp .draw
.exit:
    call stop
%ifndef WINDOW
    call vk_desk
    xor dx, dx
    call goto
%endif
    mov ax, 4C00h
    int 21h

name:                       ; SI = name number AX
    push dx
    mov dx, NAME
    mul dx
    add ax, name_list
    mov si, ax
    pop dx
    ret

read_names:
    mov ah, 1Ah
    mov dx, found
    int 21h
    mov ah, 4Eh
    xor cx, cx
    mov dx, any_file
    int 21h
.next:
    jc .done
    cmp word [names], MOST
    jae .done
    mov si, found+1Eh
.end:
    lodsb
    test al, al
    jz .skip
    cmp al, '.'
    jne .end
    call kind
    jc .skip
    mov ax, [names]
    call name
    mov di, si
    mov si, found+1Eh
    mov cx, NAME
    rep movsb
    inc word [names]
.skip:
    mov ah, 4Fh
    int 21h
    jmp .next
.done:
    ret

kind:                       ; SI = ending of a name. AL = 1 TUN, 2 IMF, 3 WLF, 4 WAV. Carry for others.
    push bx
    push dx
    mov dx, [si]
    and dx, 0DFDFh
    mov ah, [si+2]
    and ah, 0DFh
    mov bx, endings
    mov al, 1
.next:
    cmp dx, [bx]
    jne .other
    cmp ah, [bx+2]
    je .found
.other:
    add bx, 3
    inc al
    cmp al, 4
    jbe .next
    stc
.found:
    pop dx
    pop bx
    ret

seconds:                    ; AX = since the beginning, 0FFFFh when nothing plays
    mov ax, -1
    cmp byte [playing], 0
    je .done
    push cx
    push dx
    xor ah, ah
    int 1Ah
    mov ax, dx
    sub ax, [began]
    mov cx, 10
    mul cx
    mov cx, 182
    div cx
    pop dx
    pop cx
.done:
    ret

draw:
    mov ax, [chosen]        ; keep it in sight
    cmp ax, [first]
    jae .not_above
    mov [first], ax
.not_above:
    mov bx, [first]
    add bx, ROWS-1
    cmp ax, bx
    jbe .in_sight
    sub ax, ROWS-1
    mov [first], ax
.in_sight:
    call vk_desk
    mov si, text_title
    mov dx, 20Eh
    mov bx, (ROWS+7)*256+52
    call vk_window
    mov dx, 410h
    mov cx, 401h
    mov ax, [first]
.row:
    cmp ax, [names]
    jae .rows_done
    push ax
    push cx
    mov bl, VK_PAPER
    cmp ax, [chosen]
    jne .plain
    mov bl, VK_INK
.plain:
    call name
    mov di, line            ; name and kind, in columns
    mov cx, 16
    push di
    mov al, ' '
    push cx
    mov cx, 46
    rep stosb
    pop cx
    mov byte [di], 0
    pop di
    inc di
.letter:
    lodsb
    test al, al
    jz .named
    stosb
    cmp al, '.'
    jne .letter
    push si
    jmp .letter
.named:
    pop si                  ; behind the point
    call kind
    mov si, kind_music
    cmp al, 4
    jne .kind
    mov si, kind_sound
.kind:
    mov di, line+18
.kind_letter:
    lodsb
    test al, al
    jz .kind_done
    stosb
    jmp .kind_letter
.kind_done:
    mov si, line
    mov al, bl
    push dx
    call vk_print
    pop dx
    pop cx
    mov bx, 100h+46
    call vk_zone
    inc cx
    inc dh
    pop ax
    inc ax
    cmp dh, 4+ROWS
    jb .row
.rows_done:
    mov al, [playing]
    mov [shown], al
    call seconds
    mov [shown_seconds], ax
    mov si, [message]
    cmp byte [playing], 0
    je .message
    mov di, line            ; "0:12  the title"
    mov cl, 60
    div cl
    push ax
    add al, '0'
    stosb
    mov al, ':'
    stosb
    pop ax
    mov al, ah
    aam
    xchg al, ah
    add ax, 3030h
    stosw
    mov ax, '  '
    stosw
    mov si, title
    mov cx, 38
.title:
    lodsb
    stosb
    test al, al
    loopnz .title
    mov byte [di], 0
    mov si, line
.message:
    mov dx, (5+ROWS)*256+10h
    mov al, VK_PAPER
    call vk_print
    mov si, button_play
    mov dx, (7+ROWS)*256+10h
    mov cx, 13
    call vk_button
    mov si, button_stop
    add dl, 2
    mov cx, ' '
    call vk_button
    mov si, button_exit
    add dl, 2
    mov cx, 27
    jmp vk_button

; ---- Playing ----

play:                       ; the file SI. Carry and SI = why, when it does not work
    push si
    call stop
    pop si
    push si
    mov di, title           ; until there is a better one
    mov cx, 39
.name:
    lodsb
    stosb
    test al, al
    loopnz .name
    mov byte [di], 0
    pop si
    mov dx, si
    mov bx, si              ; its ending is behind the last point
.search:
    lodsb
    test al, al
    jz .searched
    cmp al, '.'
    jne .search
    mov bx, si
    jmp .search
.searched:
    mov si, bx
    call kind
    mov si, msg_kind
    jc .done
    mov [file_kind], al
    mov ax, 3D00h
    int 21h
    mov si, msg_file
    jc .done
    mov [file], ax
    cmp byte [file_kind], 4
    je play_recording
    push ds
    mov bx, ax
    mov cx, TEXT_MOST
    mov ds, [text_seg]
    xor dx, dx
    mov ah, 3Fh
    int 21h
    pop ds
    mov [text_size], ax
    pushf
    call close
    popf
    mov si, msg_file
    jc .done
    cmp byte [file_kind], 1
    je play_text
    jmp play_writes
.done:
    ret

close:
    mov bx, [file]
    mov ah, 3Eh
    int 21h
    mov word [file], 0
    ret

begin:                      ; CX = clocks of the timer from one step to the next, BX = the routine for each
    mov [routine], bx
    mov [divisor], cx
    call note_time
    mov byte [playing], 1
    push es
    mov ax, 3508h
    int 21h
    mov [old_timer], bx
    mov [old_timer+2], es
    pop es
    mov dx, on_timer
    mov ax, 2508h
    int 21h
    mov cx, [divisor]
set_timer:                  ; CX = clocks
    mov al, 36h
    out 43h, al
    mov al, cl
    out 40h, al
    mov al, ch
    out 40h, al
    clc
    ret

note_time:
    xor ah, ah
    int 1Ah
    mov [began], dx
    ret

on_timer:
    push ax
    push ds
    push cs
    pop ds
    push bx
    push cx
    push dx
    push si
    push di
    push es
    cld
    cmp byte [playing], 0
    je .quiet
    call [routine]
.quiet:
    pop es
    pop di
    pop si
    pop dx
    pop cx
    pop bx
    mov ax, [divisor]       ; the clock of the computer goes on at its own pace
    add [passed], ax
    jc .clock
    mov al, 20h
    out 20h, al
    pop ds
    pop ax
    iret
.clock:
    pop ds
    pop ax
    jmp far [cs:old_timer]

stop:
    cmp word [old_timer+2], 0
    je .no_timer
    cli
    mov byte [playing], 0
    push ds
    lds dx, [old_timer]
    mov ax, 2508h
    int 21h
    pop ds
    mov word [old_timer+2], 0
    xor cx, cx
    call set_timer
    sti
.no_timer:
    mov byte [playing], 0
    cmp word [file], 0
    je .no_file
    call close
    call reset_dsp
.no_file:
quiet:                      ; every register to zero, and the volumes down
    mov cx, 0F5h
.next:
    mov al, cl
    mov ah, 0
    cmp al, 40h
    jb .write
    cmp al, 56h
    jae .write
    mov ah, 3Fh
.write:
    cmp al, 2
    jb .skip
    cmp al, 4
    jbe .skip
    call synth
.skip:
    loop .next
    mov ax, 2001h           ; allow the other waves
    ; and go on
synth:                      ; register AL = AH
    push dx
    mov dx, SYNTH
    out dx, al
    inc dx
    xchg al, ah
    out dx, al
    xchg al, ah
    pop dx
    ret

find_card:                  ; the timers of the synthesizer tell that it is there. Carry when not.
    mov ax, 6004h
    call synth
    mov ax, 8004h
    call synth
    mov dx, SYNTH
    in al, dx
    and al, 0E0h
    jnz .none
    mov ax, 0FF02h
    call synth
    mov ax, 2104h
    call synth
    mov cx, 400
.wait:
    in al, dx
    loop .wait
    and al, 0E0h
    mov bl, al
    mov ax, 6004h
    call synth
    mov ax, 8004h
    call synth
    cmp bl, 0C0h
    jne .none
    call quiet
    clc
    ret
.none:
    stc
    ret

; ---- IMF: register, value, and how long to wait then ----

play_writes:
    mov word [next_write], 0
    mov ax, [text_size]
    mov [end_writes], ax
    push es
    mov es, [text_seg]
    mov ax, [es:0]
    pop es
    test ax, ax             ; the newer kind begins with its length
    jz .older
    mov word [next_write], 2
    add ax, 2
    cmp ax, [end_writes]
    ja .older
    mov [end_writes], ax
.older:
    mov word [delay], 1
    mov cx, 2131            ; 560 times in a second
    cmp byte [file_kind], 3
    jne .speed
    mov cx, 1705            ; 700
.speed:
    mov bx, step_writes
    jmp begin

step_writes:
    dec word [delay]
    jnz .done
    mov es, [text_seg]
    mov si, [next_write]
.next:
    mov ax, si
    add ax, 4
    jc .end
    cmp ax, [end_writes]
    ja .end
    es lodsw
    call synth
    es lodsw
    test ax, ax
    jz .next
    mov [delay], ax
    mov [next_write], si
.done:
    ret
.end:
    mov byte [playing], 0
    ret

; ---- TUN: a text ----

play_text:
    mov word [tempo], 120
    mov word [note_end], notes
    mov byte [drums], 0
    mov byte [voice], 1
.voice:
    mov al, [voice]
    xor ah, ah
    dec ax
    mov bx, VOICE_size
    mul bx
    add ax, voices
    mov bx, ax
    mov ax, [note_end]
    mov [bx+VOICE.next], ax
    mov word [bx+VOICE.left], 0
    mov byte [bx+VOICE.held], 0
    mov byte [octave], 4
    mov word [length], UNITS/4
    mov word [last_note], 0
    mov byte [volume], 15
    xor al, al
    call instrument
    call read_voice
    jc .bad
    mov al, 0FFh
    call put
    inc byte [voice]
    cmp byte [voice], VOICES
    jbe .voice
    mov ax, 1491478 & 0FFFFh
    mov dx, 1491478 >> 16
    div word [tempo]
    mov cx, ax
    mov bx, step_notes
    jmp begin
.bad:
    call quiet
    mov si, line_error
    stc
    ret

put:                        ; AL to the notes
    push di
    mov di, [note_end]
    cmp di, notes+NOTES
    jae .full
    mov [di], al
    inc word [note_end]
.full:
    pop di
    ret

letter:                     ; AL = the next one of the file, a capital. 0 at the end.
    xor al, al
    cmp si, [text_size]
    jae .done
    push es
    mov es, [text_seg]
    es lodsb
    pop es
    cmp al, 26
    je .none
    cmp al, 'a'
    jb .done
    cmp al, 'z'
    ja .done
    sub al, 32
.done:
    ret
.none:
    xor al, al
    ret

read_voice:                 ; the lines of this voice. Carry and [line_error] when there is a mistake
    xor si, si
    mov word [line_number], 0
.line:
    inc word [line_number]
.blank:
    call letter
    test al, al
    jz .end
    cmp al, 10
    je .line
    cmp al, ' '
    jbe .blank
    cmp al, ';'
    je .skip
    cmp al, '1'
    jb mistake
    cmp al, '9'
    jbe .number
    cmp al, 'T'
    jne mistake
    cmp byte [voice], 1
    jne .skip
    call letter             ; TITLE or TEMPO
    cmp al, 'I'
    je .title
    cmp al, 'E'
    jne mistake
    call after_word
    call number
    cmp ax, 30
    jb mistake
    cmp ax, 255
    ja mistake
    mov [tempo], ax
.skip:
    call letter
    test al, al
    jz .end
    cmp al, 10
    jne .skip
    jmp .line
.end:
    clc
    ret
.title:
    call after_word
    mov di, title
    push es
    mov es, [text_seg]
.title_letter:
    cmp si, [text_size]
    jae .title_end
    es lodsb
    cmp al, 13
    jbe .title_end
    cmp di, title+38
    jae .title_letter
    mov [di], al
    inc di
    jmp .title_letter
.title_end:
    mov byte [di], 0
    pop es
    dec si
    jmp .skip
.number:
    sub al, '0'
    cmp al, [voice]
    jne .skip
    call instrument_word
    call read_notes
    jc .done
    dec si                  ; the end of the line once more
    cmp si, [text_size]
    jb .skip
    clc
.done:
    ret

after_word:                 ; SI = the first letter of the next word
    call letter
    cmp al, ' '
    ja after_word
.blank:
    call letter
    cmp al, ' '
    je .blank
    cmp al, 9
    je .blank
    dec si
    ret

mistake:                    ; "Line 12 is wrong"
    mov di, line_error_number
    mov ax, [line_number]
    mov bx, 10
    xor cx, cx
.digit:
    xor dx, dx
    div bx
    push dx
    inc cx
    test ax, ax
    jnz .digit
.show:
    pop ax
    add al, '0'
    stosb
    loop .show
    mov byte [di], 0
    stc
    ret

number:                     ; AX = number at SI, 0 when there is none
    push bx
    push dx
    xor bx, bx
.next:
    call letter
    cmp al, '0'
    jb .end
    cmp al, '9'
    ja .end
    sub al, '0'
    push ax
    mov ax, 10
    mul bx
    mov bx, ax
    pop ax
    xor ah, ah
    add bx, ax
    jmp .next
.end:
    test al, al
    jz .file_end
    dec si
.file_end:
    mov ax, bx
    pop dx
    pop bx
    ret

instrument_word:            ; when the line begins with the name of an instrument
.blank:
    call letter
    cmp al, ' '
    je .blank
    cmp al, 9
    je .blank
    test al, al
    jz .back
    dec si
.back:
    mov bx, instrument_names
    xor dl, dl
.name:
    push si
    mov cx, 7
.compare:
    call letter
    cmp al, [bx]
    jne .differs
    inc bx
    loop .compare
.differs:
    cmp al, ' '
    ja .other
    cmp byte [bx], 0
    jne .other
    pop bx                  ; its place is behind the name now
    dec si
    mov al, dl
    jmp instrument
.other:
    pop si
    inc dl
    mov bl, dl
    xor bh, bh
    shl bx, 1
    shl bx, 1
    shl bx, 1
    add bx, instrument_names
    cmp dl, DRUMS
    jbe .name
    ret

instrument:                 ; AL for this voice
    cmp al, DRUMS
    jne .melody
    mov byte [drums], 1
    mov byte [drum_voice], 1
    push si
    mov si, drum_writes
.write:
    lodsw
    test ax, ax
    jz .written
    call synth
    jmp .write
.written:
    pop si
    ret
.melody:
    mov byte [drum_voice], 0
    push si
    mov ah, 11
    mul ah
    add ax, instruments
    mov si, ax
    mov bl, [voice]
    xor bh, bh
    dec bx
    cmp byte [drums], 0     ; the drums have taken the last three
    je .free
    cmp bl, 6
    jae .done
.free:
    mov cl, [operators+bx]
    mov dl, 20h
.pair:                      ; two values each for 20h, 40h, 60h, 80h and E0h
    lodsw
    push ax
    mov ah, al
    mov al, dl
    add al, cl
    call synth
    pop ax
    mov al, dl
    add al, cl
    add al, 3
    cmp dl, 40h
    jne .value
    mov [loudness+bx], ah
.value:
    call synth
    cmp dl, 0E0h
    je .last
    add dl, 20h
    cmp dl, 0A0h
    jne .pair
    mov dl, 0E0h
    jmp .pair
.last:
    lodsb
    mov ah, al
    mov al, 0C0h
    add al, bl
    call synth
.done:
    pop si
    ret

read_notes:                 ; to the end of the line
    call letter
    cmp al, 10
    je .end
    test al, al
    jz .file_end
    cmp al, ' '
    jbe read_notes
    cmp al, '|'
    je read_notes
    cmp al, ';'
    je .comment
    cmp al, '>'
    je .up
    cmp al, '<'
    je .down
    cmp al, '&'
    je .longer
    cmp al, 'O'
    je .octave
    cmp al, 'L'
    je .length
    cmp al, 'V'
    je .volume
    cmp al, 'R'
    je .rest
    cmp al, 'A'
    jb mistake
    cmp al, 'G'
    ja mistake
    mov bx, semitones-'A'
    xlat
    mov dl, al
    call letter
    cmp al, '+'
    je .sharp
    cmp al, '#'
    je .sharp
    cmp al, '-'
    je .flat
    test al, al
    jz .plain
    dec si
    jmp .plain
.sharp:
    inc dl
    jmp .plain
.flat:
    dec dl
.plain:
    mov al, 12
    mul byte [octave]
    add al, dl
    cmp al, 96
    jae mistake
    jmp .note
.rest:
    mov al, 0F0h
.note:
    call put
    call duration
    jc mistake
    push word [note_end]
    pop word [last_note]
    push ax
    call put
    pop ax
    mov al, ah
    call put
    jmp read_notes
.longer:
    mov bx, [last_note]
    test bx, bx
    jz mistake
    call duration
    jc mistake
    add [bx], ax
    jmp read_notes
.up:
    inc byte [octave]
    jmp .check
.down:
    dec byte [octave]
    jmp .check
.octave:
    call number
    mov [octave], al
.check:
    cmp byte [octave], 7
    ja mistake
    jmp read_notes
.length:
    call duration
    jc mistake
    mov [length], ax
    jmp read_notes
.volume:
    call number
    cmp ax, 15
    ja mistake
    or al, 0E0h
    call put
    jmp read_notes
.comment:
    call letter
    test al, al
    jz .file_end
    cmp al, 10
    jne .comment
.end:
    clc
    ret
.file_end:
    inc si                  ; as if there were one more line end
    clc
    ret

duration:                   ; AX = units of a length like 4 or 8. or nothing. Carry when there is no such one.
    push bx
    push dx
    call number
    mov bx, ax
    mov ax, [length]
    test bx, bx
    jz .dots
    mov ax, UNITS
    xor dx, dx
    div bx
    test dx, dx
    jnz .bad
    test ax, ax
    jz .bad
.dots:
    mov dx, ax
.dot:
    push ax
    call letter
    cmp al, '.'
    jne .end
    pop ax
    shr dx, 1
    add ax, dx
    jmp .dot
.end:
    test al, al
    jz .file_end
    dec si
.file_end:
    pop ax
    clc
    jmp .done
.bad:
    stc
.done:
    pop dx
    pop bx
    ret

step_notes:                 ; one unit
    mov bx, voices
    xor cx, cx              ; CL = voice, CH = how many still have notes
.voice:
    cmp word [bx+VOICE.next], 0
    je .skip
    inc ch
    cmp word [bx+VOICE.left], 0
    je next_note
.count:
    dec word [bx+VOICE.left]
    mov al, [bx+VOICE.held]
    test al, al
    jz .skip
    mov dl, [bx+VOICE.gap]
    xor dh, dh
    cmp [bx+VOICE.left], dx
    ja .skip
    mov byte [bx+VOICE.held], 0
    mov ah, al
    mov al, 0B0h
    add al, cl
    call synth
.skip:
    add bx, VOICE_size
    inc cx
    cmp cl, VOICES
    jb .voice
    test ch, ch
    jnz .done
    mov byte [playing], 0
.done:
    ret

next_note:
    mov si, [bx+VOICE.next]
.next:
    lodsb
    cmp al, 0FFh
    je .end
    cmp al, 0F0h
    je .rest
    ja .end
    cmp al, 0E0h
    jae .volume
    call sound
.rest:
    lodsw
    mov [bx+VOICE.left], ax
    mov [bx+VOICE.next], si
    mov byte [bx+VOICE.gap], 1
    cmp ax, 12
    jb step_notes.count
    mov byte [bx+VOICE.gap], 2
    jmp step_notes.count
.end:
    mov word [bx+VOICE.next], 0
    jmp step_notes.skip
.volume:                    ; 0 to 15, 1.5 dB each
    and al, 15
    mov ah, 15
    sub ah, al
    shl ah, 1
    push bx
    mov bl, cl
    xor bh, bh
    mov al, [loudness+bx]
    mov dl, al
    and al, 3Fh
    add al, ah
    cmp al, 3Fh
    jbe .fits
    mov al, 3Fh
.fits:
    and dl, 0C0h
    or al, dl
    mov ah, al
    mov al, [operators+bx]
    add al, 43h
    pop bx
    call synth
    jmp .next

sound:                      ; note AL on voice CL. BX = voice
    cmp byte [drums], 0
    je .melody
    cmp cl, 6
    jb .melody
    push bx
.octave:
    sub al, 12
    jnc .octave
    add al, 12
    mov bx, drum_bits
    xlat
    mov ah, 20h
    push ax
    mov al, 0BDh
    call synth              ; release it, then hit it again
    pop ax
    or ah, al
    mov al, 0BDh
    call synth
    pop bx
    ret
.melody:
    xor ah, ah
    mov dl, 12
    div dl                  ; AL = octave, AH = tone
    push bx
    mov dl, al
    shl dl, 1
    shl dl, 1               ; the block
    mov bl, ah
    xor bh, bh
    shl bx, 1
    mov ax, [pitches+bx]
    pop bx
    or dl, ah
    mov ah, al
    mov al, 0A0h
    add al, cl
    call synth
    mov [bx+VOICE.held], dl
    or byte [bx+VOICE.held], 80h    ; so that it is never 0; the chip ignores it
    mov ah, dl
    or ah, 20h
    mov al, 0B0h
    add al, cl
    jmp synth

; ---- WAV ----

play_recording:
    mov bx, [file]
    mov cx, 12
    mov dx, header
    mov ah, 3Fh
    int 21h
    mov si, header+8
    cmp word [si], 'WA'
    jne .bad
.chunk:
    mov bx, [file]
    mov cx, 8
    mov dx, header
    mov ah, 3Fh
    int 21h
    cmp ax, 8
    jne .bad
    cmp word [header], 'fm'
    je .format
    cmp word [header], 'da'
    je .data
    mov dx, [header+4]      ; something else
    mov cx, [header+6]
    mov ax, 4201h
    int 21h
    jmp .chunk
.bad:
    call close
    mov si, msg_wave
    stc
    ret
.format:
    mov cx, [header+4]
    cmp cx, 40
    ja .bad
    mov dx, header
    mov ah, 3Fh
    int 21h
    cmp word [header], 1
    jne .bad
    cmp word [header+2], 1
    jne .bad
    cmp word [header+14], 8
    jne .bad
    mov ax, [header+4]
    cmp ax, 4000
    jb .bad
    cmp ax, 23000
    ja .bad
    cmp word [header+6], 0
    jne .bad
    mov cx, ax
    mov ax, 1000000 & 0FFFFh
    mov dx, 1000000 >> 16
    div cx
    neg al
    mov [time_constant], al
    jmp .chunk
.data:
    cmp byte [time_constant], 0
    je .bad
    mov ax, [header+4]
    mov [data_left], ax
    mov ax, [header+6]
    mov [data_left+2], ax
    call reset_dsp
    jc .bad
    xor di, di
    call fill
    mov di, HALF
    call fill
    mov byte [filled], 1    ; the half that was filled last
    mov byte [silent_halves], 0
    mov al, 5               ; DMA channel 1
    out 0Ah, al
    xor al, al
    out 0Ch, al
    mov al, 59h             ; to the card, again and again
    out 0Bh, al
    mov ax, [sample_seg]
    mov cl, 4
    rol ax, cl
    mov ch, al
    and al, 0F0h
    out 2, al
    mov al, ah
    out 2, al
    mov al, ch
    and al, 0Fh
    out 83h, al
    mov ax, HALF*2-1
    out 3, al
    mov al, ah
    out 3, al
    mov al, 1
    out 0Ah, al
    mov al, 0D1h            ; the loudspeaker on
    call dsp
    mov al, 40h
    call dsp
    mov al, [time_constant]
    call dsp
    mov al, 48h
    call dsp
    mov al, (HALF-1) & 0FFh
    call dsp
    mov al, (HALF-1) >> 8
    call dsp
    mov al, 1Ch
    call dsp
    call note_time
    mov byte [playing], 2
    clc
    ret

dsp:                        ; AL to the processor of the card
    push dx
    push ax
    mov dx, DSP+0Ch
.wait:
    in al, dx
    test al, al
    js .wait
    pop ax
    out dx, al
    pop dx
    ret

reset_dsp:                  ; Carry when it does not answer
    mov dx, DSP+6
    mov al, 1
    out dx, al
    mov cx, 20
.wait:
    in al, dx
    loop .wait
    xor al, al
    out dx, al
    mov cx, 200
    mov dl, 2Eh
.answer:
    in al, dx
    test al, al
    js .there
    loop .answer
    stc
    ret
.there:
    mov dl, 2Ah
    in al, dx
    clc
    ret

fill:                       ; half a buffer at DI
    push es
    mov es, [sample_seg]
    mov cx, HALF
    push di
    mov al, 80h
    rep stosb
    pop dx
    pop es
    mov cx, HALF
    cmp word [data_left+2], 0
    jne .read
    cmp cx, [data_left]
    jbe .read
    mov cx, [data_left]
.read:
    sub [data_left], cx
    sbb word [data_left+2], 0
    mov bx, [file]
    push ds
    mov ds, [sample_seg]
    mov ah, 3Fh
    int 21h
    pop ds
    jc .none
    test ax, ax
    jnz .done
.none:
    inc byte [silent_halves]
.done:
    ret

work:                       ; gives the next part of a recording to the card. Call it often.
    cmp byte [playing], 2
    jne .check
    xor al, al
    out 0Ch, al
    in al, 3
    mov ah, al
    in al, 3
    xchg al, ah             ; how much is left
    mov dl, 0
    cmp ax, HALF
    jae .half
    inc dx
.half:                      ; DL = the half that is being played
    cmp dl, [filled]
    jne .done
    cmp byte [silent_halves], 2
    jae stop
    xor byte [filled], 1
    xor di, di
    cmp byte [filled], 0
    je fill
    mov di, HALF
    jmp fill
.check:                     ; a tune that has ended still holds the timer
    cmp byte [playing], 0
    jne .done
    cmp word [old_timer+2], 0
    jne stop
.done:
    ret

; ---- In DOS: what Vikna would do ----

%ifndef WINDOW
VK_PAPER    equ 07h
VK_INK      equ 70h

vk_desk:
    push ax
    push bx
    push cx
    push dx
    mov ax, 600h
    mov bh, 7
    xor cx, cx
    mov dx, 184Fh
    int 10h
    mov dx, 1900h           ; the cursor out of sight
    call goto
    pop dx
    pop cx
    pop bx
    pop ax
vk_zone:
    ret

goto:                       ; the cursor to DX
    push ax
    push bx
    mov ah, 2
    xor bh, bh
    int 10h
    pop bx
    pop ax
    ret

vk_window:
    push dx
    mov al, 0Fh
    add dl, 2
    call vk_print
    pop dx
    ret

vk_button:
    mov al, VK_INK
vk_print:                   ; SI at DX in the colour AL. DL = behind it
    push bx
    push cx
    push si
    mov bl, al
    xor bh, bh
.next:
    lodsb
    test al, al
    jz .done
    call goto
    mov ah, 9
    mov cx, 1
    int 10h
    inc dx
    jmp .next
.done:
    push dx
    mov dx, 1900h
    call goto
    pop dx
    pop si
    pop cx
    pop bx
    ret

vk_event:                   ; a key, or carry after CX ticks
    push dx
    push cx
    xor ah, ah
    int 1Ah
    pop cx
    add cx, dx
.look:
    mov ah, 1
    int 16h
    jnz .key
    hlt
    push cx
    xor ah, ah
    int 1Ah
    pop cx
    sub dx, cx
    js .look
    pop dx
    stc
    ret
.key:
    xor ah, ah
    int 16h
    test al, al
    jnz .letter
    mov al, ah
    mov ah, 1
    jmp .done
.letter:
    xor ah, ah
.done:
    pop dx
    clc
    ret
%endif

; ---- Data ----

endings     db "TUNIMFWLFWAV"
any_file    db "*.*", 0
operators   db 0, 1, 2, 8, 9, 10, 16, 17, 18
semitones   db 9, 11, 0, 2, 4, 5, 7
pitches     dw 345, 365, 387, 410, 435, 460, 488, 517, 547, 580, 614, 651
drum_bits   db 10h, 10h, 8, 8, 4, 2, 2, 1, 1, 1, 1, 1

instrument_names:
    db "PIANO", 0, 0, 0
    db "ORGAN", 0, 0, 0
    db "FLUTE", 0, 0, 0
    db "STRING", 0, 0
    db "BRASS", 0, 0, 0
    db "GUITAR", 0, 0
    db "BASS", 0, 0, 0, 0
    db "BELL", 0, 0, 0, 0
    db "SQUARE", 0, 0
    db "DRUMS", 0, 0, 0
; for 20h, 40h, 60h, 80h and E0h: modulator, sounding operator; then C0h
instruments:
    db 21h,21h, 96h,00h, 0F2h,0F2h, 54h,56h, 0,0, 8         ; piano
    db 22h,21h, 1Ch,02h, 0F0h,0F0h, 07h,08h, 0,0, 7         ; organ
    db 0A1h,61h, 24h,02h, 72h,82h, 17h,18h, 0,0, 4          ; flute
    db 0B1h,61h, 1Eh,00h, 52h,53h, 25h,17h, 0,0, 0Ch        ; string
    db 21h,21h, 16h,00h, 74h,82h, 17h,18h, 0,0, 0Eh         ; brass
    db 11h,11h, 8Ch,00h, 0F3h,0F3h, 73h,75h, 1,0, 0Ah       ; guitar
    db 01h,01h, 10h,00h, 0F3h,0F2h, 53h,68h, 0,0, 0Ah       ; bass
    db 07h,12h, 4Fh,00h, 0F2h,0F2h, 60h,72h, 0,0, 0         ; bell
    db 22h,21h, 18h,04h, 0F0h,0F0h, 09h,09h, 0,0, 0         ; square
drum_writes:                ; register, value
    db 30h,01h, 50h,0Bh, 70h,0A8h, 90h,4Ch, 33h,01h, 53h,00h, 73h,0D6h, 93h,4Fh, 0C6h,00h
    db 31h,01h, 51h,08h, 71h,0F7h, 91h,0B7h, 34h,01h, 54h,00h, 74h,0F7h, 94h,0B7h, 0C7h,01h
    db 32h,05h, 52h,02h, 72h,0F6h, 92h,0B6h, 35h,01h, 55h,06h, 75h,0C6h, 95h,0A6h, 0C8h,01h
    db 0A6h,57h, 0B6h,09h, 0A7h,03h, 0B7h,0Ah, 0A8h,57h, 0B8h,09h, 0BDh,20h, 0,0

message     dw 0
divisor     dw 0
line_error  db "There is a mistake in line "
line_error_number db "      ", 0
text_title  db "Player - Sound Blinchyk", 0
kind_music  db "music", 0
kind_sound  db "recording", 0
%ifdef WINDOW
button_play db " Play ", 0
button_stop db " Stop ", 0
button_exit db " Exit ", 0
%else
button_play db " Enter: play ", 0
button_stop db " Space: stop ", 0
button_exit db " Esc: exit ", 0
%endif
msg_help    db "Choose something to play.", 0
msg_nothing db "No .TUN, .IMF or .WAV files in this directory.", 0
msg_no_card db "There is no sound card in this computer.", 0
msg_memory  db "Not enough memory.", 0
msg_kind    db "PLAY knows .TUN, .IMF, .WLF and .WAV files.", 0
msg_file    db "Cannot read the file.", 0
msg_wave    db "Only mono, 8 bits, 4000 to 23000 Hz, please.", 0

section .bss align=2
bss_start:
text_seg    resw 1
sample_seg  resw 1
names       resw 1
chosen      resw 1
first       resw 1
shown_seconds resw 1
began       resw 1
old_timer   resw 2
passed      resw 1
routine     resw 1
file        resw 1
text_size   resw 1
next_write  resw 1
end_writes  resw 1
delay       resw 1
tempo       resw 1
note_end    resw 1
last_note   resw 1
length      resw 1
line_number resw 1
data_left   resw 2
playing     resb 1          ; 1 music, 2 a recording
shown       resb 1
file_kind   resb 1
drums       resb 1
drum_voice  resb 1
voice       resb 1
octave      resb 1
volume      resb 1
time_constant resb 1
filled      resb 1
silent_halves resb 1
loudness    resb VOICES
voices      resb VOICE_size*VOICES
header      resb 40
title       resb 40
line        resb 60
path        resb 80
found       resb 44
name_list   resb NAME*(MOST+1)
notes       resb NOTES+2
            resb 512
stack_top:
