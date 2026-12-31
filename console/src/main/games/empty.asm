; A game to begin with: a smile that walks where the first gamepad says. Copy it and make your own.
.include "library.inc"

SMILE = 1               ; the number of its picture in the file with pictures

.segment "ZEROPAGE"
x_at:       .res 1
y_at:       .res 1

.segment "RODATA"
; Texts: row and column as an address (two bytes), letters, 0. After the last another 0.
; The address is $2000 + row * 32 + column.
title_texts:
    .byte $20, $CC, "MY GAME", 0
    .byte 0
; Colours: four times four for the background, then four times four for what moves
palettes:
    .byte $0F, $2A, $27, $30, $0F, $2A, $27, $30, $0F, $2A, $27, $30, $0F, $2A, $27, $30
    .byte $0F, $2A, $27, $30, $0F, $2A, $27, $30, $0F, $2A, $27, $30, $0F, $2A, $27, $30
field_texts:
    .byte $20, $64, "B ENDS THE GAME", 0
    .byte 0
text_over:  .byte $21, $CB, "GAME OVER", 0

; Notes and how long they are, in sixtieths of a second
song_melody: .byte C4, 24, E4, 24, G4, 24, E4, 24, END
song_bass:  .byte C3, 48, G2, 48, END

.segment "CODE"
; Called once when a game begins, while the screen is off
game_start:
    lda #<field_texts
    ldx #>field_texts
    jsr draw_texts
    lda #124
    sta x_at
    lda #112
    sta y_at
    rts

; Called sixty times a second. Carry clear: the game goes on.
game_frame:
    lda pads
    and #PAD_LEFT
    beq :+
    dec x_at
:   lda pads
    and #PAD_RIGHT
    beq :+
    inc x_at
:   lda pads
    and #PAD_UP
    beq :+
    dec y_at
:   lda pads
    and #PAD_DOWN
    beq :+
    inc y_at
:
    ; The first of 64 things that move: row, picture, colours, column
    lda y_at
    sta SPRITES
    lda #SMILE
    sta SPRITES + 1
    lda #0
    sta SPRITES + 2
    lda x_at
    sta SPRITES + 3

    lda presses
    and #PAD_B
    bne @over
    clc
    rts
@over:
    lda #SOUND_LOSE
    jsr sound
    lda #<text_over
    ldx #>text_over
    sec                 ; the end, with this text
    rts

.segment "TILES"
    .tiles "empty.til"
