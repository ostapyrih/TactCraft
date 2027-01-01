; VIKNA: a graphical shell for DOS. "Vikna" is Ukrainian for "windows".
; There are three versions of it. Pocket Vikna 1.0 is for a palmtop: two colours, and a pen in place of a mouse. Vikna 2.1 is for a 286: 16 colours with an EGA or VGA card, two with a CGA card, and
; characters on a green screen. Vikna 3.1 is for a 386 with a VGA card.
; Usage: VIKNA    F1 shows the keys. For a mouse start MOUSE before it.
;
; Programs with windows of their own ask it to draw them, through interrupt 63h: see the end of the code, and VIKNA.INC.
; Files, small windows and starting programs are in shell.inc. An attribute in `cells` is a style; with TILE the
; character is a part of a picture, and 10h more of its number. Otherwise the upper bits draw the edges of a button.
; Build with emulator/tools/build_dos.sh, which defines VERSION.

cpu 8086
org 100h

%ifndef VERSION
%define VERSION 2
%endif
%if VERSION = 1
%define KEEP_ITEMS
%define SELF 'Pocket Vikna'
%else
%define SELF 'Vikna'
%endif
%define SELF_NAME 'VIKNA'
%define LEAVING 'This will end your Vikna session. Go to DOS?'
%define PICTURES
%define POINTER
%define CELLS [cell_count]
MAX_CELLS   equ 80*30       ; both versions have 30 rows with VGA
CLOCK_AT    equ 62
COLUMNS     equ 6           ; pictures in a row
CELL_WIDTH  equ 13
CELL_HEIGHT equ 5

MENU        equ 2           ; more styles
DESK        equ 4
DESK_TEXT   equ 5
STATUS      equ 6
DESK_TILE   equ 10
RED         equ 12          ; from here on, see `api`
CANVAS      equ 14
%if VERSION = 3
DESK_ICON   equ TILE
DESK_NAME   equ PAPER
%else
DESK_ICON   equ DESK_TILE
DESK_NAME   equ DESK_TEXT
%endif

ON_TEXT     equ 0           ; kinds of screens
ON_CGA      equ 1
ON_EGA      equ 2
ON_VGA      equ 3

GAUGE       equ 2D0h        ; the battery of a palmtop, see BATTERY.ASM
PEN         equ 2D8h        ; and its pen: always 9Eh, taps since the last look, x (2 bytes), y, 1 while it touches

ZONES       equ 48
CLICK_LINE  equ 200h        ; what a click means, besides keys
CLICK_ITEM  equ 300h
CLICK_NONE  equ 1FFh
REMINDER    equ 1FEh        ; no click: something in DATEBOOK.TXT is due

start:
    cld
    call check_computer
    mov sp, stack_top
    mov bx, memory_end
    call resize
    mov dx, text_little
    jc refuse
    mov dx, ignore
    mov ax, 2523h
    int 21h
    mov dx, critical
    mov ax, 2524h
    int 21h
    mov byte [guest], 0
    mov byte [painter+3], 0
    mov byte [mouse], 0
    mov byte [at_home], 0
    mov byte [zones], 0
    call time_now
    mov si, due_now
    call set_checked
    call find_home
    call load_settings
    call open_screen
    call splash
    call load_desktop

main:
    call draw_all
    call flush
    mov byte [at_home], 1
    call get_key
    mov byte [at_home], 0
    cmp ax, REMINDER
    je .remind
    call obey
    jmp main
.remind:
    call remind
    jmp main

; ---- The first picture. A key or three seconds end it. ----

splash:
    mov di, cells
    mov cx, MAX_CELLS
    mov ax, PAPER*256+' '
    rep stosw
    mov si, splash_text
    mov dh, [last_row]
    sub dh, 8
.line:
    lodsb                   ; the column
    test al, al
    jz .written
    mov dl, al
    call locate
    mov ah, PAPER
    call put
    inc dh
    inc dh
    jmp .line
.written:
    call flush
%if VERSION > 1
    cmp byte [kind], ON_EGA
    jb .wait
    call draw_window
%endif
.wait:
    push ds
    mov ax, 40h
    mov ds, ax
    mov bx, [6Ch]
    pop ds
.look:
    mov ah, 1
    int 16h
    jnz .key
    hlt
    push ds
    mov ax, 40h
    mov ds, ax
    mov ax, [6Ch]
    pop ds
    sub ax, bx
    cmp ax, 55
    jb .look
    jmp .done
.key:
    xor ah, ah
    int 16h
.done:
    jmp forget_screen

%if VERSION > 1
draw_window:                 ; a window with four coloured panes
    push es
    mov es, [screen]
    mov dx, 3CEh
    mov ax, 0F01h           ; the card fills whole bytes with one colour
    out dx, ax
    mov ax, 0FF08h
    out dx, ax
    mov si, panes
.next:
    lodsw                   ; colour; 0FFFFh ends the list
    cmp ax, 0FFFFh
    je .done
    mov ah, al
    mov al, 0
    out dx, ax
    lodsw                   ; the first line
    mov cx, 80
    push dx
    mul cx
    pop dx
    mov di, ax
    lodsw                   ; the first byte in it
    add di, ax
    lodsw                   ; width
    mov bx, ax
    lodsw                   ; height
.row:
    mov cx, bx
    push ax
    push di
    rep stosb
    pop di
    pop ax
    add di, 80
    dec ax
    jnz .row
    jmp .next
.done:
    mov ax, 1               ; as it was
    out dx, ax
    mov ax, 0
    out dx, ax
    pop es
    ret

panes:                      ; colour, line, byte, width, height
    dw 0, 40, 30, 20, 160
    dw 12, 48, 31, 8, 68, 9, 124, 31, 8, 68         ; red over blue
    dw 10, 48, 41, 8, 68, 14, 124, 41, 8, 68        ; green over yellow
    dw 7, 112, 38, 1, 16, 7, 112, 41, 1, 16         ; handles
    dw 0FFFFh

%endif

check_computer:
%if VERSION = 1
    mov dx, GAUGE
    in al, dx
    cmp al, 0B7h
    mov dx, text_old
    jne refuse
    ret
%else
    pushf
    pop ax
    and ax, 0FFFh
    push ax
    popf
    pushf
    pop ax
    and ax, 0F000h
    cmp ax, 0F000h          ; an 8088 cannot clear these
    mov dx, text_old
    je refuse
%if VERSION = 3
    pushf
    pop ax
    or ax, 7000h
    push ax
    popf
    pushf
    pop ax
    test ax, 7000h          ; and a 286 cannot set them
    jz refuse
    mov ax, 1A00h
    int 10h
    cmp al, 1Ah
    mov dx, text_no_vga
    jne refuse
%endif
    ret
%endif
refuse:
    mov ah, 9
    int 21h
    mov ax, 4C01h
    int 21h

; ---- Keys and clicks ----

get_key:                    ; AX = the character, or 100h + the number of a key that has none, or a click. Shows the time meanwhile.
    mov ah, 1
    int 16h
    jnz .key
    call look_at_mouse
    jnc .done
    hlt
    push ds
    mov ax, 40h
    mov ds, ax
    mov ax, [6Ch]
    pop ds
    sub ax, [last_look]
    cmp ax, 36
    jb get_key
    add [last_look], ax
    cmp byte [guest], 0     ; that is no place for a clock
    jne get_key
%if VERSION = 1
    call draw_battery
%endif
    call draw_clock
    call flush
    cmp byte [at_home], 0   ; not in the middle of something else
    je get_key
    call look_for_dates
    jc get_key
    mov ax, REMINDER
    ret
.key:
    xor ah, ah
    int 16h
    test al, al
    jz .special
    cmp al, 0E0h
    je .special
    xor ah, ah
.done:
    ret
.special:
    mov al, ah
    mov ah, 1
    ret

obey:                       ; AX = key or click
    cmp ax, CLICK_ITEM
    jae click_item
    mov si, keys
.next:
    cmp word [si], 0
    je .letter
    cmp [si], ax
    je .do
    add si, 4
    jmp .next
.do:
    jmp [si+2]
.letter:
    test ah, ah
    jnz .done
    jmp find_letter
.done:
    ret

keys:
    dw 14Bh, go_left, 14Dh, go_right, 148h, go_up, 150h, go_down, 147h, go_home, 14Fh, go_end
    dw 149h, go_page_up, 151h, go_page_down, 13, open_item, 27, show_desktop, 8, go_out, ' ', mark
    dw 13Bh, help, 13Ch, run_line, 13Dh, print_file, 13Eh, edit_file, 13Fh, copy_items, 140h, move_items
    dw 141h, new_folder, 142h, delete_items, 153h, delete_items, 143h, look_again, 144h, menu_bar
    dw 121h, menu_file, 120h, menu_disk, 113h, menu_programs, 131h, menu_network, 123h, menu_help, 12Dh, leave
    dw 0

go_left:
    mov ax, -1
    jmp go
go_right:
    mov ax, 1
    jmp go
go_up:
    mov ax, -COLUMNS
    jmp go
go_down:
    mov ax, COLUMNS
    jmp go
click_item:                 ; the second click opens it
    sub ax, CLICK_ITEM
%if VERSION = 1             ; the first one on the desktop, and in a folder any on what is chosen
    cmp ax, [chosen]
    je .tapped
    call choose
    cmp byte [in_folder], 0
    je .tapped
    ret
.tapped:
    jmp open_item
%else
    mov bx, [last_click]
    push ds
    mov dx, 40h
    mov ds, dx
    mov dx, [6Ch]
    pop ds
    mov [last_click], dx
    cmp ax, [chosen]
    jne .choose
    sub dx, bx
    cmp dx, 10
    jb .open
.choose:
    call choose
    cmp byte [clicks], 2
    jae .open
    ret
.open:
    sub word [last_click], 10
    jmp open_item
%endif

; ---- Menus ----

menu_bar:
menu_file:
    mov al, 0
    jmp menu
menu_disk:
    mov al, 1
    jmp menu
menu_programs:
    mov al, 2
    jmp menu
menu_network:
    mov al, 3
    jmp menu
menu_help:
    mov al, 4
menu:
    mov [menu_now], al
.open:
    mov byte [line_now], 0
.draw:
    call draw_all
    call draw_menu
    call flush
    call get_key
    cmp ax, CLICK_NONE      ; beside the menu
    je .close
    cmp ax, CLICK_ITEM
    jae .close
    cmp ax, CLICK_LINE
    jae .click
    mov si, menu_keys
.title:
    cmp ax, [si]
    je .open_it
    inc si
    inc si
    cmp si, menu_keys.end
    jb .title
    cmp ax, 27
    je .close
    cmp ax, 144h
    je .close
    cmp ax, 14Bh
    je .left
    cmp ax, 14Dh
    je .right
    cmp ax, 148h
    je .up
    cmp ax, 150h
    je .down
    cmp ax, 13
    je .enter
    jmp .draw
.open_it:
    sub si, menu_keys
    shr si, 1
    mov ax, si
    jmp menu
.click:
    mov [line_now], al
    call draw_menu
    jmp .enter
.left:
    dec byte [menu_now]
    jns .open
    mov byte [menu_now], MENUS-1
    jmp .open
.right:
    inc byte [menu_now]
    cmp byte [menu_now], MENUS
    jb .open
    mov byte [menu_now], 0
    jmp .open
.up:
    dec byte [line_now]
    jns .draw
    mov al, [lines]
    dec al
    mov [line_now], al
    jmp .draw
.down:
    inc byte [line_now]
    mov al, [line_now]
    cmp al, [lines]
    jb .draw
    mov byte [line_now], 0
    jmp .draw
.enter:
    mov ax, [menu_do]
    push ax
    call draw_all
    call flush
    pop ax
    jmp ax
.close:
    ret

draw_menu:                  ; also sets `lines` and `menu_do`
    mov bl, [menu_now]
    xor bh, bh
    shl bx, 1
    mov si, [menus+bx]
    lodsb                   ; the column
    mov dl, al
    xor dh, dh
    call locate
    mov ah, INK
    call put                ; its title
    lodsb                   ; how many lines
    mov [lines], al
    mov dh, 1
    push si
    mov bl, 30
    mov bh, al
    add bh, 2
    call frame
    pop si
    inc dh
    xor cx, cx
.line:
    push dx
    inc dx
    call locate
    pop dx
    mov ah, PAPER
    cmp cl, [line_now]
    jne .plain
    mov ah, INK
    mov bx, [si]
    mov [menu_do], bx
.plain:
    inc si
    inc si
    push cx
    push di
    mov cx, 28
    mov al, ' '
    rep stosw
    pop di
    pop cx
    push bx
    push cx
    push dx
    inc dx
    mov bx, 1*256+28
    or cx, CLICK_LINE
    call zone
    pop dx
    pop cx
    pop bx
    inc di
    inc di
    call put                ; what it does
    push dx
    add dl, 20
    call locate
    pop dx
    call put                ; and its key
    inc dh
    inc cx
    cmp cl, [lines]
    jb .line
    ret

; ---- Drawing ----

draw_all:
    call no_zones
    cmp byte [guest], 0     ; a program with its own window draws that again itself
    je .ours
    ret
.ours:
    mov di, cells           ; the menu bar
    mov cx, 80
    mov ax, MENU*256+' '
    rep stosw
    xor bx, bx
.menu:
    mov si, [menus+bx]
    lodsb
    mov dl, al
    xor dh, dh
    call locate
    push di
    mov ah, MENU
    call put
    pop ax
    push bx
    mov cx, [menu_keys+bx]
    mov bx, di
    sub bx, ax
    shr bx, 1
    mov bh, 1
    call zone
    pop bx
    inc bx
    inc bx
    cmp bx, menus.end-menus
    jb .menu
    mov byte [style], MENU
%if VERSION = 1
    call draw_battery
%endif
    call draw_clock
    mov byte [style], PAPER
    cmp byte [in_folder], 0
    jne .folder
%if VERSION = 3
    mov dx, 100h
    mov bh, [last_row]
    dec bh
    mov bl, 80
    call frame
    mov si, title_desktop
    call title
    call draw_bar
%else
    mov al, [last_row]      ; the desktop
    dec al
    mov ah, 80
    mul ah
    mov cx, ax
    mov al, [pattern]
    mov ah, DESK
    mov di, cells+160
    rep stosw
%endif
    mov si, hint_desktop
    jmp .items
.folder:
    mov dx, 100h
    mov bh, [last_row]
    dec bh
    mov bl, 80
    call frame
    mov si, title_folder
    call title
    mov si, folder
    call put
    mov dx, 1*256+75        ; closes it
    call locate
    push di
    mov si, text_close
    mov ah, BUTTON
    call put
    mov bx, di
    pop di
    mov cx, 27
    call button_done
    call draw_bar
    call draw_status
    mov si, hint_folder
.items:
    mov dh, [last_row]
    xor dl, dl
    call locate
    push di
    mov cx, 80
    mov ax, STATUS*256+' '
    rep stosw
    pop di
%if VERSION = 1             ; buttons for the pen
    mov dh, [last_row]
    mov dl, 1
.tool:
    mov cx, [si]
    jcxz .tools_done
    inc si
    inc si
    call locate
    push di
    mov ah, INK
    call put
    mov bx, di
    pop di
    push dx
    sub bx, di
    shr bx, 1
    mov bh, 1
    call zone
    pop dx
    add dl, bl
    inc dx
    jmp .tool
.tools_done:
%else
    mov ah, STATUS
    call put
%endif
    mov ax, COLUMNS
    mul word [rows]
    mov [items_left], ax
    mov ax, [first_row]
    mov cl, COLUMNS
    mul cl
    mov dx, 2*256+1
.item:
    cmp ax, [count]
    jae .done
    push ax
    push dx
    mov cx, ax
    add cx, CLICK_ITEM
    mov bx, 4*256+CELL_WIDTH-1
    call zone
    call draw_item
    pop dx
    pop ax
    inc ax
    dec word [items_left]
    jz .done
    add dl, CELL_WIDTH
    cmp dl, 1+COLUMNS*CELL_WIDTH
    jb .item
    mov dl, 1
    add dh, CELL_HEIGHT
    jmp .item
.done:
    ret

draw_item:                  ; AX = number, DX = where
    mov bx, ax
    shl bx, 1
    mov bx, [order+bx]
    mov cx, PAPER*256+TILE  ; CH = style of the name, CL = of the picture
    cmp byte [in_folder], 0
    jne .style
    mov cx, DESK_NAME*256+DESK_ICON
.style:
    cmp ax, [chosen]
    jne .plain
    mov ch, INK
%if VERSION < 3
    mov cl, TILE+INK
%endif
.plain:
    push dx
    add dl, 3
    call locate
    mov al, 18
    mul byte [bx+I_ICON]
    push cx
    mov cl, 4
    shl ah, cl              ; the ninth bit of the number
    pop cx
    or ah, cl
    mov cl, 3
.row:
    push cx
    mov cx, 6
.tile:
    stosw
    inc al
    jnz .number
    or ah, 10h              ; past 255
.number:
    loop .tile
    pop cx
    add di, 2*(80-6)
    dec cl
    jnz .row
    pop dx
    cmp byte [bx+I_MARK], 0
    je .name
    push dx
    add dl, 10
    call locate
    mov ax, PAPER*256+0FBh
    stosw
    pop dx
.name:
    mov si, bx              ; in the middle
    xor cl, cl
.length:
    lodsb
    inc cl
    test al, al
    jnz .length
    mov al, 14
    sub al, cl
    shr al, 1
    add dl, al
    add dh, 3
    call locate
    mov si, bx
    mov ah, ch
    jmp put

draw_bar:                   ; how far down we are, in the right edge of the folder
    mov ax, [count]
    add ax, COLUMNS-1
    mov cl, COLUMNS
    div cl
    xor ah, ah
    mov cx, ax              ; rows in all
    sub cx, [rows]
    jbe .done
    mov dx, 2*256+79
    call locate
    mov al, CELL_HEIGHT
    mul byte [rows]
    mov bl, al              ; how long it is
    push cx
    mov cx, ax
.track:
    mov ax, PAPER*256+0B0h
    stosw
    add di, 158
    loop .track
    pop cx
    push bx
    push cx
    mov bh, bl              ; a click in the upper half goes up
    shr bh, 1
    mov bl, 1
    mov cx, 149h
    call zone
    add dh, bh
    mov cx, 151h
    call zone
    pop cx
    pop bx
    dec bl
    dec bl
    mov ax, [first_row]
    mul bl
    div cl
    mov dh, al
    add dh, 2
    call locate
    mov ax, PAPER*256+0DBh
    stosw
    add di, 158
    stosw
.done:
    ret

draw_status:                ; the chosen file, and how much room there is
    mov dh, [last_row]
    dec dh
    dec dh
    mov dl, 2
    call locate
    call current
    jc .room
    mov si, bx
    mov ah, PAPER
    call put
    mov al, ' '
    stosw
    stosw
    cmp byte [bx+I_TYPE], T_FILE
    jne .room
    push bx
    mov ax, [bx+I_SIZE]
    mov dx, [bx+I_SIZE+2]
    call put_number
    mov ah, PAPER
    mov si, text_bytes
    call put
    pop bx
    mov ax, [bx+I_DATE]
    push ax
    and ax, 31
    call put_two
    mov ax, PAPER*256+'.'
    stosw
    pop ax
    push ax
    mov cl, 5
    shr ax, cl
    and ax, 15
    call put_two
    mov ax, PAPER*256+'.'
    stosw
    pop ax
    mov cl, 9
    shr ax, cl
    add ax, 1980
    xor dx, dx
    call put_number
.room:
    mov dh, [last_row]
    dec dh
    dec dh
    mov dl, 52
    call locate
    mov ax, [count]
    xor dx, dx
    call put_number
    mov ah, PAPER
    mov si, text_entries
    call put
    mov ax, [free_kb]
    mov dx, [free_kb+2]
    call put_number
    mov ah, PAPER
    mov si, text_free
    jmp put

; ---- The real screen ----

open_screen:
    mov ax, 40h
    push ds
    mov ds, ax
    mov al, [49h]
    pop ds
    mov byte [pointing], 0
    mov byte [last_row], 24
    mov word [rows], 4
    mov word [cell_count], 80*25
%if VERSION = 1
    mov byte [kind], ON_CGA
    mov word [screen], 0B800h
    mov word [draw_cell], flush_pixels
    mov word [colours], colours_cga
    mov word [height], 8
    mov ax, 6
    int 10h
    mov dx, 3D9h
    mov al, 0Fh
    out dx, al
%else
%if VERSION = 2
    mov byte [kind], ON_TEXT
    mov word [screen], 0B000h
    mov word [draw_cell], flush_text
    mov word [colours], colours_text
    mov word [height], 8
    cmp al, 7
    je .cleared
    mov byte [kind], ON_CGA
    mov word [screen], 0B800h
    mov word [draw_cell], flush_pixels
    mov word [colours], colours_cga
    mov ax, 1A00h
    int 10h
    cmp al, 1Ah
    je .vga
    mov ah, 12h
    mov bl, 10h
    int 10h
    cmp bl, 10h
    jne .ega
    mov ax, 6
    int 10h
    mov dx, 3D9h
    mov al, 0Fh             ; white ink
    out dx, al
    jmp .cleared
.ega:
    mov byte [kind], ON_EGA
    mov word [height], 14
    mov ax, 10h
    int 10h
    mov bh, 2
    jmp .planes
%endif
.vga:
    mov byte [kind], ON_VGA
    mov word [height], 16
    mov byte [last_row], 29
    mov word [rows], 5
    mov word [cell_count], 80*30
    mov ax, 12h
    int 10h
    mov bh, 6
.planes:
    mov word [screen], 0A000h
    mov word [draw_cell], flush_planes
    mov word [colours], colours_planes
    push es
    push bp
    mov ax, 1130h           ; the characters in the BIOS
    int 10h
    mov ax, bp
    pop bp
    mov [letters], ax
    mov [letters+2], es
    pop es
%endif
.cleared:
    mov ah, 1               ; no cursor
    mov cx, 2000h
    int 10h
%if VERSION = 1
    jmp forget_screen
%else
    mov ax, 3533h           ; is there a driver for a mouse?
    push es
    int 21h
    mov ax, es
    or ax, bx
    jz .no_mouse
    cmp byte [es:bx], 0CFh
    je .no_mouse
    xor ax, ax
    int 33h
    test ax, ax
    jz .no_mouse
    mov byte [mouse], 1
.no_mouse:
    pop es
    mov word [pointer_x], 320
    mov word [pointer_y], 100
    cmp byte [mouse], 0
    je .forget
    mov ax, 3
    int 33h
    mov [pointer_x], cx
    mov [pointer_y], dx
.forget:
    jmp forget_screen
%endif

close_screen:               ; back to a clean text screen
    mov byte [pointing], 0
    mov byte [mouse], 0
    mov ax, 7
    cmp byte [kind], ON_TEXT
    je .set
    mov ax, 3
.set:
    int 10h
    ret

%if VERSION < 3
flush_pixels:
    mov cl, ah
    and cl, 15
    cmp cl, CANVAS
    jne .ours
    push ds                 ; the program draws this one
    call far [painter]
    pop ds
    cld
    ret
.ours:
    push ax
    mov ax, bx              ; row * 320 + column
    mov bl, 80
    div bl
    mov bl, ah              ; the column
    xor bh, bh
    xor ah, ah
    mov cl, 6
    shl ax, cl
    mov di, ax
    shl ax, 1
    shl ax, 1
    add di, ax
    add di, bx
    pop ax
    mov bl, ah
    and bx, 15
    add bx, [colours]
    mov bh, [bx]            ; ink is black on paper
    mov dx, 1               ; from one line of the character to the next
    mov cl, ah
    and cl, 15
    cmp cl, RED             ; there are no colours
    jae .letter
    test ah, TILE
    jnz .tile
.letter:
    xor ah, ah
    mov cl, 3
    shl ax, cl
    mov si, ax
    add si, font
    jmp .lines
.tile:
    mov cl, 4
    shr ah, cl
    and ah, 1               ; 18 tiles, each picture has 144 bytes
    mov dl, 18
    div dl
    mov cl, ah
    mov dl, 144
    mul dl
    mov si, ax
    mov al, cl
    xor ah, ah
    mov cl, 6
    div cl
    mov cl, ah              ; column of the tile
    mov dl, 48
    mul dl
    add si, ax
    xor ch, ch
    add si, cx
    add si, pictures
    mov dx, 6
.lines:
    mov cx, 4
.pair:
    mov al, [si]
    add si, dx
    xor al, bh
    mov [es:di], al
    mov al, [si]
    add si, dx
    xor al, bh
    mov [es:di+2000h], al
    add di, 80
    loop .pair
    ret
%endif

%if VERSION > 1
flush_planes:               ; AX = cell, BX = its number
    mov [cell], ax
    test ah, TILE
    jz .text
    mov cl, ah
    and cl, 15
    cmp cl, RED
    jb .tile
    cmp cl, CANVAS
    jne .colour
    push ds                 ; the program draws this one
    call far [painter]
    pop ds
    cld
    mov dx, 3C4h
    mov ax, 0F02h
    out dx, ax
    mov dx, 3CEh
    mov ax, 0FF08h
    out dx, ax
    ret
.colour:
    call draw_letter
    mov ax, [cell]
    test ah, 0F0h
    jz .colour_done
    jmp draw_edges
.colour_done:
    ret
.tile:
    cmp ah, DESK_TILE       ; what is behind the picture
    je .desk
    cmp ah, DESK_TILE+10h
    je .desk
    mov al, ' '
    and ah, INK
    jmp .text
.desk:
    mov al, [pattern]
    mov ah, DESK
.text:
    call draw_letter
    mov ax, [cell]
    test ah, TILE
    jnz .picture
    test ah, 0F0h
    jnz draw_edges
    ret
.picture:
    mov cl, 4
    shr ah, cl
    and ah, 1
    mov cl, 18
    div cl                  ; AL = picture, AH = tile
    mov bl, ah
    mov cx, 640
    xor ah, ah
    mul cx
    add ax, colour_pictures-1
    mov si, ax
    mov al, bl
    xor ah, ah
    mov cl, 6
    div cl                  ; AL = row, AH = column. The picture is 4 of 6 wide, in the middle.
    test ah, ah
    jz .done
    cmp ah, 5
    je .done
    mov cl, ah
    xor ch, ch
    add si, cx
    mul byte [height]
    mov cx, [height]        ; its first line, when it is in the middle of three rows
    mov bx, cx
    shl bx, 1
    add bx, cx
    sub bx, 32
    shr bx, 1
    sub ax, bx
    mov di, [cell_at]
.above:
    test ax, ax
    jns .inside
    inc ax
    add di, 80
    loop .above
    ret
.inside:
    mov bx, ax
    shl ax, 1
    shl ax, 1
    add si, ax
    mov dx, 3CEh
    mov ax, 1               ; all points come from here
    out dx, ax
.line:
    cmp bx, 32
    jae .restore
    mov ah, [si+512]
    not ah
    test ah, ah
    jz .next
    mov dx, 3CEh
    mov al, 8
    out dx, ax
    mov al, [es:di]         ; keeps the points beside it
    mov dl, 0C4h
    mov ax, 102h
    push si
.plane:
    out dx, ax
    push ax
    mov al, [si]
    mov [es:di], al
    pop ax
    add si, 128
    shl ah, 1
    cmp ah, 10h
    jb .plane
    pop si
.next:
    inc bx
    add si, 4
    add di, 80
    loop .line
.restore:
    mov dx, 3CEh
    mov ax, 0FF08h
    out dx, ax
.done:
    ret

draw_letter:                ; AX = character and style, BX = number of the cell. Sets `cell_at`.
    push ax
    mov ax, bx
    mov bl, 80
    div bl
    mov cl, ah
    xor ch, ch
    mul bl                  ; row * 80 * height + column
    mul word [height]
    add ax, cx
    mov di, ax
    mov [cell_at], ax
    pop ax
    mov bl, ah
    and bx, 15
    add bx, [colours]
    mov bl, [bx]            ; BH = paper, BL = ink
    mov bh, bl
    mov cl, 4
    shr bh, cl
    and bl, 15
    mul byte [height]
    add ax, [letters]
    mov si, ax
    mov dx, 3CEh
    mov ah, bh              ; planes in which both are the same are filled by the card
    mov al, 0
    out dx, ax
    mov ah, bl
    xor ah, bh
    not ah
    and ah, 15
    mov al, 1
    out dx, ax
    mov cl, ah
    mov dl, 0C4h
    mov ah, bh
    not ah
    and ah, bl
    or ah, cl
    jz .inverse
    mov al, 2
    out dx, ax
    push si
    push di
    mov cx, [height]
    push ds
    mov ds, [letters+2]
.line:
    lodsb
    stosb
    add di, 79
    loop .line
    pop ds
    pop di
    pop si
.inverse:                   ; and those that are on in the paper only
    mov ah, bl
    not ah
    and ah, bh
    jz .done
    mov al, 2
    out dx, ax
    mov cx, [height]
    push ds
    mov ds, [letters+2]
.inverse_line:
    lodsb
    not al
    stosb
    add di, 79
    loop .inverse_line
    pop ds
.done:
    ret

draw_edges:                 ; AH: 10h light above, 20h light at the left, 40h dark below, 80h dark at the right
    mov bl, ah
    mov dx, 3C4h
    mov ax, 0F02h
    out dx, ax
    mov dl, 0CEh
    mov ax, 0F01h
    out dx, ax
    mov ax, 0F00h
    out dx, ax
    mov di, [cell_at]
    test bl, 10h
    jz .left
    stosb
    dec di
.left:
    test bl, 20h
    jz .below
    mov ax, 8008h
    call .column
.below:
    mov dx, 3CEh
    mov ax, 0800h
    out dx, ax
    test bl, 40h
    jz .right
    mov ax, [height]
    dec ax
    mov cl, 80
    mul cl
    push di
    add di, ax
    stosb
    pop di
.right:
    mov dx, 3CEh
    test bl, 80h
    jz .done
    mov ax, 0108h
    call .column
.done:
    ret
.column:                    ; AX = for the bit mask. Keeps DI.
    out dx, ax
    push di
    mov cx, [height]
.point:
    mov al, [es:di]
    mov [es:di], al
    add di, 80
    loop .point
    pop di
    mov ax, 0FF08h
    out dx, ax
    ret

%endif

; ---- The mouse ----

no_zones:
    mov byte [zones], 0
    ret

zone:                       ; a click at DH, DL, or up to BH rows and BL columns from there, means CX. Keeps all.
    push ax
    push di
    mov al, [zones]
    cmp al, ZONES
    jae .full
    inc byte [zones]
    mov ah, 6
    mul ah
    mov di, ax
    add di, zone_list
    mov ax, dx
    stosw
    add ax, bx
    stosw
    mov ax, cx
    stosw
.full:
    pop di
    pop ax
    ret

button_done:                ; a button was drawn from DI to BX, at DX. It means the key CX. Keeps all but AX.
    push bx
    push di
    sub bx, di
    shr bx, 1
    mov bh, 1
    call zone
    cmp byte [kind], ON_EGA
    jb .done
    xor bh, bh
    or byte [di+1], 20h
    push bx
.cell:
    or byte [di+1], 50h
    inc di
    inc di
    dec bx
    jnz .cell
    pop bx
    or byte [di-1], 80h
.done:
    pop di
    pop bx
    ret

look_at_mouse:              ; AX = what a click means. Carry when there was none.
%if VERSION = 1
    cmp word [button], 0    ; a pen has only one
    jne .none
    mov dx, PEN+1
    in al, dx
    mov [clicks], al
    test al, al
    jz .none
    call pen_at
%else
    cmp byte [mouse], 0
    je .none
    mov ax, 3
    int 33h
    cmp cx, [pointer_x]
    jne .moved
    cmp dx, [pointer_y]
    je .buttons
.moved:
    push cx
    push dx
    call pointer_off
    pop word [pointer_y]
    pop word [pointer_x]
    call pointer_on
.buttons:
    mov ax, 5
    mov bx, [button]
    int 33h
    mov [clicks], bl
    test bx, bx
    jz .none
%endif
    mov ax, dx
    div byte [height]
    mov dh, al
    mov ax, cx
    mov cl, 3
    shr ax, cl
    mov dl, al
    mov [click_at], dx
    mov cl, [zones]
    xor ch, ch
    jcxz .nowhere
    mov al, 6
    mul cl
    mov si, ax
    add si, zone_list-6
.zone:                      ; what was drawn last is in front
    cmp dl, [si]
    jb .next
    cmp dh, [si+1]
    jb .next
    cmp dl, [si+2]
    jae .next
    cmp dh, [si+3]
    jae .next
    mov ax, [si+4]
    clc
    ret
.next:
    sub si, 6
    loop .zone
.nowhere:
    mov ax, CLICK_NONE
    clc
    ret
.none:
    stc
    ret

pointer_off:                ; draws what was there
%if VERSION = 1
    ret
%else
    cmp byte [pointing], 0
    je look_at_mouse.none
    mov byte [pointing], 0
    push es
    mov es, [screen]
    call pointer_cells
.row:
    push bx
    push cx
.cell:
    cmp bx, [cell_count]
    jae .next
    push bx
    push cx
    mov si, bx
    shl si, 1
    mov ax, [shown+si]
    call [draw_cell]
    pop cx
    pop bx
.next:
    inc bx
    dec cl
    jnz .cell
    pop cx
    pop bx
    add bx, 80
    dec ch
    jnz .row
    pop es
    ret

%endif

%if VERSION = 1
pointer_on:
    ret

pen_at:                     ; CX, DX = where the pen is or was
    mov dx, PEN+2
    in al, dx
    mov cl, al
    inc dx
    in al, dx
    mov ch, al
    inc dx
    in al, dx
    xor ah, ah
    mov dx, ax
    ret

draw_battery:               ; five blocks and the percentage, in the menu bar. Keeps nothing.
    mov dx, 47
    call locate
    mov dx, GAUGE+1
    in al, dx
    mov [percent], al
    inc dx
    in al, dx
    mov ah, al              ; bit 0 mains, 1 charging
    push ax
    mov al, [percent]
    xor ah, ah
    add ax, 10
    mov bl, 20
    div bl
    mov bl, al
    mov cx, 5
.block:
    mov ax, MENU*256+0DBh
    test bl, bl
    jz .empty
    dec bx
    jmp .store
.empty:
    mov al, 0B0h
.store:
    stosw
    loop .block
    inc di
    inc di
    mov al, [percent]
    xor ah, ah
    xor dx, dx
    call put_number
    mov ax, MENU*256+'%'
    stosw
    pop bx
    mov al, ' '
    test bh, 1
    jz .plug
    mov al, 0F0h            ; connected
    test bh, 2
    jz .plug
    mov al, 18h             ; it fills up
.plug:
    stosw
    mov al, ' '
    stosw
    stosw
    ret
%else
pointer_cells:              ; BX = the first cell, CL = how many beside each other, CH = rows
    mov ax, [pointer_y]
    div byte [height]
    mov ch, 1
    cmp byte [kind], ON_EGA
    jb .rows
    add ah, 15
    cmp ah, [height]
    jb .rows
    inc ch
    sub ah, [height]
    cmp ah, [height]
    jb .rows
    inc ch
.rows:
    mov ah, 80
    mul ah
    mov bx, ax
    mov ax, [pointer_x]
    mov cl, 3
    shr ax, cl
    add bx, ax
    mov cl, 1
    cmp byte [kind], ON_EGA
    jb .done
    mov cl, 80
    sub cl, al
    cmp cl, 3
    jbe .done
    mov cl, 3
.done:
    ret

pointer_on:
    cmp byte [mouse], 0
    je .none
    cmp byte [pointing], 0
    jne .none
    mov byte [pointing], 1
    push es
    push bp
    mov es, [screen]
    cmp byte [kind], ON_EGA
    jae .arrow
    call pointer_cells      ; the cell in the other colour
    mov si, bx
    shl si, 1
    mov ax, [shown+si]
    push bx
    mov bl, ah
    and bx, 15
    mov si, [colours]
    mov dl, [si+bx]
    and ah, 0F8h
    test ah, TILE
    jnz .picture
    xor ah, ah
.picture:
    and ah, ~3 & 0FFh
    cmp dl, [si]            ; like paper?
    jne .draw
    or ah, INK
.draw:
    pop bx
    call [draw_cell]
    jmp .done
.arrow:
    mov dx, 3C4h
    mov ax, 0F02h
    out dx, ax
    mov dx, 3CEh
    mov ax, 0F01h
    out dx, ax
    mov ax, 0
    mov si, arrow_black
    call .shape
    mov ax, 0F00h
    mov si, arrow_white
    call .shape
    mov ax, 0FF08h
    out dx, ax
.done:
    pop bp
    pop es
.none:
    ret
.shape:                     ; SI = 16 lines of 16 points, AX = colour
    out dx, ax
    mov ax, 80
    push dx
    mul word [pointer_y]
    pop dx
    mov di, ax
    mov bx, [pointer_x]
    mov cx, bx
    shr bx, 1
    shr bx, 1
    shr bx, 1
    add di, bx
    and cl, 7
    mov bp, 80
    sub bp, bx              ; so many bytes are on the screen
    mov ch, 16
.line:
    lodsw
    mov bx, ax
    shr ax, cl
    push ax
    mov al, ah
    call .byte
    pop ax
    cmp bp, 2
    jb .next
    inc di
    call .byte
    dec di
    cmp bp, 3
    jb .next
    xor al, al              ; what was moved out at the right
    mov ah, bl
    shr ax, cl
    inc di
    inc di
    call .byte
    dec di
    dec di
.next:
    add di, 80
    dec ch
    jnz .line
    ret
.byte:                      ; the points in AL. Keeps the others.
    mov ah, al
    mov al, 8
    out dx, ax
    mov al, [es:di]
    mov [es:di], al
    ret

arrow_black dw 8000h, 0C000h, 0A000h, 9000h, 8800h, 8400h, 8200h, 8100h, 8080h, 87C0h, 9200h, 0A900h, 0C900h, 0480h, 0480h, 0300h
arrow_white dw 0, 0, 4000h, 6000h, 7000h, 7800h, 7C00h, 7E00h, 7F00h, 7800h, 6C00h, 4600h, 0600h, 0300h, 0300h, 0
%endif

; ---- Reminders: DATEBOOK.TXT next to Vikna has lines like "1993-05-14 12:30 Bread", see DATEBOOK.ASM ----

DATE_SIZE   equ 16          ; "1993-05-14 12:30"

time_now:                   ; `due_now` = the time as it is in that file
    mov ah, 2Ah
    int 21h
    push dx
    mov ax, cx
    xor dx, dx
    mov cx, 100
    div cx
    mov di, due_now
    push dx
    call .two
    pop ax
    call .two
    inc di
    pop dx
    mov al, dh
    call .two
    inc di
    mov al, dl
    call .two
    inc di
    mov ah, 2Ch
    int 21h
    mov al, ch
    call .two
    inc di
    mov al, cl
.two:
    aam
    xchg al, ah
    add ax, 3030h
    stosw
    ret

set_checked:                ; the time at SI is the last one that was looked for, with all its lines
    mov byte [due_shown], 255
    mov di, due_checked
    mov cx, DATE_SIZE/2
    rep movsw
    ret

look_for_dates:             ; once a minute. No carry when something is due; its line is then in `due_text`.
    push bx
    push dx
    push si
    push di
    push bp
    call time_now
    mov si, due_now
    mov di, due_checked
    mov cx, DATE_SIZE/2
    repe cmpsw
    jne .look
    cmp byte [due_shown], 255
    stc
    je .done
.look:
    mov byte [due_same], 0
    mov si, home
    mov di, due_text
    call add_text
    mov si, name_dates
    call add_text
    mov byte [di], 0
    mov dx, due_text
    mov ax, 3D00h
    int 21h
    jc .none
    mov bx, ax
    xor bp, bp              ; letters in the line so far
.read:
    mov dx, due_letters
    mov cx, DUE_LETTERS
    mov ah, 3Fh
    int 21h
    jc .close
    test ax, ax
    jz .close
    mov cx, ax
    mov si, due_letters
.letter:
    lodsb
    cmp al, 10
    je .line
    cmp al, ' '
    jb .next
    cmp bp, DUE_SIZE-1
    jae .next
    mov [ds:due_text+bp], al
    inc bp
.next:
    loop .letter
    jmp .read
.line:
    mov byte [ds:due_text+bp], 0
    push cx
    push si
    cmp bp, DATE_SIZE
    jbe .other
    mov si, due_text        ; after the last look, and not after now
    mov di, due_checked
    mov cx, DATE_SIZE
    repe cmpsb
    jb .other
    ja .later
    mov al, [due_same]
    inc byte [due_same]
    cmp al, [due_shown]
    jb .other
.later:
    mov si, due_text
    mov di, due_now
    mov cx, DATE_SIZE
    repe cmpsb
    ja .other
    pop si
    pop cx
    mov ah, 3Eh
    int 21h
    mov si, due_text        ; more lines of this minute come next time
    mov di, due_checked
    mov cx, DATE_SIZE
    repe cmpsb
    je .same
    mov si, due_text
    call set_checked
    mov byte [due_shown], 0
.same:
    inc byte [due_shown]
    clc
    jmp .done
.other:
    pop si
    pop cx
    xor bp, bp
    jmp .next
.close:
    mov ah, 3Eh
    int 21h
.none:
    mov si, due_now
    call set_checked
    stc
.done:
    pop bp
    pop di
    pop si
    pop dx
    pop bx
    ret

remind:                     ; beeps and shows `due_text`
    mov cx, 3
.beep:
    push cx
    mov ax, 0E07h
    xor bx, bx
    int 10h
    pop cx
    loop .beep
    mov byte [due_text+DATE_SIZE+38], 0
    mov si, due_text
    mov di, due_letters
    call add_text
    mov byte [di], 0
    mov si, due_letters
    jmp message

%include "vikapi.inc"

; ---- The desktop ----

open_special:               ; BX = an entry of the desktop, AL = its type
    cmp al, T_DRIVE
    je .drive
    cmp al, T_DOS
    je .dos
    cmp byte [bx+I_ICON], ICON_NETWORK
    jne .start
    cmp word [bx], 'Ne'
    jne .no_menu
    jmp menu_network
.no_menu:
    cmp word [bx], 'No'
    jne .start
    jmp net_login
.start:
    mov si, [bx+I_REF]      ; a program works best in its own folder
    push si
    push bx
    call go_there
    pop bx
    pop dx
    jc .stay
    cmp byte [bx+I_ICON], ICON_EDIT
    mov al, 0
    je .run
    mov al, 1
.run:
%ifdef KEEP_ITEMS
    cmp byte [bx+I_ICON], ICON_NETWORK  ; REPO has this one, and may bring new programs
    mov byte [keep_items], 1
    jne .run_it
    mov byte [keep_items], 0
.run_it:
    call run_file
    cmp byte [keep_items], 2
    mov byte [keep_items], 0
    jne .reload
    ret
.reload:
%else
    call run_file
%endif
    call load_settings      ; REPO adds programs to the desktop
.stay:
    jmp load_desktop
.drive:
    mov al, [bx+I_REF]
    jmp open_drive
.dos:
    mov byte [tail], 0
    mov byte [tail+1], 13
    mov byte [wait_after], 0
    mov byte [say_exit], 1
    mov dx, [shell]
    call run
    jmp load_desktop

suggest_target:
    mov byte [line], 0
    ret

show_desktop:
    cmp byte [in_folder], 0
    je .there
    jmp load_desktop
.there:
    ret

load_desktop:
    mov byte [in_folder], 0
    call clear_items
%if VERSION = 1             ; the first drive of a palmtop takes memory cards
ICON_FIRST  equ ICON_CARD
    mov word [name_drive], 'Ca'
    mov word [name_drive+2], 'rd'
%else
ICON_FIRST  equ ICON_FLOPPY
%endif
    int 11h                 ; floppy drives, without touching them
    mov cl, 'A'
    test al, 1
    jz .disks
    mov cl, 6
    shr al, cl
    and al, 3
    inc al
    mov ch, al
    mov cl, 'A'
.floppy:
    mov ax, T_DRIVE+ICON_FIRST*256
    call add_drive
    inc cl
    dec ch
    jnz .floppy
.disks:
%if VERSION = 1
    mov word [name_drive], 'Di'
    mov word [name_drive+2], 'sk'
%endif
    mov cl, 'C'
.disk:
    push cx
    mov bl, cl
    sub bl, 'A'-1
    mov ax, 4409h           ; is it on another computer? Then asking for its size could take long
    int 21h
    jc .no_disk
    test dh, 10h
    mov ah, ICON_NETWORK
    jnz .add
    mov dl, bl
    mov ah, 36h
    int 21h
    cmp ax, -1
    je .no_disk
    mov ah, ICON_DISK
.add:
    pop cx
    push cx
    mov al, T_DRIVE
    call add_drive
.no_disk:
    pop cx
    inc cl
    cmp cl, 'Z'
    jbe .disk
    mov ax, T_DOS+ICON_DOS*256
    mov si, name_dos
    xor dx, dx
    call add_item
    mov bx, known           ; our programs, where they can be found
    mov dx, found
.known:
    push bx
    push dx
    mov si, bx
    mov di, dx
    call find_program
    pop dx
    pop bx
    jc .missing
    push bx
    push dx
    mov ah, [bx+13]
    mov [instead], ah       ; its sister with a window is there?
    and ah, 7Fh
    mov al, T_PROGRAM
    lea si, [bx+14]
    call add_item
    pop dx
    pop bx
    add dx, PATH_SIZE
    test byte [instead], 80h
    jz .missing
    add bx, 27              ; then the one for DOS stays in its folder
.missing:
    add bx, 27
    cmp bx, known.end
    jb .known
    mov dx, links           ; and those that the user has put here
.link:
    mov bx, dx
    cmp bx, [links_end]
    jae .done
    push dx
    mov si, dx
    call base_name
    mov di, title_buffer
    push di
    mov cx, 8
.title:
    lodsb
    cmp al, '.'
    je .title_end
    test al, al
    jz .title_end
    stosb
    loop .title
.title_end:
    mov byte [di], 0
    pop si
    mov ax, T_PROGRAM+ICON_PROGRAM*256
    call add_item
    pop dx
    add dx, PATH_SIZE
    jmp .link
.done:
    ret

add_drive:                  ; CL = letter, AL = type, AH = icon. Keeps CX.
    push cx
    mov [name_drive+5], cl
    mov dl, cl
    xor dh, dh
    mov si, name_drive
    call add_item
    pop cx
    ret

; ---- Settings: VIKNA.INI next to the program has the pattern in its first line, then a path in each line ----

add_link:
    call need_file
    jc .done
    cmp byte [bx+I_ICON], ICON_PROGRAM
    mov si, error_program
    jne .complain
    mov di, [links_end]
    cmp di, links+MAX_LINKS*PATH_SIZE
    mov si, error_links
    jae .complain
    mov si, folder
    call add_text
    cmp byte [di-1], '\'
    je .name
    mov al, '\'
    stosb
.name:
    mov si, bx
    call add_text
    mov byte [di], 0
    add word [links_end], PATH_SIZE
    call save_settings
    jc .done
    mov si, text_added
.complain:
    call message
.done:
    ret

remove_link:
    call current
    jc add_link.done
    cmp byte [bx+I_TYPE], T_PROGRAM
    jne .fixed
    mov di, [bx+I_REF]
    cmp di, links
    jb .fixed
    mov si, question_link
    push di
    call confirm
    pop di
    cmp al, 'Y'
    jne add_link.done
    lea si, [di+PATH_SIZE]
    mov cx, [links_end]
    sub cx, si
    rep movsb
    sub word [links_end], PATH_SIZE
    call save_settings
    jmp load_desktop
.fixed:
    mov si, error_fixed
    jmp message

next_pattern:
    mov al, [pattern]
    inc al
    cmp al, 0B2h
    jbe .set
    mov al, ' '
.set:
    cmp al, ' '+1
    jne .store
    mov al, 0B0h
.store:
    mov [pattern], al
save_settings:              ; carry when it cannot be kept
    call settings_name
    mov dx, program
    xor cx, cx
    mov ah, 3Ch
    int 21h
    jc .failed
    mov bx, ax
    mov di, copy_buffer
    mov al, [pattern]
    stosb
    mov ax, 0A0Dh
    stosw
    mov dx, links
.link:
    cmp dx, [links_end]
    jae .write
    mov si, dx
    call add_text
    mov ax, 0A0Dh
    stosw
    add dx, PATH_SIZE
    jmp .link
.write:
    mov dx, copy_buffer
    mov cx, di
    sub cx, dx
    mov ah, 40h
    int 21h
    pushf
    mov ah, 3Eh
    int 21h
    popf
    jc .failed
    clc
    ret
.failed:
    mov si, error_settings
    call message
    stc
    ret

settings_name:              ; `program` = the path of VIKNA.INI
    mov si, home
    mov di, program
    call add_text
    mov si, name_settings
    call add_text
    mov byte [di], 0
    ret

load_settings:
    mov word [links_end], links
%if VERSION = 1
    mov byte [pattern], ' '
%else
    mov byte [pattern], 0B1h
%endif
    call settings_name
    mov dx, program
    mov ax, 3D00h
    int 21h
    jc .done
    mov bx, ax
    mov dx, copy_buffer
    mov cx, MAX_LINKS*PATH_SIZE+3
    mov ah, 3Fh
    int 21h
    pushf
    push ax
    mov ah, 3Eh
    int 21h
    pop cx
    popf
    jc .done
    cmp cx, 3
    jb .done
    mov si, copy_buffer
    add cx, si              ; the end
    lodsb
    cmp al, ' '
    je .pattern
    cmp al, 0B0h
    jb .done
    cmp al, 0B2h
    ja .done
.pattern:
    mov [pattern], al
    lodsw
.link:
    mov di, [links_end]
    cmp di, links+MAX_LINKS*PATH_SIZE
    jae .done
    lea dx, [di+PATH_SIZE-1]
.letter:
    cmp si, cx
    jae .done
    lodsb
    cmp al, 13
    je .line_end
    cmp di, dx
    jae .letter
    stosb
    jmp .letter
.line_end:
    inc si
    mov byte [di], 0
    cmp di, [links_end]
    je .link
    add word [links_end], PATH_SIZE
    jmp .link
.done:
    ret

; ---- Texts ----

menu_keys   dw 121h, 120h, 113h, 131h, 123h   ; Alt+F and so on
.end:
menus       dw .file, .disk, .programs, .network, .help
.end:
MENUS       equ (menus.end-menus)/2
.file       db 1, ' File ', 0, 13
            dw open_item
            db 'Open', 0, 'Enter', 0
            dw edit_file
            db 'Edit as text', 0, 'F4', 0
            dw print_file
            db 'Print', 0, 'F3', 0
            dw mark
            db 'Mark', 0, 'Space', 0
            dw copy_items
            db 'Copy...', 0, 'F5', 0
            dw move_items
            db 'Move, rename...', 0, 'F6', 0
            dw new_folder
            db 'New folder...', 0, 'F7', 0
            dw delete_items
            db 'Delete', 0, 'F8', 0
            dw send_file
            db 'Send by COM...', 0, 0
            dw receive_file
            db 'Receive by COM', 0, 0
            dw add_link
            db 'Add to desktop', 0, 0
            dw run_line
            db 'Run command...', 0, 'F2', 0
            dw leave
            db 'Exit to DOS', 0, 'Alt+X', 0
.disk       db 8, ' Disk ', 0, 3
            dw look_again
            db 'Look again', 0, 'F9', 0
            dw copy_floppy
            db 'Copy a floppy...', 0, 0
            dw format_floppy
            db 'Format floppy...', 0, 0
%if VERSION <> 2
.programs   db 15, ' Desktop ', 0, 2
%else
.programs   db 15, ' Desktop ', 0, 3
%endif
            dw show_desktop
            db 'Show desktop', 0, 'Esc', 0
%if VERSION = 2
            dw next_pattern
            db 'Other pattern', 0, 0
%endif
            dw remove_link
            db 'Remove program', 0, 'Del', 0
.network    db 25, ' Network ', 0, 7
            dw net_start
            db 'Start network...', 0, 0
            dw net_share
            db 'Share my files', 0, 0
            dw net_open
            db 'Files of a computer...', 0, 0
            dw net_talk
            db 'Talk...', 0, 0
            dw net_ping
            db 'Test the network...', 0, 0
            dw net_gate
            db 'Join two networks...', 0, 0
            dw net_login
            db 'Novak server...', 0, 0
.help       db 35, ' Help ', 0, 2
            dw help
            db 'Keys', 0, 'F1', 0
            dw about
            db 'About Vikna...', 0, 0

name_dos    db 'DOS prompt', 0
%if VERSION = 1
name_drive  db 'Card A:', 0
%else
name_drive  db 'Disk A:', 0
%endif
name_settings db 'VIKNA.INI', 0
error_program db 'Only programs can go to the desktop.', 0
error_links db 'There is no more room on the desktop.', 0
error_fixed db 'Only programs that you have added can be removed.', 0
error_settings db 'This cannot be kept, because the disk is protected.', 10, 'Copy it to the hard disk with INSTALL.', 0
question_link db 'Take it off the desktop? The program itself stays.', 0
text_added  db 'It is on the desktop now.', 0
%if VERSION = 3
title_desktop db 'Program Manager', 0
title_folder db 'File Manager - ', 0
title_help  db 'MidSoft Vikna 3.1', 0
%elif VERSION = 1
title_help  db 'MidSoft Pocket Vikna 1.0', 0
%else
title_help  db 'MidSoft Vikna 2.1', 0
%endif
%if VERSION = 3
splash_text db 33, 'MidSoft Vikna', 0
            db 34, 'Version 3.1', 0
            db 13, 'Copyright (C) 1990 MidSoft. Close them when it rains.', 0, 0
%elif VERSION = 1
title_folder db 'Files - ', 0
splash_text db 30, 'MidSoft Pocket Vikna', 0
            db 34, 'Version 1.0', 0
            db 11, 'Copyright (C) 1991 MidSoft. Please do not lean out of the pocket.', 0, 0
%else
title_folder db 'MID-DOS Executive - ', 0
splash_text db 33, 'MidSoft Vikna', 0
            db 34, 'Version 2.1', 0
            db 14, 'Copyright (C) 1988 MidSoft. No windows were broken.', 0, 0
%endif
text_close  db ' ', 0FEh, ' ', 0
%if VERSION = 1
hint_desktop dw 13Bh
            db ' F1 Help ', 0
            dw 13Ch
            db ' F2 Run ', 0
            dw 143h
            db ' F9 Look again ', 0
            dw 144h
            db ' F10 Menu ', 0
            dw 12Dh
            db ' Alt+X DOS ', 0, 0, 0
hint_folder dw 27
            db ' Esc Desktop ', 0
            dw 8
            db ' <- Out ', 0
            dw ' '
            db ' Mark ', 0
            dw 13Fh
            db ' F5 Copy ', 0
            dw 140h
            db ' F6 Move ', 0
            dw 142h
            db ' F8 Delete ', 0
            dw 144h
            db ' F10 Menu ', 0, 0, 0
%else
hint_desktop db ' F1 Help   F10 Menu   Enter or two clicks: open', 0
hint_folder db ' F1 Help  F5 Copy  F6 Move  F8 Delete  F10 Menu  Backspace Out  Esc Desktop', 0
%endif
text_little db 'Vikna needs more memory.', 13, 10, '$'
%if VERSION = 3
text_old    db 'Vikna 3.1 needs a 386. A 286 is happy with Vikna 2.1, and an XT with Otaman', 13, 10
            db 'Commander.', 13, 10, '$'
text_no_vga db 'Vikna 3.1 needs a VGA card.', 13, 10, '$'
%elif VERSION = 1
text_old    db 'Pocket Vikna is for palmtops. This computer is happier with Vikna 2.1 or, when', 13, 10
            db 'it is an XT, with Otaman Commander.', 13, 10, '$'
%else
text_old    db 'Vikna 2.1 needs a 286. For an XT there is Otaman Commander, for a palmtop', 13, 10
            db 'Pocket Vikna.', 13, 10, '$'
%endif
help_text   db 'Arrows, PgUp, PgDn, Home, End   choose', 10
            db 'A letter                        next name that begins with it', 10
            db 'Enter, or two clicks            open', 10
            db 'Backspace                       out of the folder', 10
            db 'Esc                             desktop', 10
            db 'Space                           mark several files', 10, 10
            db 'F2  run a command               F6  move or rename', 10
            db 'F3  print                       F7  new folder', 10
            db 'F4  edit                        F8  delete', 10
            db 'F5  copy                        F9  look at the disk again', 10
            db 'F10 menu                        Alt+X  exit to DOS', 10, 10
            db 'Programs that Vikna finds next to itself or in PATH are on', 10
            db 'the desktop. File, "Add to desktop" puts others there.', 10
%if VERSION = 1
            db 'A click of your mouse on the display is a tap with the pen.', 0
%else
            db 'For a mouse start MOUSE before Vikna.', 0
%endif
%if VERSION = 1
about_text  db 'MidSoft Pocket Vikna 1.0', 10, 10
            db 'All the windows that fit into a jacket.', 10, 10
            db 'Programs for Vikna run here as they are: the display has', 10
            db 'two colours, the pen is the mouse. What you write into', 10
            db 'the date book beeps when it is time.', 10, 10
            db 'The source is on the floppy of Vikna 2.1.', 0
%elif VERSION = 3
about_text  db 'MidSoft Vikna 3.1', 10, 10
            db 'This product is licensed to:', 10
            db '    whoever has the floppy', 10, 10
            db '386 Enhanced Mode: the 32 bits are mostly there to be', 10
            db 'proud of. System resources: enough, for now.', 10, 10
            db 'The source is on the floppy. Change it as you like.', 0
%else
about_text  db 'MidSoft Vikna 2.1', 10, 10
            db 'A window to your computer, now in colour.', 10, 10
            db 'It wants a 286, 256 KB of memory and one free afternoon.', 10
            db 'An EGA or VGA card shows 16 colours, a CGA card two, and', 10
            db 'a green screen shows the same with characters.', 10, 10
            db 'The source is on the floppy. Change it as you like.', 0
%endif

; For each style, on a colour screen the paper and the ink
%if VERSION = 3
colours_planes db 0F0h, 1Fh, 0F0h, 1Fh, 31h, 0F0h, 70h, 70h, 0, 0, 0, 0, 0FCh, 0F2h, 0, 0F9h
%else
colours_planes db 0F0h, 1Fh, 0F0h, 1Fh, 37h, 0F0h, 0F0h, 0B0h, 0, 0, 0, 0, 0FCh, 0F2h, 0, 0F9h
%if VERSION = 1
colours_cga db 0FFh, 0, 0FFh, 0, 0FFh, 0FFh, 0FFh, 0, 0FFh, 0, 0FFh, 0, 0FFh, 0FFh, 0FFh, 0FFh
%else
colours_cga db 0FFh, 0, 0FFh, 0, 0, 0FFh, 0FFh, 0, 0FFh, 0, 0FFh, 0, 0FFh, 0FFh, 0FFh, 0FFh
%endif
colours_text db 7, 70h, 7, 70h, 7, 7, 7, 70h, 7, 70h, 7, 70h, 7, 7, 7, 7
%endif

%include "shell.inc"
%include "vikna.icn"
%if VERSION > 1
%include "vikna16.icn"
%endif
name_dates  db 'DATEBOOK.TXT', 0
%if VERSION < 3
font:
    incbin "font_8x8.bin"
%endif

menu_now    db 0
line_now    db 0
instead     db 0
button      dw 0            ; of the mouse
click_at    dw 0
clicks      db 0
last_click  dw 0
%ifdef KEEP_ITEMS
keep_items  db 0
%endif
at_home     db 0            ; the desktop or a folder waits for a key
percent     db 0
due_now     db '2000-01-01 00:00'
due_checked times DATE_SIZE db '0'
due_shown   db 0            ; lines of the time `due_checked` that have been shown, 255 all
due_same    db 0
text_end:

section .bss
bss_start:
guest       resb 1          ; a program with windows is running
painter     resd 1          ; draws cells of the style CANVAS for it
guest_new   resb 1          ; it has drawn something
guest_frame resw 1
guest_call  resw 1
guest_vector resd 1
guest_since resw 1
guest_text  resb 260
guest_answer resb 54
SHELL_DATA
count       resw 1
chosen      resw 1
first_row   resw 1
free_kb     resw 2
folder      resb PATH_SIZE
menu_do     resw 1
links_end   resw 1
items_left  resw 1
cell_count  resw 1
height      resw 1          ; of a character
letters     resw 2          ; where the shapes of the characters are
cell        resw 1
cell_at     resw 1
pointer_x   resw 1
pointer_y   resw 1
kind        resb 1
mouse       resb 1
pointing    resb 1          ; the arrow is on the screen
pattern     resb 1
lines       resb 1
zones       resb 1
zone_list   resb ZONES*6
title_buffer resb 13
links       resb MAX_LINKS*PATH_SIZE
DUE_SIZE    equ 96
DUE_LETTERS equ 128
due_text    resb DUE_SIZE+DATE_SIZE
due_letters resb DUE_LETTERS
            resb 2048
stack_top:
; From here on the memory belongs to other programs while they run.
cells       resw MAX_CELLS
shown       resw MAX_CELLS
%ifndef KEEP_ITEMS
guest_end:                  ; programs with windows leave the screen to us
%endif
order       resw MAX_ITEMS+1
items       resb MAX_ITEMS*ITEM
%ifdef KEEP_ITEMS
guest_end:                  ; a palmtop has memory enough, but is slow to look for its programs again
%endif
copy_buffer resb COPY_SIZE
memory_end:
            resb 0FF00h-(text_end-start)-(memory_end-bss_start) ; an error here: it got larger than 64 KB
