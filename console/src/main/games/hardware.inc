; The console itself: addresses, gamepads, sounds and music. LIBRARY.INC includes this, so a game need not.
; Who uses it alone counts "frame" and calls "music" 60 times a second while "music_on" is not 0.

PPU_CTRL = $2000
PPU_MASK = $2001
PPU_STATUS = $2002
PPU_SCROLL = $2005
PPU_ADDR = $2006
PPU_DATA = $2007
SPRITES = $0200

PAD_A = 1
PAD_B = 2
PAD_SELECT = 4
PAD_START = 8
PAD_UP = 16
PAD_DOWN = 32
PAD_LEFT = 64
PAD_RIGHT = 128

.segment "ZEROPAGE"
frame:      .res 1
pads:       .res 2      ; what is down, for both gamepads
presses:    .res 2      ; what has just gone down
music_on:   .res 1
melody_at:  .res 2
bass_at:    .res 2
melody_left: .res 1
bass_left:  .res 1
melody_loud: .res 1
sound_from: .res 2

.segment "CODE"
; A, X: high and low
set_address:
    sta PPU_ADDR
    stx PPU_ADDR
    rts

hide_sprites:
    lda #$F8
    ldx #0
:   sta SPRITES, x
    inx
    bne :-
    rts

; ---- Gamepads ----

read_pads:
    lda pads
    sta presses
    lda pads + 1
    sta presses + 1
    lda #1
    sta $4016
    lda #0
    sta $4016
    ldx #8
:   lda $4016
    lsr
    ror pads
    lda $4017
    lsr
    ror pads + 1
    dex
    bne :-
    ldx #1
:   lda presses, x
    eor #$FF
    and pads, x
    sta presses, x
    dex
    bpl :-
    rts

; ---- Sound ----

; Effects are what four registers of the second rectangle do by themselves, or of the noise when the first is 0:
; loudness, how the note slides, how low it is (low byte), and the same (high byte) with the length.

SOUND_CLICK = 0
SOUND_BOUNCE = 4
SOUND_EAT = 8
SOUND_BREAK = 12
SOUND_LOSE = 16
SOUND_WIN = 20
SOUND_CRASH = 24

.segment "RODATA"
effects:
    .byte $83, $08, $D0, $30
    .byte $83, $08, $7C, $29
    .byte $84, $A3, $50, $29
    .byte $44, $08, $A9, $30
    .byte $88, $C2, $F0, $48
    .byte $86, $AA, $C0, $49
    .byte 0, $08, $0B, 9 << 3

.segment "CODE"
; A: one of the above. Keeps Y.
sound:
    clc
    adc #<effects
    ldx #>effects
    bcc sound_at
    inx
; A, X: address of four such numbers, low and high. TUNES makes them: song_effects, + 4 for the next one. Keeps Y.
sound_at:
    sta sound_from
    stx sound_from + 1
    tya
    pha
    ldy #0
    lda (sound_from), y
    beq @noise
    sta $4004
    iny
    lda (sound_from), y
    sta $4005
    iny
    lda (sound_from), y
    sta $4006
    iny
    lda (sound_from), y
    sta $4007
    jmp @done
@noise:
    iny
    lda (sound_from), y
    sta $400C
    iny
    lda (sound_from), y
    sta $400E
    iny
    lda (sound_from), y
    sta $400F
@done:
    pla
    tay
    rts

start_music:
    lda #<song_melody
    sta melody_at
    lda #>song_melody
    sta melody_at + 1
    lda #<song_bass
    sta bass_at
    lda #>song_bass
    sta bass_at + 1
    lda #1
    sta melody_left
    sta bass_left
    sta music_on
    rts

stop_music:
    lda #0
    sta music_on
    lda #$30
    sta $4000
    lda #$80
    sta $4008
    rts

; A song is notes: how high, how long (in 1/60 s). 0 is a rest, $FF starts again. 1 is the lowest A.
music:
    dec melody_left
    bne @fade
@melody:
    ldy #0
    lda (melody_at), y
    cmp #$FF
    bne :+
    lda #<song_melody
    sta melody_at
    lda #>song_melody
    sta melody_at + 1
    bne @melody
:   tax
    iny
    lda (melody_at), y
    sta melody_left
    lda #0
    sta melody_loud
    dex
    bmi :+
    lda notes_low, x
    sta $4002
    lda #8
    sta $4001
    sta melody_loud
    lda notes_high, x
    ora #$F8
    sta $4003
:   clc
    lda melody_at
    adc #2
    sta melody_at
    bcc @fade
    inc melody_at + 1
@fade:
    lda melody_loud
    beq :+
    lda frame
    and #7
    bne :+
    dec melody_loud
:   lda melody_loud
    ora #$70
    sta $4000

    dec bass_left
    bne @done
@bass:
    ldy #0
    lda (bass_at), y
    cmp #$FF
    bne :+
    lda #<song_bass
    sta bass_at
    lda #>song_bass
    sta bass_at + 1
    bne @bass
:   tax
    iny
    lda (bass_at), y
    sta bass_left
    lda #$80
    sta $4008
    dex
    bmi :+
    lda #$C0
    sta $4008
    lda notes_low, x
    sta $400A
    lda notes_high, x
    ora #$F8
    sta $400B
:   clc
    lda bass_at
    adc #2
    sta bass_at
    bcc @done
    inc bass_at + 1
@done:
    rts

.segment "RODATA"
; 55 Hz and up, 48 half tones
notes_low:
    .lobytes $7F0, $77E, $712, $6AE, $64E, $5F3, $59F, $54D, $501, $4B9, $475, $435
    .lobytes $3F8, $3BF, $389, $357, $327, $2F9, $2CF, $2A6, $280, $25C, $23A, $21A
    .lobytes $1FC, $1DF, $1C4, $1AB, $193, $17C, $167, $152, $13F, $12D, $11C, $10C
    .lobytes $0FD, $0EF, $0E1, $0D5, $0C9, $0BD, $0B3, $0A9, $09F, $096, $08E, $086
notes_high:
    .hibytes $7F0, $77E, $712, $6AE, $64E, $5F3, $59F, $54D, $501, $4B9, $475, $435
    .hibytes $3F8, $3BF, $389, $357, $327, $2F9, $2CF, $2A6, $280, $25C, $23A, $21A
    .hibytes $1FC, $1DF, $1C4, $1AB, $193, $17C, $167, $152, $13F, $12D, $11C, $10C
    .hibytes $0FD, $0EF, $0E1, $0D5, $0C9, $0BD, $0B3, $0A9, $09F, $096, $08E, $086
A1 = 1
B1 = 3
C2 = 4
D2 = 6
E2 = 8
F2 = 9
G2 = 11
A2 = 13
B2 = 15
C3 = 16
D3 = 18
E3 = 20
F3 = 21
G3 = 23
A3 = 25
B3 = 27
C4 = 28
D4 = 30
E4 = 32
F4 = 33
G4 = 35
A4 = 37
B4 = 39
C5 = 40
D5 = 42
E5 = 44
F5 = 45
G5 = 47
END = $FF

.segment "CODE"
