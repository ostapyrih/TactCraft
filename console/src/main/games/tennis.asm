; Tennis for two, or against the console. The first with eleven wins.
.include "library.inc"

BLOCK = 1
NET = 2
PADDLE = 1              ; sprites
BALL = 2

TOP = 32                ; of the court
BOTTOM = 224
HIGH = 32               ; of a paddle
LEFT_X = 16
RIGHT_X = 232

.segment "ZEROPAGE"
paddle:     .res 2      ; upper end
points:     .res 2
ball_x:     .res 2      ; fraction, pixel
ball_y:     .res 2
speed_x:    .res 2      ; with sign
speed_y:    .res 2
serving:    .res 1      ; pictures until the ball flies
to_right:   .res 1      ; where the next one goes
hits:       .res 1      ; of this rally
row:        .res 1

.segment "RODATA"
title_texts:
    .byte $20, $CC, "TENNIS", 0
    .byte $21, $0A, $01, "    *     ", $01, 0
    .byte $21, $2A, $01, "          ", $01, 0
    .byte $23, $86, "PIXELON      1985", 0
    .byte 0
palettes:
    .byte $0F, $00, $1A, $30, $0F, $00, $1A, $30, $0F, $00, $1A, $30, $0F, $00, $1A, $30
    .byte $0F, $2A, $21, $30, $0F, $21, $21, $30, $0F, $28, $27, $30, $0F, $2A, $21, $30
text_left:  .byte $21, $C5, "GREEN WINS!", 0
text_right: .byte $21, $D1, "BLUE WINS!", 0
; Digits of 3 by 5 blocks, a row in each byte
digits:
    .byte 7, 5, 5, 5, 7,  2, 6, 2, 2, 7,  7, 1, 7, 4, 7,  7, 1, 7, 1, 7,  5, 5, 7, 1, 1
    .byte 7, 4, 7, 1, 7,  7, 4, 7, 5, 7,  7, 1, 1, 1, 1,  7, 5, 7, 5, 7,  7, 5, 7, 1, 7
; How steeply it leaves a paddle, by where it hit: 16 bits for each quarter
angles:     .word $FE40, $FF00, $FF90, $FFD0, $0030, $0070, $0100, $01C0

song_melody:
    .byte G4, 10, 0, 10, G4, 10, C5, 20, 0, 10, G4, 10, 0, 10, E4, 10, G4, 20, 0, 10
    .byte A4, 10, 0, 10, A4, 10, D5, 20, 0, 10, B4, 10, 0, 10, G4, 10, C5, 20, 0, 40, END
song_bass:
    .byte C3, 30, G2, 30, C3, 30, G2, 30, D3, 30, A2, 30, G2, 30, C3, 30, 0, 30, END

.segment "CODE"
game_start:
    ; Lines above and below, a net between
    lda #$20
    ldx #$60
    jsr line
    lda #$23
    ldx #$80
    jsr line
    lda #$20
    sta temp + 1
    lda #$8F
    sta temp
    ldx #12
@net:
    lda temp + 1
    sta PPU_ADDR
    lda temp
    sta PPU_ADDR
    lda #NET
    sta PPU_DATA
    clc
    lda temp
    adc #64
    sta temp
    bcc :+
    inc temp + 1
:   dex
    bne @net

    lda #112
    sta paddle
    sta paddle + 1
    lda #0
    sta points
    sta points + 1
    lda random
    and #1
    sta to_right
    jsr serve
    ldx #0
    jsr show_digits
    ldx #1
    jsr show_digits
    jmp sprites

line:
    jsr set_address
    lda #BLOCK
    ldx #32
:   sta PPU_DATA
    dex
    bne :-
    rts

serve:
    lda #60
    sta serving
    lda #0
    sta ball_x
    sta ball_y
    sta hits
    lda #124
    sta ball_x + 1
    lda random
    and #63
    clc
    adc #90
    sta ball_y + 1
    lda #$80
    sta speed_x
    lda #1
    sta speed_x + 1
    lda to_right
    bne :+
    jsr turn_x
:   lda #$90
    sta speed_y
    lda #0
    sta speed_y + 1
    lda random + 1
    lsr
    bcc turn_y
    rts

turn_y:
    sec
    lda #0
    sbc speed_y
    sta speed_y
    lda #0
    sbc speed_y + 1
    sta speed_y + 1
    rts

turn_x:
    sec
    lda #0
    sbc speed_x
    sta speed_x
    lda #0
    sbc speed_x + 1
    sta speed_x + 1
    rts

; The points of player X, in big digits. Up to 11.
show_digits:
    txa
    pha
    lda points, x
    ldy #0
    cmp #10
    bcc :+
    sbc #10
    iny
:   sta temp + 2        ; ones
    sty temp + 3        ; tens
    lda #$A5            ; column 5 or 16 of row 5
    cpx #0
    beq :+
    lda #$B0
:   sta temp
    lda #$20
    sta temp + 1
    lda temp + 3
    asl
    asl
    adc temp + 3
    sta temp + 3
    lda temp + 2
    asl
    asl
    adc temp + 2
    sta temp + 2
    lda #5
    sta row
@row:
    ldy queue_end
    lda temp + 1
    sta queue, y
    lda temp
    sta queue + 1, y
    lda #7
    sta queue + 2, y
    ldx temp + 3
    lda digits, x
    cpx #5
    bcs :+
    lda #0              ; no 0 in front
:   jsr @three
    lda #0
    sta queue + 3, y
    iny
    ldx temp + 2
    lda digits, x
    jsr @three
    iny
    iny
    iny
    sty queue_end
    lda #0
    sta queue, y
    inc temp + 2
    lda temp + 3
    beq :+
    inc temp + 3
:   clc
    lda temp
    adc #32
    sta temp
    lda temp + 1
    adc #0
    sta temp + 1
    dec row
    bne @row
    pla
    tax
    rts
@three:                 ; bits of A to three tiles
    asl
    asl
    asl
    asl
    asl
    ldx #3
:   asl
    pha
    lda #0
    adc #0
    sta queue + 3, y
    iny
    pla
    dex
    bne :-
    rts

; A: how far, X: which; carry set: down
move_paddle:
    bcs @down
    sta from
    lda paddle, x
    sbc from            ; and one for the carry, which does no harm
    cmp #TOP
    bcs :+
    lda #TOP
:   sta paddle, x
    rts
@down:
    clc
    adc paddle, x
    cmp #BOTTOM - HIGH
    bcc :+
    lda #BOTTOM - HIGH
:   sta paddle, x
    rts

game_frame:
    ldx #1
@person:
    cpx players
    bcs @next
    lda pads, x
    and #PAD_UP
    beq :+
    lda #2
    clc
    jsr move_paddle
:   lda pads, x
    and #PAD_DOWN
    beq @next
    lda #3
    sec
    jsr move_paddle
@next:
    dex
    bpl @person
    lda players
    lsr
    bcc @moved
    ; The console looks where the ball is, but it is slower than one
    lda speed_x + 1
    bmi @moved
    ldx #1
    lda frame
    and #3
    beq @moved
    lda ball_y + 1
    sec
    sbc #HIGH / 2 - 4
    cmp paddle + 1
    beq @moved
    bcs @chase
    lda paddle + 1
    sbc #3              ; not for each little step
    cmp ball_y + 1
    bcc @moved
    lda #0
    clc
    jsr move_paddle
    lda #0
    clc
    jsr move_paddle
    jmp @moved
@chase:
    lda #2
    sec
    jsr move_paddle
@moved:
    lda serving
    beq @fly
    dec serving
    jmp @sprites
@fly:
    clc
    lda ball_y
    adc speed_y
    sta ball_y
    lda ball_y + 1
    adc speed_y + 1
    sta ball_y + 1
    ldx speed_y + 1
    bmi @up
    cmp #BOTTOM - 8
    bcc @walls_done
    lda #BOTTOM - 8
    bne @wall
@up:
    cmp #TOP
    bcs @walls_done
    lda #TOP
@wall:
    sta ball_y + 1
    jsr turn_y
    lda #SOUND_CLICK
    jsr sound
@walls_done:
    clc
    lda ball_x
    adc speed_x
    sta ball_x
    lda ball_x + 1
    adc speed_x + 1
    sta ball_x + 1
    ldx speed_x + 1
    bmi @left
    cmp #RIGHT_X - 8
    bcc @sprites
    cmp #RIGHT_X
    bcs @past_right
    ldx #1
    jsr at_paddle
    bcc @sprites
    lda #RIGHT_X - 8
    jsr bounce
    jmp @sprites
@past_right:
    cmp #248
    bcc @sprites
    ldx #0
    beq @point
@left:
    cmp #LEFT_X + 8
    bcs @sprites
    cmp #LEFT_X
    bcc @past_left
    ldx #0
    jsr at_paddle
    bcc @sprites
    lda #LEFT_X + 8
    jsr bounce
    jmp @sprites
@past_left:
    cmp #4
    bcs @sprites
    ldx #1
@point:
    stx to_right        ; the one who lost it gets the next
    txa
    eor #1
    sta to_right
    inc points, x
    jsr show_digits
    lda points, x
    cmp #11
    beq @won
    lda #SOUND_LOSE
    jsr sound
    jsr serve
@sprites:
    jsr sprites
    clc
    rts
@won:
    txa
    pha
    lda #SOUND_WIN
    jsr sound
    lda #124
    sta ball_x + 1
    jsr sprites
    pla
    beq :+
    lda #<text_right
    ldx #>text_right
    sec
    rts
:   lda #<text_left
    ldx #>text_left
    sec
    rts

; Is the ball at the paddle X? Carry set: yes, and A is how far down, from 0 to 39.
at_paddle:
    lda ball_y + 1
    clc
    adc #7
    sec
    sbc paddle, x
    bcc @no
    cmp #HIGH + 8
    bcs @no
    sec
    rts
@no:
    clc
    rts

; A: where the ball is now, X: which paddle. The rally is the score, for the record.
bounce:
    pha
    lda ball_y + 1
    clc
    adc #7
    sec
    sbc paddle, x
    lsr                 ; 0 to 39 -> 0 to 7
    lsr
    cmp #8
    bcc :+
    lda #7
:   asl
    tay
    lda angles, y
    sta speed_y
    lda angles + 1, y
    sta speed_y + 1
    pla
    sta ball_x + 1
    jsr turn_x
    lda speed_x + 1     ; a bit faster each time
    bmi @minus
    cmp #4
    beq @fast
    clc
    lda speed_x
    adc #$18
    sta speed_x
    bcc @fast
    inc speed_x + 1
    bne @fast
@minus:
    cmp #$FC
    beq @fast
    sec
    lda speed_x
    sbc #$18
    sta speed_x
    bcs @fast
    dec speed_x + 1
@fast:
    lda #SOUND_BOUNCE
    jsr sound
    inc hits
    ldy #4              ; is this rally the longest?
    lda #0
:   sta scores, y
    dey
    bpl :-
    lda hits
    ldx #0
    jsr add_points
    jmp keep_best

sprites:
    ldy #0
    ldx #0
@paddle:
    lda paddle, x
    sec
    sbc #1
    sta temp
    lda #4
    sta temp + 1
:   lda temp
    sta SPRITES, y
    clc
    adc #8
    sta temp
    lda #PADDLE
    sta SPRITES + 1, y
    txa
    sta SPRITES + 2, y
    lda #LEFT_X
    cpx #0
    beq :+
    lda #RIGHT_X
:   sta SPRITES + 3, y
    iny
    iny
    iny
    iny
    dec temp + 1
    bne :--
    inx
    cpx #2
    bne @paddle
    ldx ball_y + 1
    dex
    lda serving         ; it blinks before it flies
    and #8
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
    .incbin "tennis.chr"
