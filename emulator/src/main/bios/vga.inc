; EGA and VGA part of the video services. Included by bios.asm; uses instructions of the 8086 only,
; because nothing stops anybody from putting an EGA into an XT.

%macro PORT 2               ; port, value for the register pair: low byte = index, high byte = value
    mov dx, %1
    mov ax, %2
    out dx, ax
%endmacro

; DS = 40h. Sets p_card.
find_planes:
    push es
    mov dx, 3C2h
    mov al, 63h
    out dx, al
    PORT 3C4h, 0F02h
    PORT 3C4h, 0604h
    PORT 3CEh, 0001h
    PORT 3CEh, 0003h
    PORT 3CEh, 0005h
    PORT 3CEh, 0FF08h
    PORT 3CEh, 0506h
    mov ax, 0A000h
    mov es, ax
    xor bl, bl
    mov word [es:0], 5AA5h
    cmp word [es:0], 5AA5h
    jne .done
    inc bl
    mov dx, 3CEh            ; only a VGA lets programs read its registers
    mov al, 5
    out dx, al
    in al, dx
    cmp al, 5
    jne .done
    inc bl
.done:
    mov [p_card], bl
    pop es
    test bl, bl
    ret

; ---- Modes ----
; AL = mode with bit 7 = keep the memory. Called instead of v_set_mode when p_card is set.
vga_set_mode:
    mov ah, al
    and ax, 807Fh
    push ax
    call find_mode          ; AL = mode, returns SI
    pop ax
    jnc .known
    ret
.known:
    mov [b_mode], al
    and byte [87h], 7Fh
    or [87h], ah
    push ax
    mov dx, 3DAh
    in al, dx
    mov dx, 3BAh
    in al, dx
    mov dx, 3C0h            ; picture off
    xor al, al
    out dx, al
    mov al, [cs:si+9]
    mov dx, 3C2h
    out dx, al
    mov dx, 3D4h
    mov bx, 0B800h
    test al, 1
    jnz .colour
    mov dx, 3B4h
    mov bx, 0B000h
.colour:
    mov [b_crtc], dx
    cmp byte [b_mode], 0Dh
    jb .memory
    mov bx, 0A000h
.memory:
    mov [p_video], bx
    PORT 3C4h, 0100h
    lea di, [si+5]
    mov bl, 1
    mov cx, 4
.sequencer:
    mov al, bl
    mov ah, [cs:di]
    out dx, ax
    inc bl
    inc di
    loop .sequencer
    PORT 3C4h, 0300h
    mov dx, [b_crtc]
    mov ax, 0011h           ; lift the write protection
    out dx, ax
    lea di, [si+10]
    xor bl, bl
    mov cx, 25
.crtc:
    mov al, bl
    mov ah, [cs:di]
    out dx, ax
    inc bl
    inc di
    loop .crtc
    mov dx, 3CEh
    lea di, [si+55]
    xor bl, bl
    mov cx, 9
.graphics:
    mov al, bl
    mov ah, [cs:di]
    out dx, ax
    inc bl
    inc di
    loop .graphics
    call attribute_open     ; the next byte is an index again
    mov dx, 3C0h
    lea di, [si+35]
    xor bl, bl
    mov cx, 20
.attribute:
    mov al, bl
    out dx, al
    mov al, [cs:di]
    out dx, al
    inc bl
    inc di
    loop .attribute
    mov al, 14h
    out dx, al
    xor al, al
    out dx, al
    call load_colours
    pop ax
    test ah, 80h
    jnz .kept
    push es
    mov es, [p_video]
    xor di, di
    xor ax, ax
    mov cx, 8000h
    cmp byte [b_mode], 0Dh
    jae .fill
    mov cx, 2000h
    call is_text
    jae .fill
    mov cx, 4000h
    mov ax, 0720h
.fill:
    rep stosw
    pop es
.kept:
    mov al, [cs:si]
    xor ah, ah
    mov [b_cols], ax
    mov al, [cs:si+1]
    mov [b_rows], al
    mov al, [cs:si+2]
    mov [b_height], ax
    mov ax, [cs:si+3]
    mov [b_pagesize], ax
    push ds
    pop es
    mov di, b_cursor
    xor ax, ax
    mov cx, 8
    rep stosw
    mov [b_page], al
    mov [b_pagestart], ax
    mov al, [b_mode]
    mov ah, 29h
    cmp al, 7
    ja .register
    mov bx, mode_control
    xor ah, ah
    add bx, ax
    mov ah, [cs:bx]
.register:
    mov [b_modereg], ah
    mov byte [66h], 30h
    call is_text
    jae .drawn
    mov bl, 0
    mov al, [b_height]
    call load_rom_font
    mov cx, 0607h
    call v_shape
.drawn:
    mov al, [b_height]
    call graphics_font
    xor ax, ax
    mov es, ax
    mov word [es:1Fh*4], font8 + 128*8
    mov [es:1Fh*4+2], cs
    and byte [b_equip], 0CFh
    mov al, 20h
    cmp byte [b_mode], 7
    jne .equip
    mov al, 30h
.equip:
    or [b_equip], al
    call place_cursor
    mov dx, [b_crtc]
    add dx, 6
    in al, dx
    mov dx, 3C0h            ; picture on
    mov al, 20h
    out dx, al
    ret

; AL = mode. Returns SI = its table, CF set when the card does not know it.
find_mode:
    mov si, modes_ega
    cmp byte [p_card], 1
    je .search
    test byte [89h], 80h    ; 350 lines were asked for
    jz .vga
    cmp al, 4
    jb .search
.vga:
    mov si, modes_vga
.search:
    cmp al, [cs:si]
    je .found
    cmp byte [cs:si], 0FFh
    je .missing
    add si, 3
    jmp .search
.found:
    mov si, [cs:si+1]
    clc
    ret
.missing:
    stc
    ret

; What the colour numbers of the mode mean.
load_colours:
    cmp byte [p_card], 2
    jne .done
    mov dx, 3C6h
    mov al, 0FFh
    out dx, al
    mov dx, 3C8h
    xor al, al
    out dx, al
    inc dx
    cmp byte [b_mode], 13h
    jne .sixtyfour
    push si
    mov si, palette_256
    mov cx, 768
.copy:
    cs lodsb
    out dx, al
    loop .copy
    pop si
.done:
    ret
.sixtyfour:
    xor bl, bl
.next:
    mov bh, 20h             ; the weak bit of red, 10h green, 8 blue
    mov ah, 4
.part:
    xor al, al
    test bl, ah
    jz .no_strong
    mov al, 42
.no_strong:
    push bx
    call bright_bits
    jnc .weak
    mov bh, 10h
.weak:
    test bl, bh
    jz .no_weak
    add al, 21
.no_weak:
    pop bx
    cmp ah, 2
    jne .send
    call bright_bits
    jnc .send
    push bx
    and bl, 17h
    cmp bl, 6
    pop bx
    jne .send
    mov al, 21              ; brown
.send:
    out dx, al
    shr bh, 1
    shr ah, 1
    jnz .part
    inc bl
    cmp bl, 64
    jb .next
    ret

; CF set in the modes with 200 lines, whose colours are those of a CGA with bit 4 for the bright ones.
bright_bits:
    push ax
    mov al, [b_mode]
    cmp al, 4
    jb .no
    cmp al, 7
    jb .yes
    cmp al, 0Dh
    jb .no
    cmp al, 0Fh
    jb .yes
.no:
    pop ax
    clc
    ret
.yes:
    pop ax
    stc
    ret

; ---- Fonts ----
; AL = height. Returns SI = font in the ROM.
rom_font:
    mov si, font8
    cmp al, 8
    je .done
    mov si, font14
    cmp al, 14
    je .done
    mov si, font16
.done:
    ret

; The font for characters in graphics modes. AL = height
graphics_font:
    push es
    call rom_font
    xor cx, cx
    mov es, cx
    mov [es:43h*4], si
    mov [es:43h*4+2], cs
    pop es
    ret

; AL = height, BL = block
load_rom_font:
    push ds
    push es
    push si
    call rom_font
    push cs
    pop ds
    mov cx, 256
    xor dx, dx
    mov bh, al
    call load_font
    pop si
    pop es
    pop ds
    ret

; DS:SI = font, CX = characters, DX = first one, BL = block, BH = height
load_font:
    push dx
    PORT 3C4h, 0100h
    PORT 3C4h, 0402h
    PORT 3C4h, 0704h
    PORT 3CEh, 0204h
    PORT 3CEh, 0005h
    PORT 3CEh, 0406h
    pop dx
    mov ax, 0A000h
    mov es, ax
    mov di, dx
    push cx
    mov cl, 5
    shl di, cl
    mov al, bl              ; blocks 0 to 3 are 16 KiB apart, 4 to 7 lie between them
    and al, 3
    mov cl, 6
    shl al, cl
    test bl, 4
    jz .low
    or al, 20h
.low:
    mov ah, al
    xor al, al
    add di, ax
    pop cx
    xor ah, ah
    mov al, bh
.character:
    jcxz .end
    push cx
    mov cx, ax
    push di
    rep movsb
    pop di
    add di, 32
    pop cx
    dec cx
    jmp .character
.end:
    PORT 3C4h, 0302h
    PORT 3C4h, 0304h
    PORT 3C4h, 0300h
    PORT 3CEh, 0004h
    PORT 3CEh, 1005h
    push ds
    mov ax, 40h
    mov ds, ax
    mov ax, 0E06h
    cmp byte [b_mode], 7
    jne .colour
    mov ax, 0A06h
.colour:
    pop ds
    out dx, ax
    ret

; After a font of another height was loaded: BH = height. DS = 40h
fit_rows:
    mov [b_height], bh
    mov byte [b_height+1], 0
    mov dx, [b_crtc]
    mov ax, 350
    cmp byte [p_card], 1
    je .lines
    test byte [89h], 80h
    jnz .lines
    mov ax, 400
.lines:
    xor dx, dx
    mov cl, bh
    xor ch, ch
    div cx
    push ax
    dec al
    mov [b_rows], al
    pop ax
    mul cx
    dec ax                  ; the last visible line
    mov ah, al
    mov al, 12h
    call crtc
    mov al, 9
    mov ah, bh
    dec ah
    or ah, 40h
    cmp byte [p_card], 1
    jne .height
    and ah, 1Fh
.height:
    call crtc
    mov al, [b_rows]
    inc al
    mul byte [b_cols]
    shl ax, 1
    add ax, 0FFh
    xor al, al
    mov [b_pagesize], ax
    mov cx, 0607h
    call v_shape
    jmp place_cursor

v_font:                     ; INT 10h, AH = 11h
    cmp byte [p_card], 0
    je .none
    cmp al, 30h
    je .information
    cmp al, 20h
    jae .graphics
    mov ah, al
    and ah, 0Fh
    cmp ah, 3
    je .select
    push ax
    test ah, ah
    jz .own
    mov al, 14
    cmp ah, 1
    je .rom
    mov al, 8
    cmp ah, 2
    je .rom
    mov al, 16
.rom:
    mov bh, al
    push bx
    call load_rom_font
    pop bx
    jmp .loaded
.own:
    push bx
    push ds
    mov cx, [bp+f_cx]
    mov dx, [bp+f_dx]
    mov si, [bp+f_bp]
    mov ds, [bp+f_es]
    call load_font
    pop ds
    pop bx
.loaded:
    pop ax
    test al, 10h
    jz .none
    jmp fit_rows
.none:
    ret
.select:
    mov ah, bl
    mov al, 3
    mov dx, 3C4h
    out dx, ax
    ret
.graphics:
    xor cx, cx
    mov es, cx
    cmp al, 20h
    jne .int43
    mov ax, [bp+f_bp]
    mov [es:1Fh*4], ax
    mov ax, [bp+f_es]
    mov [es:1Fh*4+2], ax
    ret
.int43:
    cmp al, 21h
    jne .int43_rom
    mov ax, [bp+f_bp]
    mov [es:43h*4], ax
    mov ax, [bp+f_es]
    mov [es:43h*4+2], ax
    mov ax, [bp+f_cx]
    jmp .rows
.int43_rom:
    mov ah, 14
    cmp al, 22h
    je .set43
    mov ah, 8
    cmp al, 23h
    je .set43
    mov ah, 16
.set43:
    mov al, ah
    push ax
    call graphics_font
    pop ax
    xor ah, ah
.rows:
    mov [b_height], ax
    mov al, 24
    cmp bl, 1
    jb .own_rows
    mov al, 13
    je .rows_known
    mov al, 24
    cmp bl, 2
    je .rows_known
    mov al, 42
    jmp .rows_known
.own_rows:
    mov al, dl
    dec al
.rows_known:
    mov [b_rows], al
    ret
.information:
    mov ax, [b_height]
    mov [bp+f_cx], ax
    mov al, [b_rows]
    mov [bp+f_dx], al
    mov ax, cs
    mov si, font14
    cmp bh, 2
    je .pointer
    cmp bh, 5
    je .pointer
    mov si, font8
    cmp bh, 3
    je .pointer
    mov si, font8 + 128*8
    cmp bh, 4
    je .pointer
    mov si, font16
    cmp bh, 6
    jae .pointer
    xor ax, ax
    mov es, ax
    mov si, 1Fh*4
    cmp bh, 0
    je .vector
    mov si, 43h*4
.vector:
    mov ax, [es:si+2]
    mov si, [es:si]
.pointer:
    mov [bp+f_bp], si
    mov [bp+f_es], ax
    ret

; ---- Colours: INT 10h, AH = 10h ----
; Opens the attribute controller for writing. Interrupts stay off until attribute_done.
attribute_open:
    push ax
    push dx
    mov dx, [b_crtc]
    add dx, 6
    in al, dx
    pop dx
    pop ax
    ret

attribute_set:              ; BL = register, BH = value
    push ax
    push dx
    call attribute_open
    mov dx, 3C0h
    mov al, bl
    out dx, al
    mov al, bh
    out dx, al
    mov al, 20h
    out dx, al
    pop dx
    pop ax
    ret

attribute_get:              ; BL = register, returns AL
    push dx
    call attribute_open
    mov dx, 3C0h
    mov al, bl
    out dx, al
    inc dx
    in al, dx
    push ax
    call attribute_open
    dec dx
    mov al, 20h
    out dx, al
    pop ax
    pop dx
    ret

v_colours:
    cmp byte [p_card], 0
    je .none
    cmp al, 0
    je .one
    cmp al, 1
    je .border
    cmp al, 2
    je .all
    cmp al, 3
    je .blink
    cmp byte [p_card], 2
    jne .none
    cmp al, 7
    je .read_one
    cmp al, 9
    je .read_all
    cmp al, 10h
    je .set_colour
    cmp al, 12h
    je .set_block
    cmp al, 15h
    je .get_colour
    cmp al, 17h
    jne .none
    jmp .get_block
.none:
    ret
.one:
    jmp attribute_set
.border:
    mov bl, 11h
    jmp attribute_set
.all:
    mov si, dx
    mov es, [bp+f_es]
    xor bl, bl
.all_next:
    mov bh, [es:si]
    call attribute_set
    inc si
    inc bl
    cmp bl, 16
    jb .all_next
    mov bh, [es:si]
    mov bl, 11h
    jmp attribute_set
.blink:
    mov bh, bl
    mov bl, 10h
    cmp byte [p_card], 2
    jne .blink_ega
    call attribute_get
    and al, 0F7h
    jmp .blink_bit
.blink_ega:
    mov al, 0
.blink_bit:
    test bh, 1
    jz .blink_set
    or al, 8
.blink_set:
    mov bh, al
    jmp attribute_set
.read_one:
    call attribute_get
    mov [bp+f_bx+1], al
    ret
.read_all:
    mov di, dx
    mov es, [bp+f_es]
    xor bl, bl
.read_next:
    call attribute_get
    stosb
    inc bl
    cmp bl, 16
    jb .read_next
    mov bl, 11h
    call attribute_get
    stosb
    ret
.set_colour:
    mov ah, dh
    mov dx, 3C8h
    mov al, bl
    out dx, al
    inc dx
    mov al, ah
    out dx, al
    mov al, ch
    out dx, al
    mov al, cl
    out dx, al
    ret
.set_block:                 ; BX = first, CX = how many, ES:DX
    mov si, dx
    mov es, [bp+f_es]
    mov dx, 3C8h
    mov al, bl
    out dx, al
    inc dx
    mov ax, cx
    shl cx, 1
    add cx, ax
    jcxz .set_end
.set_next:
    mov al, [es:si]
    inc si
    out dx, al
    loop .set_next
.set_end:
    ret
.get_colour:
    mov dx, 3C7h
    mov al, bl
    out dx, al
    inc dx
    inc dx
    in al, dx
    mov [bp+f_dx+1], al
    in al, dx
    mov [bp+f_cx+1], al
    in al, dx
    mov [bp+f_cx], al
    ret
.get_block:
    mov di, dx
    mov es, [bp+f_es]
    mov dx, 3C7h
    mov al, bl
    out dx, al
    inc dx
    inc dx
    mov ax, cx
    shl cx, 1
    add cx, ax
    jcxz .got
.get_next:
    in al, dx
    stosb
    loop .get_next
.got:
    ret

v_select:                   ; INT 10h, AH = 12h
    cmp byte [p_card], 0
    je .none
    cmp bl, 10h
    jne .vga_only
    mov word [bp+f_bx], 3   ; colour, 256 KiB
    cmp byte [b_mode], 7
    jne .colour
    mov byte [bp+f_bx+1], 1
.colour:
    mov word [bp+f_cx], 9
.none:
    ret
.vga_only:
    cmp byte [p_card], 2
    jne .none
    cmp bl, 30h
    jb .none
    cmp bl, 36h
    ja .none
    jne .supported
    mov ah, al              ; stop or start the picture
    mov cl, 5
    shl ah, cl
    and ah, 20h
    or ah, 1
    mov al, 1
    mov dx, 3C4h
    out dx, ax
.supported:
    cmp bl, 30h
    jne .yes
    and byte [89h], 7Fh
    cmp al, 1               ; lines of text modes: 0 = 200, 1 = 350, 2 = 400
    jne .yes
    or byte [89h], 80h
.yes:
    mov byte [bp+f_ax], 12h
    ret

v_display:                  ; INT 10h, AH = 1Ah
    cmp byte [p_card], 2
    jne .none
    test al, al
    jnz .ok
    mov word [bp+f_bx], 8   ; VGA with a colour monitor
.ok:
    mov byte [bp+f_ax], 1Ah
.none:
    ret

vga_palette:                ; INT 10h, AH = 0Bh
    test bh, bh
    jnz .choose
    mov bh, bl
    test bh, 8
    jz .dark
    and bh, 7
    or bh, 10h
.dark:
    xor bl, bl
    call attribute_set
    mov bl, 11h
    jmp attribute_set
.choose:
    mov bh, 13h
    test bl, 1
    jnz .set
    mov bh, 12h
.set:
    mov bl, 1
.next:
    call attribute_set
    add bh, 2
    inc bl
    cmp bl, 4
    jb .next
    ret

; ---- Drawing in graphics modes ----
; CF set when the mode is one we can draw text in: 0Dh to 13h
can_draw:
    cmp byte [b_mode], 0Dh
    cmc
    ret

; DH = row, DL = column, BH = page. Returns ES:DI and SI = bytes per line.
g_address:
    push ax
    push bx
    push dx
    mov ax, 0A000h
    mov es, ax
    mov si, [b_cols]
    cmp byte [b_mode], 13h
    jne .lines
    mov si, 320
.lines:
    mov al, dh
    mul byte [b_height]
    push dx
    mul si
    mov di, ax
    pop dx
    pop dx
    push dx
    xor dh, dh
    cmp byte [b_mode], 13h
    jne .column
    shl dx, 1
    shl dx, 1
    shl dx, 1
.column:
    add di, dx
    mov bl, bh
    xor bh, bh
    mov ax, [b_pagesize]
    mul bx
    add di, ax
    pop dx
    pop bx
    pop ax
    ret

; AL = character, BL = colour (bit 7 = XOR), BH = page, DH:DL = place
g_character:
    push ax
    push bx
    push cx
    push dx
    push si
    push di
    push ds
    push es
    call g_address
    mov cx, [b_height]
    push ax
    xor ax, ax
    mov ds, ax
    mov dx, [43h*4]
    mov ds, [43h*4+2]
    pop ax
    push si
    mov ah, cl
    mul ah
    mov si, ax
    add si, dx              ; DS:SI = glyph
    pop dx                  ; bytes per line
    push ds
    mov ax, 40h
    mov ds, ax
    cmp byte [b_mode], 13h
    pop ds
    je .bytes
    push dx
    test bl, 80h
    jnz .xor
    PORT 3C4h, 0F02h
    jmp .planes
.xor:
    PORT 3CEh, 1803h
.planes:
    pop dx
.line:
    push dx
    test bl, 80h
    jnz .no_paper
    PORT 3C4h, 0F02h
    mov byte [es:di], 0
.no_paper:
    mov dx, 3C4h
    mov al, 2
    mov ah, bl
    and ah, 0Fh
    out dx, ax
    lodsb
    mov ah, [es:di]         ; fill the latches
    mov [es:di], al
    pop dx
    add di, dx
    loop .line
    PORT 3C4h, 0F02h
    PORT 3CEh, 0003h
    jmp .done
.bytes:
    push cx
    lodsb
    mov ah, al
    mov cx, 8
    push di
.pixel:
    shl ah, 1
    mov al, bl
    jc .ink
    xor al, al
.ink:
    stosb
    loop .pixel
    pop di
    add di, dx
    pop cx
    loop .bytes
.done:
    pop es
    pop ds
    pop di
    pop si
    pop dx
    pop cx
    pop bx
    pop ax
    ret

; Like v_scroll: AL lines, AH = 6 up or 7 down, BH colour, CX top left, DX bottom right
g_scroll:
    push ds
    push bp
    mov bp, sp
    sub sp, 12
    ; [bp-2] bytes per line, [bp-4] bytes to copy, [bp-6] lines to copy, [bp-8] lines to fill,
    ; [bp-10] distance in bytes, [bp-12] colour
    mov [bp-12], bh
    push ax
    mov al, dh
    sub al, ch
    inc al
    mul byte [b_height]
    mov [bp-6], ax          ; height of the window in lines
    pop ax
    push ax
    mul byte [b_height]
    test ax, ax
    jz .clear
    cmp ax, [bp-6]
    jb .some
.clear:
    mov ax, [bp-6]
.some:
    mov [bp-8], ax
    sub [bp-6], ax
    push dx
    mov al, dl
    sub al, cl
    inc al
    xor ah, ah
    cmp byte [b_mode], 13h
    jne .width
    shl ax, 1
    shl ax, 1
    shl ax, 1
.width:
    mov [bp-4], ax
    pop dx
    pop ax
    push ax
    mov bh, [b_page]
    cmp ah, 7
    je .last
    mov dx, cx
    call g_address
    jmp .address
.last:                      ; begin with the last line
    mov dl, cl
    inc dh
    call g_address
    sub di, si
.address:
    mov [bp-2], si
    mov ax, [bp-8]
    mul si
    mov [bp-10], ax
    pop ax
    cmp ah, 7
    jne .up
    neg word [bp-2]
    neg word [bp-10]
.up:
    push es
    mov bl, [b_mode]
    pop ds
    PORT 3C4h, 0F02h
    cmp bl, 13h
    je .copy
    PORT 3CEh, 0105h
.copy:
    cmp word [bp-6], 0
    je .fill
    mov si, di
    add si, [bp-10]
    push di
    mov cx, [bp-4]
    rep movsb
    pop di
    add di, [bp-2]
    dec word [bp-6]
    jmp .copy
.fill:
    cmp bl, 13h
    je .fill_line
    PORT 3CEh, 0205h        ; a colour in each byte
.fill_line:
    cmp word [bp-8], 0
    je .end
    push di
    mov cx, [bp-4]
    mov al, [bp-12]
    cmp bl, 13h
    je .store
    and al, 0Fh
.store:
    rep stosb
    pop di
    add di, [bp-2]
    dec word [bp-8]
    jmp .fill_line
.end:
    cmp bl, 13h
    je .done
    PORT 3CEh, 0005h
.done:
    mov sp, bp
    pop bp
    pop ds
    ret

; CX = column, DX = line, BH = page. Returns ES:DI, AH = bit
g_pixel:
    mov ax, 0A000h
    mov es, ax
    push dx
    mov ax, 320
    cmp byte [b_mode], 13h
    je .line
    mov ax, [b_cols]
.line:
    mul dx
    mov di, ax
    mov al, bh
    xor ah, ah
    mul word [b_pagesize]
    add di, ax
    pop dx
    cmp byte [b_mode], 13h
    jne .planes
    add di, cx
    ret
.planes:
    push cx
    mov ax, cx
    shr ax, 1
    shr ax, 1
    shr ax, 1
    add di, ax
    and cl, 7
    mov ah, 80h
    shr ah, cl
    pop cx
    ret

v_put_pixel:                ; INT 10h, AH = 0Ch
    call can_draw
    jc .draw
    ret
.draw:
    mov bl, al
    call g_pixel
    cmp byte [b_mode], 13h
    je .byte
    mov dx, 3CEh
    mov al, 8
    out dx, ax
    test bl, 80h
    jz .replace
    mov ax, 1803h
    out dx, ax
.replace:
    mov ax, 0205h
    out dx, ax
    mov al, [es:di]
    mov [es:di], bl
    mov ax, 0005h
    out dx, ax
    mov ax, 0003h
    out dx, ax
    mov ax, 0FF08h
    out dx, ax
    ret
.byte:
    mov [es:di], bl
    ret

v_get_pixel:                ; INT 10h, AH = 0Dh
    call can_draw
    jc .draw
    ret
.draw:
    call g_pixel
    mov al, [es:di]
    cmp byte [b_mode], 13h
    je .got
    mov bh, ah
    xor bl, bl
    mov dx, 3CEh
    mov ax, 0304h
.plane:
    out dx, ax
    shl bl, 1
    test [es:di], bh
    jz .clear
    inc bl
.clear:
    dec ah
    jns .plane
    mov ax, 0004h
    out dx, ax
    mov al, bl
.got:
    mov [bp+f_ax], al
    ret

; ---- Tables ----
; columns, rows - 1, height of a character, bytes per page, sequencer 1 to 4, miscellaneous, CRTC 0 to 24,
; attributes 0 to 19, graphics 0 to 8: the numbers of the original cards
%define COLOURS_16 0, 1, 2, 3, 4, 5, 14h, 7, 38h, 39h, 3Ah, 3Bh, 3Ch, 3Dh, 3Eh, 3Fh
%define COLOURS_CGA 0, 1, 2, 3, 4, 5, 6, 7, 10h, 11h, 12h, 13h, 14h, 15h, 16h, 17h

modes_vga:
    db 0
    dw m_text40
    db 1
    dw m_text40
    db 2
    dw m_text80
    db 3
    dw m_text80
    db 7
    dw m_mono
modes_both:
    db 4
    dw m_cga4
    db 5
    dw m_cga4
    db 6
    dw m_cga6
    db 0Dh
    dw m_0d
    db 0Eh
    dw m_0e
    db 0Fh
    dw m_0f
    db 10h
    dw m_10
    db 11h
    dw m_11
    db 12h
    dw m_12
    db 13h
    dw m_13
    db 0FFh
modes_ega:
    db 0
    dw e_text40
    db 1
    dw e_text40
    db 2
    dw e_text80
    db 3
    dw e_text80
    db 4
    dw e_cga4
    db 5
    dw e_cga4
    db 6
    dw e_cga6
    db 0Dh
    dw e_0d
    db 0Eh
    dw e_0e
    db 0Fh
    dw m_0f
    db 10h
    dw m_10
    db 0FFh

m_text40: db 40, 24, 16
    dw 800h
    db 8, 3, 0, 2, 67h
    db 2Dh, 27h, 28h, 90h, 2Bh, 0A0h, 0BFh, 1Fh, 0, 4Fh, 0Dh, 0Eh, 0, 0, 0, 0, 9Ch, 8Eh, 8Fh, 14h, 1Fh, 96h, 0B9h, 0A3h, 0FFh
    db COLOURS_16, 0Ch, 0, 0Fh, 8
    db 0, 0, 0, 0, 0, 10h, 0Eh, 0, 0FFh
m_text80: db 80, 24, 16
    dw 1000h
    db 0, 3, 0, 2, 67h
    db 5Fh, 4Fh, 50h, 82h, 55h, 81h, 0BFh, 1Fh, 0, 4Fh, 0Dh, 0Eh, 0, 0, 0, 0, 9Ch, 8Eh, 8Fh, 28h, 1Fh, 96h, 0B9h, 0A3h, 0FFh
    db COLOURS_16, 0Ch, 0, 0Fh, 8
    db 0, 0, 0, 0, 0, 10h, 0Eh, 0, 0FFh
m_mono: db 80, 24, 16
    dw 1000h
    db 0, 3, 0, 3, 66h
    db 5Fh, 4Fh, 50h, 82h, 55h, 81h, 0BFh, 1Fh, 0, 4Fh, 0Dh, 0Eh, 0, 0, 0, 0, 9Ch, 8Eh, 8Fh, 28h, 0Fh, 96h, 0B9h, 0A3h, 0FFh
    db 0, 7, 7, 7, 7, 7, 7, 7, 38h, 3Fh, 3Fh, 3Fh, 3Fh, 3Fh, 3Fh, 3Fh, 0Eh, 0, 0Fh, 8
    db 0, 0, 0, 0, 0, 10h, 0Ah, 0, 0FFh
e_text40: db 40, 24, 14
    dw 800h
    db 8, 3, 0, 2, 0A7h
    db 2Dh, 27h, 28h, 90h, 2Bh, 0A0h, 0BFh, 1Fh, 0, 4Dh, 0Bh, 0Ch, 0, 0, 0, 0, 83h, 85h, 5Dh, 14h, 1Fh, 63h, 0BAh, 0A3h, 0FFh
    db COLOURS_16, 0Ch, 0, 0Fh, 8
    db 0, 0, 0, 0, 0, 10h, 0Eh, 0, 0FFh
e_text80: db 80, 24, 14
    dw 1000h
    db 0, 3, 0, 2, 0A7h
    db 5Fh, 4Fh, 50h, 82h, 55h, 81h, 0BFh, 1Fh, 0, 4Dh, 0Bh, 0Ch, 0, 0, 0, 0, 83h, 85h, 5Dh, 28h, 1Fh, 63h, 0BAh, 0A3h, 0FFh
    db COLOURS_16, 0Ch, 0, 0Fh, 8
    db 0, 0, 0, 0, 0, 10h, 0Eh, 0, 0FFh

%macro MODE200 2            ; name prefix, 1 for the VGA with its doubled lines
%{1}cga4: db 40, 24, 8
    dw 4000h
    db 9, 3, 0, 2, 63h
    db 2Dh, 27h, 28h, 90h, 2Bh, 80h, 0BFh, 11h+0Eh*%2, 0, 41h+80h*%2, 0, 0, 0, 0, 0, 0, 9Ch, 8Eh, 0C7h-38h*%2, 14h, 0, 96h, 0B9h, 0A2h, 0FFh
    db 0, 13h, 15h, 17h, 2, 4, 6, 7, 10h, 11h, 12h, 13h, 14h, 15h, 16h, 17h, 1, 0, 3, 0
    db 0, 0, 0, 0, 0, 30h, 0Fh, 0, 0FFh
%{1}cga6: db 80, 24, 8
    dw 4000h
    db 1, 1, 0, 6, 63h
    db 5Fh, 4Fh, 50h, 82h, 54h, 80h, 0BFh, 11h+0Eh*%2, 0, 41h+80h*%2, 0, 0, 0, 0, 0, 0, 9Ch, 8Eh, 0C7h-38h*%2, 28h, 0, 96h, 0B9h, 0C2h, 0FFh
    db 0, 17h, 17h, 17h, 17h, 17h, 17h, 17h, 17h, 17h, 17h, 17h, 17h, 17h, 17h, 17h, 1, 0, 1, 0
    db 0, 0, 0, 0, 0, 0, 0Dh, 0, 0FFh
%{1}0d: db 40, 24, 8
    dw 2000h
    db 9, 0Fh, 0, 6, 63h
    db 2Dh, 27h, 28h, 90h, 2Bh, 80h, 0BFh, 11h+0Eh*%2, 0, 40h+80h*%2, 0, 0, 0, 0, 0, 0, 9Ch, 8Eh, 0C7h-38h*%2, 14h, 0, 96h, 0B9h, 0E3h, 0FFh
    db COLOURS_CGA, 1, 0, 0Fh, 0
    db 0, 0, 0, 0, 0, 0, 5, 0Fh, 0FFh
%{1}0e: db 80, 24, 8
    dw 4000h
    db 1, 0Fh, 0, 6, 63h
    db 5Fh, 4Fh, 50h, 82h, 54h, 80h, 0BFh, 11h+0Eh*%2, 0, 40h+80h*%2, 0, 0, 0, 0, 0, 0, 9Ch, 8Eh, 0C7h-38h*%2, 28h, 0, 96h, 0B9h, 0E3h, 0FFh
    db COLOURS_CGA, 1, 0, 0Fh, 0
    db 0, 0, 0, 0, 0, 0, 5, 0Fh, 0FFh
%endmacro
    MODE200 m_, 1
    MODE200 e_, 0

m_0f: db 80, 24, 14
    dw 8000h
    db 1, 0Fh, 0, 6, 0A3h
    db 5Fh, 4Fh, 50h, 82h, 54h, 80h, 0BFh, 1Fh, 0, 40h, 0, 0, 0, 0, 0, 0, 83h, 85h, 5Dh, 28h, 0Fh, 63h, 0BAh, 0E3h, 0FFh
    db 0, 7, 0, 0, 38h, 38h, 0, 0, 0, 7, 0, 0, 0, 38h, 0, 0, 1, 0, 5, 0
    db 0, 0, 0, 0, 0, 0, 5, 5, 0FFh
m_10: db 80, 24, 14
    dw 8000h
    db 1, 0Fh, 0, 6, 0A3h
    db 5Fh, 4Fh, 50h, 82h, 54h, 80h, 0BFh, 1Fh, 0, 40h, 0, 0, 0, 0, 0, 0, 83h, 85h, 5Dh, 28h, 0Fh, 63h, 0BAh, 0E3h, 0FFh
    db COLOURS_16, 1, 0, 0Fh, 0
    db 0, 0, 0, 0, 0, 0, 5, 0Fh, 0FFh
m_11: db 80, 29, 16
    dw 0A000h
    db 1, 0Fh, 0, 6, 0E3h
    db 5Fh, 4Fh, 50h, 82h, 54h, 80h, 0Bh, 3Eh, 0, 40h, 0, 0, 0, 0, 0, 0, 0EAh, 8Ch, 0DFh, 28h, 0, 0E7h, 4, 0C3h, 0FFh
    db 0, 3Fh, 3Fh, 3Fh, 3Fh, 3Fh, 3Fh, 3Fh, 3Fh, 3Fh, 3Fh, 3Fh, 3Fh, 3Fh, 3Fh, 3Fh, 1, 0, 0Fh, 0
    db 0, 0, 0, 0, 0, 0, 5, 1, 0FFh
m_12: db 80, 29, 16
    dw 0A000h
    db 1, 0Fh, 0, 6, 0E3h
    db 5Fh, 4Fh, 50h, 82h, 54h, 80h, 0Bh, 3Eh, 0, 40h, 0, 0, 0, 0, 0, 0, 0EAh, 8Ch, 0DFh, 28h, 0, 0E7h, 4, 0E3h, 0FFh
    db COLOURS_16, 1, 0, 0Fh, 0
    db 0, 0, 0, 0, 0, 0, 5, 0Fh, 0FFh
m_13: db 40, 24, 8
    dw 0
    db 1, 0Fh, 0, 0Eh, 63h
    db 5Fh, 4Fh, 50h, 82h, 54h, 80h, 0BFh, 1Fh, 0, 41h, 0, 0, 0, 0, 0, 0, 9Ch, 8Eh, 8Fh, 28h, 40h, 96h, 0B9h, 0A3h, 0FFh
    db 0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 41h, 0, 0Fh, 0
    db 0, 0, 0, 0, 0, 40h, 5, 0Fh, 0FFh

%include "src/main/bios/palette.inc"
font8:  incbin "src/main/resources/tactcraft/emulator/font_8x8.bin"
font14: incbin "src/main/resources/tactcraft/emulator/font_8x14.bin"
font16: incbin "src/main/resources/tactcraft/emulator/font_8x16.bin"
