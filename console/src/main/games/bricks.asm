; Bricks, for one or for two who help each other
.include "library.inc"

BRICK = 1               ; left half; three kinds of two tiles
FRAME = 7
HEART = 8
PADDLE = 1              ; sprites: end, middle
BALL = 3

FIRST_ROW = 5           ; of the bricks, in tiles
ROWS = 8
COLUMNS = 14
PADDLE_Y = 208
LEFT_WALL = 16
RIGHT_WALL = 240
CEILING = 24

.segment "ZEROPAGE"
paddle_x:   .res 2
ball_x:     .res 2      ; fraction, pixel
ball_y:     .res 2
speed_x:    .res 2
speed_y:    .res 2
old_x:      .res 1
old_y:      .res 1
held:       .res 1      ; whose paddle holds the ball, plus 1; 0 when it flies
lives:      .res 1
level:      .res 1
left:       .res 1      ; bricks
brick:      .res 1
clearing:   .res 1      ; pictures until the next level
next_row:   .res 1

.segment "BSS"
bricks:     .res ROWS * COLUMNS

.segment "RODATA"
title_texts:
    .byte $20, $CC, "BRICKS", 0
    .byte $21, $0B, $01, $02, $03, $04, $05, $06, $01, $02, 0
    .byte $21, $2B, $03, $04, $05, $06, $01, $02, $03, $04, 0
    .byte $23, $86, "PIXELON      1986", 0
    .byte 0
palettes:
    .byte $0F, $16, $27, $30, $0F, $16, $27, $30, $0F, $16, $27, $30, $0F, $16, $27, $30
    .byte $0F, $2A, $10, $30, $0F, $21, $10, $30, $0F, $28, $27, $30, $0F, $2A, $10, $30
text_over:  .byte $21, $CB, "GAME OVER", 0
; Four levels: 14 bricks in a row, of three kinds
levels:
    .word level_1, level_2, level_3, level_4
level_1:
    .byte "33333333333333", "              ", "22222222222222", "22222222222222"
    .byte "              ", "11111111111111", "11111111111111", "              "
level_2:
    .byte "3 3 3 3 3 3 3 ", " 3 3 3 3 3 3 3", "2 2 2 2 2 2 2 ", " 2 2 2 2 2 2 2"
    .byte "1 1 1 1 1 1 1 ", " 1 1 1 1 1 1 1", "3 3 3 3 3 3 3 ", " 3 3 3 3 3 3 3"
level_3:
    .byte "      33      ", "     3223     ", "    321123    ", "   32111123   "
    .byte "  3211111123  ", "   32111123   ", "    321123    ", "     3223     "
level_4:
    .byte "33  33  33  33", "33  33  33  33", "22222222222222", "2 2222  2222 2"
    .byte "2 2222  2222 2", "22222222222222", "1111 1111 1111", "1111 1111 1111"
angles:                 ; sideways, by where it hits the paddle
    .word $FE40, $FEC0, $FF40, $FFA0, $0060, $00C0, $0140, $01C0
row_low:
.repeat ROWS, I
    .byte <($2000 + (FIRST_ROW + I) * 32 + 2)
.endrepeat
row_high:
.repeat ROWS, I
    .byte >($2000 + (FIRST_ROW + I) * 32 + 2)
.endrepeat
row_first:
.repeat ROWS, I
    .byte I * COLUMNS
.endrepeat

song_melody:
    .byte A3, 9, C4, 9, E4, 9, A4, 18, E4, 9, C4, 18, G3, 9, B3, 9, D4, 9, G4, 18, D4, 9, B3, 18
    .byte F3, 9, A3, 9, C4, 9, F4, 18, C4, 9, A3, 18, E4, 9, E4, 9, G4, 18, B4, 18, A4, 18, END
song_bass:
    .byte A2, 36, A2, 36, 0, 9, G2, 36, G2, 36, 0, 9, F2, 36, F2, 36, 0, 9, E2, 36, A2, 36, 0, 9, END

.segment "CODE"
game_start:
    ; The frame
    lda #$20
    ldx #$41
    jsr set_address
    lda #FRAME
    ldx #30
:   sta PPU_DATA
    dex
    bne :-
    lda #4              ; downwards
    sta PPU_CTRL
    lda #$20
    ldx #$41
    jsr @side
    lda #$20
    ldx #$5E
    jsr @side
    lda #0
    sta PPU_CTRL
    lda #96
    sta paddle_x
    lda #136
    sta paddle_x + 1
    lda players
    lsr
    bcc :+
    lda #112
    sta paddle_x
:   lda #3
    sta lives
    lda #0
    sta level
    jsr new_level
@rows:
    jsr draw_row        ; directly, as the screen is off
    ldx #0
    lda queue
    sta PPU_ADDR
    lda queue + 1
    sta PPU_ADDR
:   lda queue + 3, x
    sta PPU_DATA
    inx
    cpx #COLUMNS * 2
    bne :-
    lda #0
    sta queue
    sta queue_end
    lda next_row
    cmp #ROWS
    bne @rows
    jsr show_top
    jmp sprites
@side:
    jsr set_address
    lda #FRAME
    ldx #26
:   sta PPU_DATA
    dex
    bne :-
    rts

new_level:
    lda level
    and #3
    asl
    tax
    lda levels, x
    sta from
    lda levels + 1, x
    sta from + 1
    ldy #0
    sty left
:   lda (from), y
    and #3              ; a space is 32
    sta bricks, y
    beq :+
    inc left
:   iny
    cpy #ROWS * COLUMNS
    bne :--
    lda #0
    sta next_row
    sta clearing
    lda #1
    sta held
    lda level
    and players         ; in turn
    beq :+
    lda players
    sta held
:   rts

; The next row of bricks into the queue
draw_row:
    ldx next_row
    lda row_first, x
    tay
    lda row_high, x
    pha
    lda row_low, x
    ldx queue_end
    sta queue + 1, x
    pla
    sta queue, x
    lda #COLUMNS * 2
    sta queue + 2, x
    lda #COLUMNS
    sta temp
:   lda bricks, y
    jsr tile_of
    sta queue + 3, x
    beq :+
    clc
    adc #1
:   sta queue + 4, x
    inx
    inx
    iny
    dec temp
    bne :--
    inx
    inx
    inx
    lda #0
    sta queue, x
    stx queue_end
    inc next_row
    rts

; A: kind of a brick, 0 to 3 -> its left tile
tile_of:
    cmp #0
    beq :+
    asl
    adc #<(BRICK - 2)
:   rts

show_top:
    lda #$20
    ldx #$23
    ldy #0
    jsr show_score
    ldy lives
    lda #' '
    cpy #1
    bcc :+
    lda #HEART
:   tay
    lda #$20
    ldx #$3A
    jsr put_tile
    ldy #' '
    lda lives
    cmp #2
    bcc :+
    ldy #HEART
:   lda #$20
    ldx #$3B
    jsr put_tile
    ldy #' '
    lda lives
    cmp #3
    bcc :+
    ldy #HEART
:   lda #$20
    ldx #$3C
    jmp put_tile

game_frame:
    ldx #1
@paddle:
    cpx players
    bcs @next
    lda pads, x
    and #PAD_LEFT
    beq :+
    lda paddle_x, x
    sec
    sbc #3
    cmp #LEFT_WALL
    bcs @put
    lda #LEFT_WALL
@put:
    sta paddle_x, x
:   lda pads, x
    and #PAD_RIGHT
    beq @next
    lda paddle_x, x
    clc
    adc #3
    cmp #RIGHT_WALL - 32
    bcc :+
    lda #RIGHT_WALL - 32
:   sta paddle_x, x
@next:
    dex
    bpl @paddle

    lda clearing
    beq @playing
    dec clearing
    bne :+
    inc level
    jsr new_level
:   jmp @end
@playing:
    lda next_row        ; the bricks of a new level appear one row after another
    cmp #ROWS
    beq :+
    jsr draw_row
:   ldx held
    beq @fly
    dex
    lda paddle_x, x
    clc
    adc #12
    sta ball_x + 1
    lda #PADDLE_Y - 8
    sta ball_y + 1
    lda presses, x
    and #PAD_A | PAD_B | PAD_UP
    beq :+
    lda #0
    sta held
    sta ball_x
    sta ball_y
    sta speed_x + 1
    lda #$C0
    sta speed_x
    jsr speed_up
    lda #SOUND_BOUNCE
    jsr sound
:   jmp @end

@fly:
    ; Sideways first, then up or down: so it is clear which side of a brick it meets
    lda ball_x + 1
    sta old_x
    clc
    lda ball_x
    adc speed_x
    sta ball_x
    lda ball_x + 1
    adc speed_x + 1
    sta ball_x + 1
    cmp #LEFT_WALL
    bcc @side
    cmp #RIGHT_WALL - 7
    bcs @side
    jsr meet
    bcc @vertical
@side:
    lda old_x
    sta ball_x + 1
    sec
    lda #0
    sbc speed_x
    sta speed_x
    lda #0
    sbc speed_x + 1
    sta speed_x + 1
    lda #SOUND_CLICK
    jsr sound
@vertical:
    lda ball_y + 1
    sta old_y
    clc
    lda ball_y
    adc speed_y
    sta ball_y
    lda ball_y + 1
    adc speed_y + 1
    sta ball_y + 1
    cmp #CEILING
    bcc @back
    jsr meet
    bcs @back
    lda speed_y + 1
    bmi @end
    lda ball_y + 1
    cmp #232
    bcs @lost
    cmp #PADDLE_Y - 7
    bcc @end
    cmp #PADDLE_Y + 4
    bcs @end
    ldx players
    dex
:   lda ball_x + 1
    clc
    adc #7
    sec
    sbc paddle_x, x
    bcc :+
    cmp #40
    bcc @hit
:   dex
    bpl :--
    bmi @end
@hit:
    lsr
    lsr
    cmp #8
    bcc :+
    lda #7
:   asl
    tax
    lda angles, x
    sta speed_x
    lda angles + 1, x
    sta speed_x + 1
    lda #PADDLE_Y - 8
    sta ball_y + 1
    jsr speed_up
    lda #SOUND_BOUNCE
    jsr sound
    jmp @end
@back:
    lda old_y
    sta ball_y + 1
    sec
    lda #0
    sbc speed_y
    sta speed_y
    lda #0
    sbc speed_y + 1
    sta speed_y + 1
    lda #SOUND_CLICK
    jsr sound
    jmp @end
@lost:
    dec lives
    jsr show_top
    lda lives
    beq @over
    lda #SOUND_LOSE
    jsr sound
    lda #1
    sta held
@end:
    jsr sprites
    clc
    rts
@over:
    lda #SOUND_CRASH
    jsr sound
    lda #<text_over
    ldx #>text_over
    sec
    rts

; Upwards, faster in each level
speed_up:
    lda level
    cmp #6
    bcc :+
    lda #6
:   asl
    asl
    asl
    asl
    adc #$C0
    eor #$FF
    sta speed_y
    lda #$FE
    sta speed_y + 1
    rts

; Is the middle of the ball in a brick? Carry set: yes, and it is gone.
meet:
    lda ball_y + 1
    clc
    adc #4
    lsr
    lsr
    lsr
    sec
    sbc #FIRST_ROW
    bcc @no
    cmp #ROWS
    bcs @no
    tay
    lda ball_x + 1
    clc
    adc #<(4 - LEFT_WALL)
    lsr
    lsr
    lsr
    lsr
    cmp #COLUMNS
    bcs @no
    sta temp
    adc row_first, y
    tax
    lda bricks, x
    beq @no
    pha
    lda #0
    sta bricks, x
    ; Two empty tiles
    lda temp
    asl
    adc row_low, y
    ldx queue_end
    sta queue + 1, x
    lda row_high, y
    sta queue, x
    lda #2
    sta queue + 2, x
    lda #0
    sta queue + 3, x
    sta queue + 4, x
    sta queue + 5, x
    txa
    clc
    adc #5
    sta queue_end
    pla
    ldx #0
    jsr add_points
    jsr show_top
    lda #SOUND_BREAK
    jsr sound
    dec left
    bne :+
    lda #SOUND_WIN
    jsr sound
    lda #90
    sta clearing
:   sec
    rts
@no:
    clc
    rts

sprites:
    ldy #0
    ldx #0
@paddle:
    lda paddle_x, x
    sta temp
    lda #4
    sta temp + 1
@part:
    lda #$F8
    cpx players
    bcs :+
    lda #PADDLE_Y - 1
:   sta SPRITES, y
    lda temp + 1
    cmp #4
    beq @end_left
    cmp #1
    beq @end_right
    lda #PADDLE + 1
    sta SPRITES + 1, y
    txa
    jmp @look
@end_left:
    lda #PADDLE
    sta SPRITES + 1, y
    txa
    jmp @look
@end_right:
    lda #PADDLE
    sta SPRITES + 1, y
    txa
    ora #$40
@look:
    sta SPRITES + 2, y
    lda temp
    sta SPRITES + 3, y
    clc
    adc #8
    sta temp
    iny
    iny
    iny
    iny
    dec temp + 1
    bne @part
    inx
    cpx #2
    bne @paddle
    ldx ball_y + 1
    dex
    lda clearing
    beq :+
    ldx #$F8
:   txa
    sta SPRITES, y
    lda #BALL
    sta SPRITES + 1, y
    lda #2
    sta SPRITES + 2, y
    lda ball_x + 1
    sta SPRITES + 3, y
    rts

.segment "TILES"
    .incbin "bricks.chr"
