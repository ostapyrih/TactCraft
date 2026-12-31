; Snake for one or two players
.include "library.inc"

; Tiles
WALL = 1
APPLE = 2
HEAD = 4                ; one for each direction; the second player has the next four
BODY = 12

FIRST_ROW = 3
LAST_ROW = 26

.segment "ZEROPAGE"
cell:       .res 2      ; in the field
screen:     .res 2      ; the same place on the screen
x_at:       .res 1
y_at:       .res 1
wait:       .res 1
speed:      .res 1
eaten:      .res 1
who:        .res 1
; for both
head_x:     .res 2
head_y:     .res 2
tail_x:     .res 2
tail_y:     .res 2
way:        .res 2
next_way:   .res 2
growing:    .res 2
dead:       .res 2

.segment "BSS"
.align 256
; What is in each place: 0 nothing, WALL, APPLE, or $80 with the way to the next part of the snake
field:      .res 28 * 32

.segment "RODATA"
title_texts:
    .byte $20, $CD, "SNAKE", 0
    .byte $21, $0A, $0C, $0C, $0C, $0C, $0C, $0C, $0C, $05, "  ", $02, 0
    .byte $23, $86, "PIXELON      1985", 0
    .byte 0
palettes:
    .byte $0F, $2A, $27, $30, $0F, $2A, $27, $30, $0F, $2A, $27, $30, $0F, $2A, $27, $30
    .byte $0F, $2A, $27, $30, $0F, $2A, $27, $30, $0F, $2A, $27, $30, $0F, $2A, $27, $30
text_over:  .byte $21, $CB, "GAME OVER", 0
text_first: .byte $21, $CA, "GREEN WINS!", 0
text_second: .byte $21, $CA, "WHITE WINS!", 0
text_both:  .byte $21, $CC, "A DRAW!", 0
step_x:     .byte 0, 1, 0, $FF      ; up, right, down, left
step_y:     .byte $FF, 0, 1, 0
way_pads:   .byte PAD_UP, PAD_RIGHT, PAD_DOWN, PAD_LEFT
start_x:    .byte 8, 23
start_way:  .byte 1, 3

song_melody:
    .byte E4, 12, G4, 12, A4, 24, G4, 12, E4, 12, D4, 24, C4, 12, D4, 12, E4, 12, G4, 12, D4, 48
    .byte E4, 12, G4, 12, A4, 24, C5, 12, A4, 12, G4, 24, E4, 12, D4, 12, C4, 12, D4, 12, C4, 48, END
song_bass:
    .byte C3, 24, G2, 24, C3, 24, G2, 24, A2, 24, E2, 24, G2, 24, D2, 24
    .byte C3, 24, G2, 24, F2, 24, C3, 24, G2, 24, G2, 24, C3, 24, C2, 24, END

.segment "CODE"
; x_at, y_at -> cell, screen
locate:
    lda y_at
    lsr
    lsr
    lsr
    tax
    clc
    adc #>field
    sta cell + 1
    txa
    ora #$20
    sta screen + 1
    lda y_at
    asl
    asl
    asl
    asl
    asl
    ora x_at
    sta cell
    sta screen
    rts

; A: tile for the screen
draw:
    tay
    lda screen + 1
    ldx screen
    jmp put_tile

; Y: way
go:
    clc
    lda x_at
    adc step_x, y
    sta x_at
    clc
    lda y_at
    adc step_y, y
    sta y_at
    rts

game_start:
    lda #<field
    sta cell
    lda #>field
    sta cell + 1
    lda #0
    tay
    ldx #4
:   sta (cell), y
    iny
    bne :-
    inc cell + 1
    dex
    bne :-
    ; Walls
    lda #0
    sta y_at
@row:
    lda #0
    sta x_at
@column:
    ldx y_at
    beq @wall
    cpx #2
    beq @wall
    cpx #LAST_ROW + 1
    beq @wall
    lda x_at
    beq @wall
    cmp #31
    bne @next
@wall:
    jsr locate
    lda #WALL
    ldy #0
    sta (cell), y
    lda screen + 1
    ldx screen
    jsr set_address
    lda #WALL
    sta PPU_DATA
@next:
    inc x_at
    lda x_at
    cmp #32
    bne @column
    inc y_at
    lda y_at
    cmp #LAST_ROW + 2
    bne @row

    ldx #1
@snake:
    lda #1
    sta dead, x
    cpx players
    bcs :+
    lda start_x, x
    sta head_x, x
    sta tail_x, x
    sta x_at
    lda #14
    sta head_y, x
    sta tail_y, x
    sta y_at
    lda start_way, x
    sta way, x
    sta next_way, x
    lda #4
    sta growing, x
    lda #0
    sta dead, x
    stx who
    jsr locate
    ldx who
    lda way, x
    ora #$80
    ldy #0
    sta (cell), y
:   dex
    bpl @snake
    lda #9
    sta speed
    sta wait
    lda #0
    sta eaten
    jsr new_apple
    jmp show_scores

new_apple:
    lsr random + 1      ; the game may need several numbers in one picture
    ror random
    bcc :+
    lda random + 1
    eor #$B4
    sta random + 1
:   lda random
    and #31
    sta x_at
    lda random + 1
    and #31
    cmp #FIRST_ROW
    bcc new_apple
    cmp #LAST_ROW + 1
    bcs new_apple
    sta y_at
    jsr locate
    ldy #0
    lda (cell), y
    bne new_apple
    lda #APPLE
    sta (cell), y
    jmp draw

show_scores:
    lda #$20
    ldx #$24
    ldy #0
    jsr show_score
    lda players
    lsr
    bcs :+
    lda #$20
    ldx #$37
    ldy #5
    jsr show_score
:   rts

game_frame:
    ldx #1
@turn:
    ldy #3
@way:
    lda presses, x
    and way_pads, y
    beq :+
    tya
    eor way, x
    and #1
    beq :+              ; the same way or back
    tya
    sta next_way, x
:   dey
    bpl @way
    dex
    bpl @turn
    dec wait
    beq :+
    clc
    rts
:   lda speed
    sta wait

    ; First the tails: one may go where one was
    ldx #1
@tail:
    stx who
    lda dead, x
    bne @no_tail
    lda growing, x
    beq :+
    dec growing, x
    jmp @no_tail
:   lda tail_x, x
    sta x_at
    lda tail_y, x
    sta y_at
    jsr locate
    ldy #0
    lda (cell), y
    pha
    tya
    sta (cell), y
    jsr draw
    pla
    and #3
    tay
    jsr go
    ldx who
    lda x_at
    sta tail_x, x
    lda y_at
    sta tail_y, x
@no_tail:
    ldx who
    dex
    bpl @tail

    ldx #1
@head:
    stx who
    lda dead, x
    beq :+
    jmp @no_head
:   lda next_way, x
    sta way, x
    lda head_x, x
    sta x_at
    lda head_y, x
    sta y_at
    jsr locate
    ldx who
    lda way, x
    ora #$80
    ldy #0
    sta (cell), y
    txa
    clc
    adc #BODY
    jsr draw
    ldx who
    ldy way, x
    jsr go
    ldx who
    lda x_at
    sta head_x, x
    lda y_at
    sta head_y, x
    jsr locate
    ldy #0
    lda (cell), y
    beq @free
    cmp #APPLE
    beq @eat
    ldx who
    lda #1
    sta dead, x
    bne @no_head
@eat:
    ldx who
    lda growing, x
    clc
    adc #3
    sta growing, x
    lda #5
    jsr add_points
    lda #SOUND_EAT
    jsr sound
    inc eaten
    lda eaten
    and #7
    bne :+
    lda speed           ; faster after every eighth
    cmp #4
    beq :+
    dec speed
:   jsr @put_head
    jsr new_apple
    jsr show_scores
    jmp @no_head
@free:
    jsr @put_head
@no_head:
    ldx who
    dex
    bmi :+
    jmp @head
:
    ; Is it over?
    lda players
    lsr
    bcc @two
    lda dead
    beq @go_on
    lda #SOUND_CRASH
    jsr sound
    lda #<text_over
    ldx #>text_over
    sec
    rts
@two:
    lda dead
    ora dead + 1
    beq @go_on
    lda #SOUND_CRASH
    jsr sound
    lda dead
    beq @first
    lda dead + 1
    beq @second
    lda #<text_both
    ldx #>text_both
    sec
    rts
@first:
    lda #<text_first
    ldx #>text_first
    sec
    rts
@second:
    lda #<text_second
    ldx #>text_second
    sec
    rts
@go_on:
    clc
    rts

@put_head:
    ldx who
    lda way, x
    ora #$80
    ldy #0
    sta (cell), y
    txa
    asl
    asl
    adc way, x
    adc #HEAD
    jmp draw

.segment "TILES"
    .incbin "snake.chr"
