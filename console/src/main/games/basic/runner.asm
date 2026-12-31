; Runs games that GBASIC has translated. It is the first 8 KB of their cartridges; GBASIC adds the code of the game,
; its music, sounds and pictures. bascomp.inc makes the code, for a machine with a stack of numbers of 16 bits.
; While a game runs, Y and the page "ip + 1" are the place in the code, X is the top of the stack of numbers.
; Built by console/tools/build_games.py, which also tells GBASIC the numbers of the operations: they are the
; lines OP below. LAYOUT lines are places that both have to know.

RUNNER_END    = $A000
MELODY        = $A000   ; LAYOUT 1 KB each
BASS          = $A400   ; LAYOUT
EFFECTS       = $A800   ; LAYOUT 8 sounds of 4 bytes
COLOURS       = $A820   ; LAYOUT 32
MARK          = $A840   ; LAYOUT a sum of the game, so that records belong to it
HAS_MUSIC     = $A842   ; LAYOUT 1 if there is a melody
CODE          = $A900   ; LAYOUT up to the vectors
SLOTS         = $6100   ; LAYOUT variables: 2 bytes for a number, 6 for an array
SLOTS_END     = $6500   ; LAYOUT
FIELDS        = $6900   ; numbers in arrays

RECORDS       = $6010   ; 16 numbers that stay
SCREEN        = $6500   ; what is on the screen: 960 tiles, then the colours
QUEUE_FULL    = 80      ; more does not fit between two pictures
STACK_SIZE    = 32

song_melody   = MELODY
song_bass     = BASS

.include "hardware.inc"

.segment "HEADER"
    .byte "NES", $1A, 2, 1, $02, 0
    .res 8, 0

.segment "ZEROPAGE"
ip:         .res 2      ; the low byte is always 0
jump:       .res 3      ; jmp (table + operation * 2)
iy:         .res 1
ix:         .res 1
ptr:        .res 2
num:        .res 2
aux:        .res 2
rest:       .res 2
sign:       .res 1
sign2:      .res 1
random:     .res 2
row:        .res 1
column:     .res 1
wanted:     .res 1      ; 1: the queue is ready for the screen, 2: the sprites, too
queue_end:  .res 1
run:        .res 1      ; where in the queue the length of the last run is
ticks:      .res 2
line:       .res 2
gosubs:     .res 1
fields_top: .res 2
data:       .res 2      ; the next number, in memory
data_left:  .res 1
data_next:  .res 2      ; the place of the link to the next DATA
hits:       .res 2
digits:     .res 6
lo:         .res STACK_SIZE
hi:         .res STACK_SIZE

.segment "BSS"
queue:      .res 160    ; address (high, low), length, bytes; ends with 0
back_y:     .res 64
back_page:  .res 64

.segment "BATTERY"
battery_mark: .res 6

.segment "VECTORS"
    .word picture_over, start, nothing

.segment "RODATA"
mark:       .byte "GB01"

.macro FETCH
    .local @same
    lda (ip), y
    iny
    bne @same
    inc ip + 1
@same:
.endmacro

.macro FETCH_ADDRESS    ; to ptr
    FETCH
    sta ptr
    FETCH
    sta ptr + 1
.endmacro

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
:   bit PPU_STATUS
    bpl :-
    lda random          ; what was there before a reset helps, too
    ldy random + 1
    ldx #0
    pha
    txa
:   sta $00, x
    sta $0300, x
    sta $0400, x
    inx
    bne :-
    pla
    eor #$5A
    ora #1
    sta random
    sty random + 1
    ldx #3
:   lda mark, x
    cmp battery_mark, x
    bne @new
    dex
    bpl :-
    lda MARK
    cmp battery_mark + 4
    bne @new
    lda MARK + 1
    cmp battery_mark + 5
    beq @known
@new:
    ldx #3
:   lda mark, x
    sta battery_mark, x
    dex
    bpl :-
    lda MARK
    sta battery_mark + 4
    lda MARK + 1
    sta battery_mark + 5
    ldx #31
    lda #0
:   sta RECORDS, x
    dex
    bpl :-
@known:
    lda #0
    sta ptr
    tay
    lda #>SLOTS
    sta ptr + 1
    ldx #$80 - >SLOTS
    tya
:   sta (ptr), y
    iny
    bne :-
    inc ptr + 1
    dex
    bne :-
    lda #<FIELDS
    sta fields_top
    lda #>FIELDS
    sta fields_top + 1
    lda #$6C
    sta jump
    lda #>table
    sta jump + 2
    lda #$0F
    sta $4015
    jsr hide_sprites
:   bit PPU_STATUS
    bpl :-
    lda #$3F
    ldx #0
    jsr set_address
:   lda COLOURS, x
    sta PPU_DATA
    inx
    cpx #32
    bne :-
    jsr clear_screen
    lda #3
    jsr picture
    jsr first_data
    ldy CODE + 4
    lda CODE + 5
    clc
    adc #>CODE
    sta ip + 1
    ldx #0
next:
    FETCH
    asl
    sta jump + 1
    jmp jump

.segment "TABLE"
table:
    .word op_end        ; OP END
    .word op_stmt       ; OP STMT
    .word op_num        ; OP NUM
    .word op_small      ; OP SMALL
    .word op_text       ; OP TEXT
    .word op_ldn        ; OP LDN
    .word op_stn        ; OP STN
    .word op_ldna       ; OP LDNA
    .word op_stna       ; OP STNA
    .word op_dim        ; OP DIM
    .word op_jmp        ; OP JMP
    .word op_jz         ; OP JZ
    .word op_gosub      ; OP GOSUB
    .word op_return     ; OP RETURN
    .word op_fortest    ; OP FORTEST
    .word op_fornext    ; OP FORNEXT
    .word op_add        ; OP ADD
    .word op_sub        ; OP SUB
    .word op_mul        ; OP MUL
    .word op_div        ; OP DIV
    .word op_mod        ; OP MOD
    .word op_neg        ; OP NEG
    .word op_not        ; OP NOT
    .word op_and        ; OP AND
    .word op_or         ; OP OR
    .word op_xor        ; OP XOR
    .word op_eq         ; OP EQ
    .word op_ne         ; OP NE
    .word op_lt         ; OP LT
    .word op_gt         ; OP GT
    .word op_le         ; OP LE
    .word op_ge         ; OP GE
    .word op_abs        ; OP ABS
    .word op_sgn        ; OP SGN
    .word op_rnd        ; OP RND
    .word op_ticks      ; OP TICKS
    .word op_pad        ; OP PAD
    .word op_hit        ; OP HIT
    .word op_look       ; OP LOOK
    .word op_touch      ; OP TOUCH
    .word op_best       ; OP BEST
    .word op_prn        ; OP PRN
    .word op_prt        ; OP PRT
    .word op_tab        ; OP TAB
    .word op_crlf       ; OP CRLF
    .word op_cls        ; OP CLS
    .word op_locate     ; OP LOCATE
    .word op_tile       ; OP TILE
    .word op_paint      ; OP PAINT
    .word op_sprite     ; OP SPRITE
    .word op_away       ; OP AWAY
    .word op_palette    ; OP PALETTE
    .word op_background ; OP BACKGROUND
    .word op_wait       ; OP WAIT
    .word op_music      ; OP MUSIC
    .word op_sound      ; OP SOUND
    .word op_keep       ; OP KEEP
    .word op_read       ; OP READ
    .word op_restore    ; OP RESTORE

.segment "CODE"

; ---- The end, and mistakes ----

op_end:
    jsr stop_music
    lda #3
    jsr picture
@wait:                  ; START begins again
    lda #3
    jsr picture
    jsr read_pads
    lda presses
    ora presses + 1
    and #PAD_START
    beq @wait
    jmp start

.macro MISTAKE text
    lda #<(text)
    ldx #>(text)
    jmp mistake
.endmacro

mistake:                ; A, X: what is wrong
    sta data            ; no DATA is needed any more
    stx data + 1
    jsr stop_music
    jsr hide_sprites
    jsr clear_screen
    lda #2
    sta row
    lda #<in_line
    ldx #>in_line
    jsr print
    lda line
    sta num
    lda line + 1
    sta num + 1
    jsr print_number
    lda #4
    sta row
    lda #0
    sta column
    lda data
    ldx data + 1
    jsr print
    jmp op_end

.segment "RODATA"
in_line:    .byte 8, "In line "
no_zero:    .byte 27, "Nothing can be divided by 0"
no_index:   .byte 30, "The array has no such element."
no_room:    .byte 26, "The arrays are too large."
no_way:     .byte 29, "Too many GOSUB without RETURN"
no_gosub:   .byte 20, "RETURN without GOSUB"
no_data:    .byte 21, "There is no more DATA"

.segment "CODE"

; ---- Numbers and variables ----

op_stmt:
    FETCH
    sta line
    FETCH
    sta line + 1
    ldx #0
    jmp next

op_num:
    inx
    FETCH
    sta lo, x
    FETCH
    sta hi, x
    jmp next
op_small:
    inx
    FETCH
    sta lo, x
    cmp #$80
    lda #0
    bcc :+
    lda #$FF
:   sta hi, x
    jmp next

op_text:                ; its address goes on the stack
    inx
    sty lo, x
    lda ip + 1
    sta hi, x
    FETCH
    sty iy
    clc
    adc iy
    tay
    bcc :+
    inc ip + 1
:   jmp next

op_ldn:
    FETCH_ADDRESS
    sty iy
    inx
load:
    ldy #0
    lda (ptr), y
    sta lo, x
    iny
    lda (ptr), y
    sta hi, x
    ldy iy
    jmp next
op_stn:
    FETCH_ADDRESS
    sty iy
store:
    ldy #0
    lda lo, x
    sta (ptr), y
    iny
    lda hi, x
    sta (ptr), y
    dex
    ldy iy
    jmp next

op_ldna:
    jsr element
    inx
    jmp load
op_stna:                ; the number is above the indexes
    lda lo, x
    pha
    lda hi, x
    pha
    dex
    jsr element
    inx
    pla
    sta hi, x
    pla
    sta lo, x
    jmp store

element:                ; slot, how many indexes, these on the stack: ptr
    FETCH_ADDRESS
    FETCH
    sta sign
    sty iy
    ldy #1
    lda (ptr), y
    bne :+
    lda sign            ; without DIM up to 10
    jsr small_field
:   lda #0
    sta rest
    sta rest + 1
    lda sign
    cmp #2
    bne @last
    dex                 ; the first index times the size of the second
    ldy #2
    jsr @check
    lda lo, x
    sta num
    lda hi, x
    sta num + 1
    ldy #4
    lda (ptr), y
    sta aux
    iny
    lda (ptr), y
    sta aux + 1
    jsr multiply
    lda num
    sta rest
    lda num + 1
    sta rest + 1
    inx
    ldy #4
    bne :+
@last:
    ldy #2
:   jsr @check
    clc
    lda rest
    adc lo, x
    sta rest
    lda rest + 1
    adc hi, x
    asl rest
    rol
    sta rest + 1
    clc
    ldy #0
    lda (ptr), y
    adc rest
    pha
    iny
    lda (ptr), y
    adc rest + 1
    sta ptr + 1
    pla
    sta ptr
    dex
    lda sign
    cmp #2
    bne :+
    dex
:   rts
@check:                 ; the index has to be below the size at Y
    sec
    lda lo, x
    sbc (ptr), y
    iny
    lda hi, x
    sbc (ptr), y
    bcs :+
    rts
:   MISTAKE no_index

small_field:            ; the array at ptr gets A sizes of 0 to 10
    pha
    ldy #2
    lda #11
    sta (ptr), y
    lda #0
    iny
    sta (ptr), y
    iny
    lda #1
    sta (ptr), y
    lda #0
    iny
    sta (ptr), y
    pla
    cmp #2
    bne new_field
    ldy #4
    lda #11
    sta (ptr), y
new_field:              ; room for the sizes of the array at ptr. Changes num, aux and rest
    ldy #2
    lda (ptr), y
    sta num
    iny
    lda (ptr), y
    sta num + 1
    iny
    lda (ptr), y
    sta aux
    iny
    lda (ptr), y
    sta aux + 1
    jsr multiply
    lda aux             ; more than 16 bits?
    ora aux + 1
    bne @full
    asl num
    rol num + 1
    bcs @full
    ldy #0
    lda fields_top
    sta (ptr), y
    clc
    adc num
    tay
    lda fields_top + 1
    adc num + 1
    bcs @full
    cmp #$80
    bcs @full
    pha
    tya
    pha
    ldy #1
    lda fields_top + 1
    sta (ptr), y
    pla
    sta fields_top
    pla
    sta fields_top + 1
    rts
@full:
    MISTAKE no_room

op_dim:                 ; slot, how many sizes, bytes for each
    FETCH_ADDRESS
    FETCH
    sta sign
    FETCH
    sty iy
    ldy #4
    lda #1
    sta (ptr), y
    lda #0
    iny
    sta (ptr), y
    lda sign
    cmp #2
    bne :+
    ldy #4
    jsr @size
:   ldy #2
    jsr @size
    jsr new_field
    ldy iy
    jmp next
@size:
    lda hi, x
    bmi :+
    clc
    lda lo, x
    adc #1
    sta (ptr), y
    iny
    lda hi, x
    adc #0
    sta (ptr), y
    dex
    rts
:   MISTAKE no_index

; ---- Where it goes on ----

op_jz:
    lda lo, x
    ora hi, x
    dex
    cmp #0
    beq op_jmp
    FETCH
    FETCH
    jmp next
op_jmp:
    FETCH
    pha
    lda (ip), y
    clc
    adc #>CODE
    sta ip + 1
    pla
    tay
    jmp next

op_gosub:
    FETCH_ADDRESS
    stx ix
    ldx gosubs
    cpx #64
    bcs @many
    tya
    sta back_y, x
    lda ip + 1
    sta back_page, x
    inc gosubs
    ldx ix
    clc
    lda ptr + 1
    adc #>CODE
    sta ip + 1
    ldy ptr
    jmp next
@many:
    MISTAKE no_way
op_return:
    ldx gosubs
    beq @none
    dex
    stx gosubs
    lda back_page, x
    sta ip + 1
    ldy back_y, x
    ldx #0
    jmp next
@none:
    MISTAKE no_gosub

op_fornext:             ; variable, limit and step, the beginning
    FETCH_ADDRESS
    FETCH
    sta num
    FETCH
    sta num + 1
    sty iy
    ldy #2
    clc
    lda (num), y
    ldy #0
    adc (ptr), y
    sta (ptr), y
    ldy #3
    lda (num), y
    ldy #1
    adc (ptr), y
    bvs @over           ; behind the largest number: the end
    sta (ptr), y
    ldy iy
    jmp op_jmp
@over:
    ldy iy
    FETCH
    FETCH
    jmp next
op_fortest:             ; variable, limit and step, the exit
    FETCH_ADDRESS
    FETCH
    sta num
    FETCH
    sta num + 1
    sty iy
    ldy #3
    lda (num), y
    bmi @down
    ldy #0              ; limit - variable has to be 0 or more
    lda (num), y
    cmp (ptr), y
    iny
    lda (num), y
    sbc (ptr), y
    jmp @signed
@down:
    ldy #0
    lda (ptr), y
    cmp (num), y
    iny
    lda (ptr), y
    sbc (num), y
@signed:
    bvc :+
    eor #$80
:   ldy iy
    cmp #0
    bpl :+
    jmp op_jmp
:   FETCH
    FETCH
    jmp next

; ---- Formulas ----

.macro TWO op, first
    dex
    first
    lda lo, x
    op lo + 1, x
    sta lo, x
    lda hi, x
    op hi + 1, x
    sta hi, x
    jmp next
.endmacro
op_add:
    TWO adc, clc
op_sub:
    TWO sbc, sec
op_and:
    TWO and, clc
op_or:
    TWO ora, clc
op_xor:
    TWO eor, clc
op_not:
    lda lo, x
    eor #$FF
    sta lo, x
    lda hi, x
    eor #$FF
    sta hi, x
    jmp next
op_abs:
    lda hi, x
    bmi op_neg
    jmp next
op_neg:
    jsr negate
    jmp next
negate:                 ; the top one
    sec
    lda #0
    sbc lo, x
    sta lo, x
    lda #0
    sbc hi, x
    sta hi, x
    rts
op_sgn:
    lda hi, x
    bmi true
    ora lo, x
    beq false
    lda #1
    bne byte
op_eq:
    dex
    lda lo, x
    cmp lo + 1, x
    bne false
    lda hi, x
    cmp hi + 1, x
    bne false
true:
    lda #$FF
    sta lo, x
    sta hi, x
    jmp next
op_ne:
    dex
    lda lo, x
    cmp lo + 1, x
    bne true
    lda hi, x
    cmp hi + 1, x
    bne true
false:
    lda #0
byte:                   ; A is the top one
    sta lo, x
    lda #0
    sta hi, x
    jmp next
op_lt:
    jsr first_less
    bmi true
    bpl false
op_ge:
    jsr first_less
    bmi false
    bpl true
op_gt:
    jsr second_less
    bmi true
    bpl false
op_le:
    jsr second_less
    bmi false
    bpl true
first_less:             ; N: it is
    dex
    lda lo, x
    cmp lo + 1, x
    lda hi, x
    sbc hi + 1, x
    bvc :+
    eor #$80
:   cmp #0
    rts
second_less:
    dex
    lda lo + 1, x
    cmp lo, x
    lda hi + 1, x
    sbc hi, x
    bvc :+
    eor #$80
:   cmp #0
    rts

op_mul:
    dex
    lda lo, x
    sta num
    lda hi, x
    sta num + 1
    lda lo + 1, x
    sta aux
    lda hi + 1, x
    sta aux + 1
    jsr multiply
    lda num
    sta lo, x
    lda num + 1
    sta hi, x
    jmp next

multiply:               ; num * aux: num, and what is above 16 bits in aux. Keeps X. The smaller number last is faster
    stx ix
    lda #0
    sta digits
    sta digits + 1
    sta digits + 2
    sta digits + 3
    sta digits + 4      ; num grows into these
    sta digits + 5
@bit:
    lda aux
    ora aux + 1
    beq @done
    lsr aux + 1
    ror aux
    bcc @none
    clc
    ldx #0
    lda digits
    adc num
    sta digits
    lda digits + 1
    adc num + 1
    sta digits + 1
    lda digits + 2
    adc digits + 4
    sta digits + 2
    lda digits + 3
    adc digits + 5
    sta digits + 3
@none:
    asl num
    rol num + 1
    rol digits + 4
    rol digits + 5
    jmp @bit
@done:
    lda digits
    sta num
    lda digits + 1
    sta num + 1
    lda digits + 2
    sta aux
    lda digits + 3
    sta aux + 1
    ldx ix
    rts

op_div:
    jsr divide_two
    lda sign
    eor sign2
    bpl :+
    jsr negate
:   jmp next
op_mod:                 ; with the sign of the first
    jsr divide_two
    lda rest
    sta lo, x
    lda rest + 1
    sta hi, x
    lda sign
    bpl :+
    jsr negate
:   jmp next
divide_two:             ; the two top ones: the result without a sign, rest, and the signs
    lda hi, x
    sta sign2
    bpl :+
    jsr negate
:   lda lo, x
    sta aux
    lda hi, x
    sta aux + 1
    ora aux
    beq @zero
    dex
    lda hi, x
    sta sign
    bpl :+
    jsr negate
:   lda lo, x
    sta num
    lda hi, x
    sta num + 1
    jsr divide
    lda num
    sta lo, x
    lda num + 1
    sta hi, x
    rts
@zero:
    MISTAKE no_zero

divide:                 ; num / aux: num and rest, without signs. Keeps X and Y
    lda #0
    sta rest
    sta rest + 1
    stx ix
    ldx #16
    lda num + 1         ; small numbers are faster
    bne @bit
    lda num
    sta num + 1
    lda #0
    sta num
    ldx #8
@bit:
    asl num
    rol num + 1
    rol rest
    rol rest + 1
    sec
    lda rest
    sbc aux
    pha
    lda rest + 1
    sbc aux + 1
    bcc @no
    sta rest + 1
    pla
    sta rest
    inc num
    bcs @more
@no:
    pla
@more:
    dex
    bne @bit
    ldx ix
    rts

op_rnd:                 ; 1 to the number
    jsr new_random
    jsr new_random
    lda lo, x
    sta aux
    lda hi, x
    sta aux + 1
    bmi @one
    ora aux
    beq @one
    lda random
    sta num
    lda random + 1
    sta num + 1
    jsr divide
    clc
    lda rest
    adc #1
    sta lo, x
    lda rest + 1
    adc #0
    sta hi, x
    jmp next
@one:
    lda #1
    jmp byte

new_random:             ; keeps X and Y
    lda random + 1
    lsr
    lda random
    ror
    eor random + 1
    sta random + 1
    ror
    eor random
    sta random
    eor random + 1
    sta random + 1
    rts

op_ticks:
    inx
:   lda ticks + 1       ; it may change in between
    sta hi, x
    lda ticks
    sta lo, x
    lda ticks + 1
    cmp hi, x
    bne :-
    and #$7F            ; never below 0
    sta hi, x
    jmp next

; ---- Gamepads ----

op_pad:
    jsr which_pad
    lda pads, y
    ldy iy
    jmp byte
op_hit:
    jsr which_pad
    lda hits, y
    ldy iy
    jmp byte
which_pad:              ; Y = 1 for the second
    sty iy
    ldy #0
    lda lo, x
    cmp #2
    bne :+
    iny
:   rts

; ---- The screen ----

picture_over:
    pha
    txa
    pha
    tya
    pha
    inc frame
    inc ticks
    bne :+
    inc ticks + 1
:   lda wanted
    beq @sound
    and #2
    beq :+
    lda #0
    sta $2003
    lda #>SPRITES
    sta $4014
:   ldx #0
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
    sta run
    sta PPU_SCROLL
    sta PPU_SCROLL
    sta wanted
    lda #$88
    sta PPU_CTRL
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

picture:                ; A = what the next picture shows. Waits for it. Keeps X and Y
    sta wanted
:   lda wanted
    bne :-
    rts

op_wait:                ; pictures
    lda lo, x
    sta num
    lda hi, x
    bmi @done
    sta num + 1
    ora num
    beq @done
    lda #0
    sta hits
    sta hits + 1
    stx ix
    sty iy
@next:
    lda #3
    jsr picture
    jsr read_pads
    jsr new_random
    lda presses
    ora hits
    sta hits
    lda presses + 1
    ora hits + 1
    sta hits + 1
    lda presses         ; when somebody presses something is by chance
    beq :+
    jsr new_random
:   lda num
    bne :+
    dec num + 1
:   dec num
    lda num
    ora num + 1
    bne @next
    ldx ix
    ldy iy
@done:
    dex
    jmp next

clear_screen:           ; the picture is off for a moment
    lda queue_end
    beq :+
    lda #1
    jsr picture
:   lda PPU_STATUS
    lda #0
    sta PPU_CTRL
    sta PPU_MASK
    sta row
    sta column
    tax
    tay
    lda #<SCREEN
    sta ptr
    lda #>SCREEN
    sta ptr + 1
    lda #$20
    jsr set_address
    ldx #4
    tya
:   sta PPU_DATA
    sta (ptr), y
    iny
    bne :-
    inc ptr + 1
    dex
    bne :-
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
op_cls:
    sty iy
    jsr clear_screen
    ldx #0
    ldy iy
    jmp next

place:                  ; row and column: ptr in SCREEN
    lda #0
    sta ptr + 1
    lda row
    asl
    asl
    asl
    asl
    rol ptr + 1
    asl
    rol ptr + 1
    ora column
    sta ptr             ; SCREEN begins with a page
    lda ptr + 1
    adc #>SCREEN
    sta ptr + 1
    rts

.assert <SCREEN = 0, error

put:                    ; the tile A at ptr, in memory and with one of the next pictures. Keeps X and Y
    stx ix
    pha
    tya
    pha
    tsx
    lda $0102, x
    ldy #0
    sta (ptr), y
    ldy queue_end
    cpy #QUEUE_FULL
    bcc :+
    lda #1
    jsr picture
    ldy #0
:   sty queue_end
    cpy #0
    beq @new
    ; right behind the last one?
    ldx run
    lda queue + 1, x
    clc
    adc queue + 2, x
    bcs @new
    cmp ptr
    bne @new
    lda ptr + 1
    sec
    sbc #>SCREEN - $20
    cmp queue, x
    bne @new
    inc queue + 2, x
    jmp @tile
@new:
    sty run
    lda ptr
    sta queue + 1, y
    lda #1
    sta queue + 2, y
    iny
    iny
    iny
@tile:
    tsx
    lda #0
    sta queue + 1, y
    lda $0102, x
    sta queue, y
    iny
    ldx run
    sec
    lda ptr + 1
    sbc #>SCREEN - $20
    sta queue, x
    sty queue_end
    pla
    tay
    pla
    ldx ix
    rts

print:                  ; A, X: a text with its length in front
    sta num
    stx num + 1
    ldy #0
    lda (num), y
    beq @done
    sta aux
@next:
    iny
    lda (num), y
    jsr letter
    cpy aux
    bne @next
@done:
    rts

letter:                 ; A, at row and column. Keeps X and Y
    pha
    jsr place
    pla
    jsr put
    inc column
    lda column
    cmp #32
    bne :+
new_line:
    lda #0
    sta column
    inc row
    lda row
    cmp #30
    bne :+
    lda #0
    sta row
:   rts

print_number:           ; num, with a sign. Changes X and Y
    lda num + 1
    bpl :+
    sec
    lda #0
    sbc num
    sta num
    lda #0
    sbc num + 1
    sta num + 1
    lda #'-'
    jsr letter
:   lda #10
    sta aux
    lda #0
    sta aux + 1
    ldy #0
@digit:
    jsr divide
    lda rest
    ora #'0'
    pha
    iny
    lda num
    ora num + 1
    bne @digit
:   pla
    jsr letter
    dey
    bne :-
    rts

op_prn:
    lda lo, x
    sta num
    lda hi, x
    sta num + 1
    dex
    stx sign
    sty iy
    jsr print_number
    ldx sign
    ldy iy
    jmp next
op_prt:
    stx sign
    sty iy
    lda lo, x
    pha
    lda hi, x
    tax
    pla
    jsr print
    ldx sign
    dex
    ldy iy
    jmp next
op_tab:                 ; to the next of the columns 8, 16, 24
    lda #' '
    jsr letter
    lda column
    and #7
    bne op_tab
    jmp next
op_crlf:
    jsr new_line
    jmp next

op_locate:              ; row, column, both from 1; 0 stays
    lda lo, x
    beq :+
    sec
    sbc #1
    and #31
    sta column
:   dex
    lda lo, x
    beq @done
    cmp #31
    bcs @done
    sec
    sbc #1
    sta row
@done:
    dex
    jmp next

at:                     ; the two top ones are column and row, both from 0. Carry when that is outside
    lda hi, x
    ora hi - 1, x
    bne @outside
    lda lo, x
    cmp #30
    bcs @outside
    lda lo - 1, x
    cmp #32
    rts
@outside:
    sec
    rts
to_place:               ; ptr for these two. Keeps the place for letters
    lda row
    pha
    lda column
    pha
    lda lo, x
    sta row
    lda lo - 1, x
    sta column
    jsr place
    pla
    sta column
    pla
    sta row
    rts

op_tile:                ; column, row, tile. Outside is nothing
    lda lo, x
    pha
    dex
    jsr at
    bcs @outside
    jsr to_place
    pla
    pha
    jsr put
@outside:
    pla
    dex
    dex
    jmp next
op_look:                ; column, row: the tile. Outside is 0
    jsr at
    lda #0
    bcs @give
    jsr to_place
    sty iy
    ldy #0
    lda (ptr), y
    ldy iy
@give:
    dex
    jmp byte

op_paint:               ; column, row, colours 0 to 3: for the 2 by 2 tiles there
    lda lo, x
    and #3
    sta aux
    dex
    jsr at
    bcs @outside
    lda lo, x           ; 8 squares of 4 by 4 tiles in a row
    lsr
    lsr
    asl
    asl
    asl
    sta ptr
    lda lo - 1, x
    lsr
    lsr
    ora ptr
    ora #$C0
    sta ptr
    lda #>SCREEN + 3
    sta ptr + 1
    lda #0
    sta sign
    lda lo, x
    and #2
    beq :+
    lda #4
    sta sign
:   lda lo - 1, x
    and #2
    ora sign
    sta sign
    stx sign2
    tax
    lda #$FC            ; the two bits of this quarter
    cpx #0
    beq @there
:   sec
    rol
    asl aux
    dex
    bne :-
@there:
    ldx sign2
    sty iy
    ldy #0
    and (ptr), y
    ora aux
    jsr put
    ldy iy
@outside:
    dex
    dex
    jmp next

; ---- What moves ----

.macro SPRITE_NUMBER    ; the top one, 1 to 64: Y, where it is in SPRITES. Others are taken modulo 64
    sty iy
    lda lo, x
    sec
    sbc #1
    asl
    asl
    tay
.endmacro

op_sprite:              ; which, x, y, picture, look: 0 to 3 are colours, + 4 mirrored, + 8 upside down, + 16 behind
    lda lo, x
    and #3
    sta aux
    lda lo, x
    and #$1C
    asl
    sta aux + 1         ; 4 -> 8, 8 -> 16, 16 -> 32
    and #$20
    ora aux
    sta aux
    lda aux + 1
    and #$18
    asl
    asl
    asl
    ora aux
    sta aux
    dex
    lda lo, x
    sta aux + 1
    dex
    lda hi, x           ; outside of the screen is nowhere
    bne @hidden
    lda lo, x
    cmp #240
    bcs @hidden
    lda hi - 1, x
    bne @hidden
    lda lo, x
    sta num
    dex
    lda lo, x
    sta num + 1
    dex
    SPRITE_NUMBER
    lda num
    beq :+              ; the chip draws it one line lower
    sec
    sbc #1
:   sta SPRITES, y
    lda aux + 1
    sta SPRITES + 1, y
    lda aux
    sta SPRITES + 2, y
    lda num + 1
    sta SPRITES + 3, y
    dex
    ldy iy
    jmp next
@hidden:
    dex
    dex
op_away:                ; which
    SPRITE_NUMBER
    lda #$F8
    sta SPRITES, y
    dex
    ldy iy
    jmp next

op_touch:               ; two sprites: do they overlap?
    SPRITE_NUMBER
    sty aux
    ldy iy
    dex
    SPRITE_NUMBER
    stx ix
    ldx aux
    lda SPRITES, x
    cmp #$F0
    bcs @no
    lda SPRITES, y
    cmp #$F0
    bcs @no
    sec
    sbc SPRITES, x
    clc
    adc #7              ; -7 to 7 -> 0 to 14
    cmp #15
    bcs @no
    lda SPRITES + 3, y
    sec
    sbc SPRITES + 3, x
    bcs :+
    cmp #$F9
    bcs @yes
    bcc @no
:   cmp #8
    bcs @no
@yes:
    ldx ix
    ldy iy
    jmp true
@no:
    ldx ix
    ldy iy
    jmp false

; ---- Colours ----

colours:                ; A colours from the stack to $3F00 + num
    sta aux
    stx sign
    sty iy
    lda queue_end       ; a run of its own
    cmp #QUEUE_FULL
    bcc :+
    lda #1
    jsr picture
:   ldy queue_end
    sty run
    lda num
    sta queue + 1, y
    lda aux
    sta queue + 2, y
    clc
    adc queue_end
    tay                 ; from the last one back
    lda #0
    sta queue + 3, y
@next:
    lda lo, x
    and #$3F
    sta queue + 2, y
    dex
    dey
    dec aux
    bne @next
    tya
    tax
    lda #$3F
    sta queue, x
    clc
    lda queue + 2, x
    adc #3
    adc queue_end
    sta queue_end
    ldx sign
    ldy iy
    rts

op_palette:             ; 0 to 7, three colours
    lda lo - 3, x
    and #7
    asl
    asl
    ora #1
    sta num
    lda #3
    jsr colours
    dex
    dex
    dex
    dex
    jmp next
op_background:
    lda #0
    sta num
    lda #1
    jsr colours
    dex
    jmp next

; ---- Sounds ----

op_music:
    stx ix
    lda lo, x
    beq @off
    lda HAS_MUSIC
    beq @done
    jsr start_music
    jmp @done
@off:
    jsr stop_music
@done:
    ldx ix
    dex
    jmp next
op_sound:               ; 1 to 7 are ready, 8 to 15 those of the game
    stx ix
    lda lo, x
    beq @done
    sec
    sbc #8
    bcs @own
    adc #7
    asl
    asl
    jsr sound
    jmp @done
@own:
    cmp #8
    bcs @done
    asl
    asl
    ldx #>EFFECTS
    jsr sound_at
@done:
    ldx ix
    dex
    jmp next

; ---- What stays ----

op_best:                ; 1 to 16
    jsr record
    lda RECORDS + 1, y
    sta hi, x
    lda RECORDS, y
    sta lo, x
    ldy iy
    jmp next
op_keep:                ; which, number
    dex
    jsr record
    lda lo + 1, x
    sta RECORDS, y
    lda hi + 1, x
    sta RECORDS + 1, y
    dex
    ldy iy
    jmp next
record:
    sty iy
    lda lo, x
    sec
    sbc #1
    and #15
    asl
    tay
    rts

; ---- Numbers in the game ----

first_data:             ; from the beginning
    lda #<(CODE + 2)
    sta data_next
    lda #>(CODE + 2)
    sta data_next + 1
    lda #0
    sta data_left
    rts

next_data:              ; to the next DATA. Zero when there is none. Changes Y
    ldy #0
    lda (data_next), y
    pha
    iny
    ora (data_next), y
    bne :+
    pla
    lda #0
    rts
:   lda (data_next), y
    clc
    adc #>CODE
    sta data + 1
    pla
    sta data
    ldy #0
    lda (data), y       ; how many
    sta data_left
    inc data
    bne :+
    inc data + 1
:   lda data_left       ; behind them is the next link
    asl
    sta data_next
    lda #0
    rol
    sta data_next + 1
    clc
    lda data
    adc data_next
    sta data_next
    lda data + 1
    adc data_next + 1
    sta data_next + 1
    lda #1
    rts

op_read:
    sty iy
@again:
    lda data_left
    bne :+
    jsr next_data
    bne @again
    MISTAKE no_data
:   dec data_left
    inx
    ldy #0
    lda (data), y
    sta lo, x
    iny
    lda (data), y
    sta hi, x
    clc
    lda data
    adc #2
    sta data
    bcc :+
    inc data + 1
:   ldy iy
    jmp next

op_restore:             ; to the first DATA behind a place
    FETCH_ADDRESS
    sty iy
    clc
    lda ptr + 1
    adc #>CODE
    sta ptr + 1
    jsr first_data
@look:
    jsr next_data
    beq @done
    lda data
    cmp ptr
    lda data + 1
    sbc ptr + 1
    bcc @look
@done:
    ldy iy
    jmp next
