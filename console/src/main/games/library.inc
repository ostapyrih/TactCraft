; What every game of ours needs: the start, gamepads, text, a title, scores, music.
; A game includes this file and has:
;   title_texts   texts of the title screen, see DRAW_TEXTS
;   palettes      32 colours
;   game_start    draws its field; the screen is off
;   game_frame    called 60 times a second; carry set when the game is over, with the text of the end in A, X
;   song_melody, song_bass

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

.segment "HEADER"
    .byte "NES", $1A, 2, 1, $02, 0
    .res 8, 0

.segment "ZEROPAGE"
frame:      .res 1
drawn:      .res 1      ; the game sets it to 1 when a picture is ready, and it becomes 0 when it is on the screen
pads:       .res 2      ; what is down, for both gamepads
presses:    .res 2      ; what has just gone down
players:    .res 1      ; 1 or 2
random:     .res 2
queue_end:  .res 1
from:       .res 2      ; a pointer for the library
temp:       .res 8      ; for the game
music_on:   .res 1
melody_at:  .res 2
bass_at:    .res 2
melody_left: .res 1
bass_left:  .res 1
melody_loud: .res 1
paused:     .res 1

.segment "BSS"
queue:      .res 128    ; for the screen: address (high, low), length, bytes; ends with 0
scores:     .res 10     ; five digits for each player

.segment "BATTERY"
battery_mark: .res 4
best:       .res 5

.segment "VECTORS"
    .word picture_over, start, nothing

.segment "RODATA"
mark:       .byte "TACT"

.segment "CODE"
nothing:
    rti

start:
    sei
    cld
    ldx #$40
    stx $4017
    ldx #$FF
    txs
    inx
    stx PPU_CTRL
    stx PPU_MASK
    stx $4010
    bit PPU_STATUS
:   bit PPU_STATUS      ; the picture chip needs two pictures to wake up
    bpl :-
    txa
:   sta $00, x
    sta $0300, x
    sta $0400, x
    sta $0500, x
    sta $0600, x
    sta $0700, x
    inx
    bne :-
    jsr hide_sprites
:   bit PPU_STATUS
    bpl :-
    lda #$0F
    sta $4015
    lda #$5A
    sta random
    lda #1
    sta players

    ldx #3              ; a new battery has no records yet
:   lda battery_mark, x
    cmp mark, x
    bne @new
    dex
    bpl :-
    bmi title
@new:
    ldx #3
:   lda mark, x
    sta battery_mark, x
    dex
    bpl :-
    lda #0
    ldx #4
:   sta best, x
    dex
    bpl :-

title:
    jsr screen_off
    jsr hide_sprites
    lda #<palettes
    ldx #>palettes
    jsr set_palettes
    lda #<title_texts
    ldx #>title_texts
    jsr draw_texts
    lda #<title_menu
    ldx #>title_menu
    jsr draw_texts
    lda #$22            ; BEST
    ldx #$F2
    jsr set_address
    ldx #0
:   lda best, x
    ora #'0'
    sta PPU_DATA
    inx
    cpx #5
    bne :-
    jsr screen_on
    jsr start_music
@wait:
    jsr show
    inc random          ; when the player starts is what makes games differ
    lda presses
    and #PAD_UP | PAD_DOWN | PAD_SELECT
    beq :+
    lda players
    eor #3
    sta players
    lda #SOUND_CLICK
    jsr sound
:   ldx #' '
    ldy #' '
    lda players
    lsr
    bcc :+
    ldx #'>'
    bne :++
:   ldy #'>'
:   stx temp
    sty temp + 1
    lda #$22
    ldx #$2A
    ldy temp
    jsr put_tile
    lda #$22
    ldx #$6A
    ldy temp + 1
    jsr put_tile
    lda presses
    and #PAD_START
    beq @wait

    lda random
    ora #1
    sta random
    ldx #9
    lda #0
:   sta scores, x
    dex
    bpl :-
    sta paused
    jsr stop_music
    jsr screen_off
    jsr game_start
    jsr screen_on
play:
    jsr show
    lda presses
    ora presses + 1
    and #PAD_START
    beq :+
    lda paused
    eor #1
    sta paused
    lda #SOUND_CLICK
    jsr sound
:   lda paused
    bne play
    jsr game_frame
    bcc play

    sta from
    stx from + 1
    jsr queue_text
    jsr keep_best
    lda #90             ; so that nobody misses it by still pressing something
    sta temp
:   jsr show
    dec temp
    bne :-
:   jsr show
    lda presses
    ora presses + 1
    and #PAD_START | PAD_A
    beq :-
    jmp title

.segment "RODATA"
title_menu:
    .byte $22, $2C, "1 PLAYER", 0
    .byte $22, $6C, "2 PLAYERS", 0
    .byte $22, $E8, "BEST", 0
    .byte $23, $49, "PRESS START", 0
    .byte 0

.segment "CODE"

; ---- The screen ----

; Waits until the prepared picture is on the screen, then reads the gamepads.
show:
    lda #1
    sta drawn
:   lda drawn
    bne :-
    jsr read_pads
    ; and a new random number
    lsr random + 1
    ror random
    bcc :+
    lda random + 1
    eor #$B4
    sta random + 1
:   lda random
    rts

picture_over:
    pha
    txa
    pha
    tya
    pha
    inc frame
    lda drawn
    beq @sound
    lda #0
    sta $2003
    lda #>SPRITES
    sta $4014
    ldx #0
@entry:
    lda queue, x
    beq @end
    sta PPU_ADDR
    lda queue + 1, x
    sta PPU_ADDR
    ldy queue + 2, x
:   lda queue + 3, x
    sta PPU_DATA
    inx
    dey
    bne :-
    inx
    inx
    inx
    bne @entry
@end:
    sta queue
    sta queue_end
    sta PPU_SCROLL
    sta PPU_SCROLL
    lda #$88
    sta PPU_CTRL
    lda #0
    sta drawn
@sound:
    lda music_on
    beq :+
    jsr music
:   pla
    tay
    pla
    tax
    pla
    rti

screen_off:
    lda PPU_STATUS
    lda #0
    sta PPU_CTRL
    sta PPU_MASK
    sta queue
    sta queue_end
    lda #$20            ; clears it, too
    ldx #0
    jsr set_address
    txa
    ldy #4
:   sta PPU_DATA
    inx
    bne :-
    dey
    bne :-
    rts

screen_on:
    bit PPU_STATUS
:   bit PPU_STATUS
    bpl :-
    lda #0
    sta PPU_SCROLL
    sta PPU_SCROLL
    lda #$88
    sta PPU_CTRL
    lda #$1E
    sta PPU_MASK
    rts

; A, X: high and low
set_address:
    sta PPU_ADDR
    stx PPU_ADDR
    rts

; Only while the screen is off. A, X: 32 colours
set_palettes:
    sta from
    stx from + 1
    lda #$3F
    ldx #0
    jsr set_address
    ldy #0
:   lda (from), y
    sta PPU_DATA
    iny
    cpy #32
    bne :-
    rts

; Only while the screen is off. A, X: texts, each one address (high, low), letters, 0. After the last another 0.
draw_texts:
    sta from
    stx from + 1
    ldy #0
@text:
    lda (from), y
    beq @done
    sta PPU_ADDR
    iny
    lda (from), y
    sta PPU_ADDR
    iny
:   lda (from), y
    iny
    cmp #0
    beq @text
    sta PPU_DATA
    bne :-
@done:
    rts

; One tile with the next picture. A, X: address, Y: tile. Keeps nothing.
put_tile:
    pha
    txa
    ldx queue_end
    sta queue + 1, x
    pla
    sta queue, x
    lda #1
    sta queue + 2, x
    tya
    sta queue + 3, x
    inx
    inx
    inx
    inx
    lda #0
    sta queue, x
    stx queue_end
    rts

; A text with the next picture: as for draw_texts, but only one, up to 32 letters. In "from".
queue_text:
    ldx queue_end
    ldy #0
    lda (from), y
    sta queue, x
    iny
    lda (from), y
    sta queue + 1, x
    iny
    stx queue_end
:   lda (from), y
    beq :+
    sta queue + 3, x
    inx
    iny
    bne :-
:   sta queue + 3, x
    dey
    dey
    tya
    ldy queue_end
    sta queue + 2, y
    inx
    inx
    inx
    stx queue_end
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

; ---- Scores ----

; A: points, X: player 0 or 1. Keeps Y.
add_points:
    cpx #0
    beq :+
    ldx #5
:   stx from
    sta from + 1
    tya
    pha
@one:
    lda from
    clc
    adc #4
    tax
    ldy #5
@digit:
    inc scores, x
    lda scores, x
    cmp #10
    bcc @next
    lda #0
    sta scores, x
    dex
    dey
    bne @digit
@next:
    dec from + 1
    bne @one
    pla
    tay
    rts

; Shows it with the next picture. A, X: address, Y: 0, or 5 for the second player
show_score:
    pha
    txa
    ldx queue_end
    sta queue + 1, x
    pla
    sta queue, x
    lda #5
    sta queue + 2, x
    sta from
:   lda scores, y
    ora #'0'
    sta queue + 3, x
    iny
    inx
    dec from
    bne :-
    inx
    inx
    inx
    lda #0
    sta queue, x
    stx queue_end
    rts

; The better of both scores becomes the record, if it is one.
keep_best:
    ldy #0
@player:
    tya
    tax
    sta from
    ldy #0
@compare:
    lda scores, x
    cmp best, y
    bcc @no
    bne @yes
    inx
    iny
    cpy #5
    bne @compare
    beq @no
@yes:
    ldx from
    ldy #0
:   lda scores, x
    sta best, y
    inx
    iny
    cpy #5
    bne :-
@no:
    ldy from
    bne :+
    ldy #5
    bne @player
:   rts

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
    tax
    lda effects, x
    beq @noise
    sta $4004
    lda effects + 1, x
    sta $4005
    lda effects + 2, x
    sta $4006
    lda effects + 3, x
    sta $4007
    rts
@noise:
    lda effects + 1, x
    sta $400C
    lda effects + 2, x
    sta $400E
    lda effects + 3, x
    sta $400F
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
