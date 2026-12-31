; What every game of ours needs: the start, gamepads, text, a title, scores, music.
; A game includes this file and has:
;   title_texts   texts of the title screen, see DRAW_TEXTS
;   palettes      32 colours
;   game_start    draws its field; the screen is off
;   game_frame    called 60 times a second; carry set when the game is over, with the text of the end in A, X
;   song_melody, song_bass

.include "hardware.inc"

.segment "HEADER"
    .byte "NES", $1A, 2, 1, $02, 0
    .res 8, 0

.segment "ZEROPAGE"
drawn:      .res 1      ; the game sets it to 1 when a picture is ready, and it becomes 0 when it is on the screen
players:    .res 1      ; 1 or 2
random:     .res 2
queue_end:  .res 1
from:       .res 2      ; a pointer for the library
temp:       .res 8      ; for the game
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
