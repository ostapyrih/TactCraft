; What every game for the pocket console begins with. Assembled by sdasgb (package sdcc).
        .module start
        .globl  _main, _frames, _shown, _queued, _queue, _linked
        .area   _HEADER (ABS)
        .org    0x40
        jp      picture
        .org    0x58
        jp      cable
        .org    0x100
        nop
        jp      begin

        .org    0x150
begin:  di
        ld      sp, #0xE000
        xor     a, a
        ld      hl, #0xC000
        ld      bc, #0x1F00             ; not the return address, there is none
clear:  ld      (hl+), a
        dec     c
        jr      NZ, clear
        dec     b
        jr      NZ, clear
        ld      c, #0x80                ; the copying of sprites works only from the fast memory
        ld      b, #10
        ld      hl, #copy
fast:   ld      a, (hl+)
        ldh     (c), a
        inc     c
        dec     b
        jr      NZ, fast
        call    _main
stop:   jr      stop

copy:   ld      a, #0xC0
        ldh     (0x46), a
        ld      a, #40
again:  dec     a
        jr      NZ, again
        ret

; At the end of each picture: sprites, then at most 16 tiles that have changed.
picture:
        push    af
        push    bc
        push    de
        push    hl
        call    0xFF80
        ld      a, (_queued)
        or      a, a
        jr      Z, none
        ld      b, a
        ld      hl, #_queue
next:   ld      a, (hl+)
        ld      e, a
        ld      a, (hl+)
        ld      d, a
        ld      a, #1                   ; how it looks, in the other bank of a console with colours
        ldh     (0x4F), a
        ld      a, (hl+)
        ld      (de), a
        xor     a, a
        ldh     (0x4F), a
        ld      a, (hl+)
        ld      (de), a
        dec     b
        jr      NZ, next
        xor     a, a
        ld      (_queued), a
none:   ld      hl, #_frames
        inc     (hl)
        ld      hl, #_shown
        ld      (hl), #1
        pop     hl
        pop     de
        pop     bc
        pop     af
        reti

cable:  push    af
        ld      a, #1
        ld      (_linked), a
        pop     af
        reti

        .area   _HOME
        .area   _CODE
        .area   _INITIALIZER
        .area   _DATA
        .area   _INITIALIZED
        .area   _BSS
