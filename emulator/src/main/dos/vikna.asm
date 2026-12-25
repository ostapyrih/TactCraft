; VIKNA: a graphical shell for DOS. "Vikna" is Ukrainian for "windows".
; On a colour card it draws 640 x 200 pixels, on a green screen characters.
; Usage: VIKNA    F1 shows the keys.
;
; Everything is put into `cells` first, 80 x 25 of them like on a text screen: a character and an attribute.
; `flush` draws those that have changed. An attribute with TILE says that the character is a part of a picture.
; DS and ES point to the program all the time, except where it says so.
; Build with emulator/tools/build_dos.sh.

cpu 8086
org 100h

PAPER       equ 0           ; black on white
INK         equ 1           ; white on black: titles and what is chosen
TILE        equ 8

COLUMNS     equ 6           ; pictures in a row
ROWS        equ 4
CELL_WIDTH  equ 13
CELL_HEIGHT equ 5
SHOWN_ITEMS equ COLUMNS*ROWS

; An entry of a folder or of the desktop
I_NAME      equ 0           ; up to 12 letters and a zero
I_TYPE      equ 13
I_ICON      equ 14
I_MARK      equ 15
I_SIZE      equ 16
I_DATE      equ 20
I_REF       equ 22          ; desktop: address of the path, or the letter of a drive
ITEM        equ 24
MAX_ITEMS   equ 400

T_UP        equ 0           ; in the order in which they are shown
T_FOLDER    equ 1
T_FILE      equ 2
T_DRIVE     equ 3
T_PROGRAM   equ 4
T_DOS       equ 5

PATH_SIZE   equ 80
MAX_LINKS   equ 16
COPY_SIZE   equ 8192

start:
    cld
    mov sp, stack_top
    mov bx, memory_end
    call resize
    mov dx, ignore
    mov ax, 2523h
    int 21h
    mov dx, critical
    mov ax, 2524h
    int 21h
    call find_home
    call load_settings
    call open_screen
    call load_desktop

main:
    call draw_all
    call flush
    call get_key
    call obey
    jmp main

resize:                     ; BX = how much memory the program keeps. Carry when there is not so much.
    add bx, 15
    mov cl, 4
    shr bx, cl
    mov ah, 4Ah
    int 21h
    ret

critical:                   ; disk errors come back as errors
    mov al, 3
ignore:
    iret

; ---- Keys ----

get_key:                    ; AX = the character, or 100h + the number of a key that has none. Shows the time meanwhile.
    mov ah, 1
    int 16h
    jnz .key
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
    call draw_clock
    call flush
    jmp get_key
.key:
    xor ah, ah
    int 16h
    test al, al
    jz .special
    cmp al, 0E0h
    je .special
    xor ah, ah
    ret
.special:
    mov al, ah
    mov ah, 1
    ret

obey:                       ; AX = key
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
    dw 121h, menu_file, 120h, menu_disk, 113h, menu_programs, 131h, menu_network, 123h, menu_help, 12Dh, leave_vikna
    dw 0

current:                    ; BX = the chosen entry. Carry when there is none.
    mov bx, [chosen]
    cmp bx, [count]
    cmc
    jc .done
    shl bx, 1
    mov bx, [order+bx]
    clc
.done:
    ret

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
go_page_up:
    mov ax, -SHOWN_ITEMS
    jmp go
go_page_down:
    mov ax, SHOWN_ITEMS
go:                         ; AX = how far
    add ax, [chosen]
    jns .positive
    cmp word [chosen], COLUMNS
    jb choose.done
    xor ax, ax
.positive:
    cmp ax, [count]
    jb choose
    jmp go_end
go_home:
    xor ax, ax
    jmp choose
go_end:
    mov ax, [count]
    dec ax
    js choose.done
choose:                     ; AX. Scrolls so that it can be seen.
    mov [chosen], ax
    mov bl, COLUMNS
    div bl
    xor ah, ah              ; its row
    cmp ax, [first_row]
    jae .below
    mov [first_row], ax
.below:
    sub ax, ROWS-1
    jle .done
    cmp ax, [first_row]
    jle .done
    mov [first_row], ax
.done:
    ret

find_letter:                ; AL: goes to the next name that begins with it
    call big
    mov dl, al
    mov cx, [count]
    jcxz .done
    mov ax, [chosen]
.next:
    inc ax
    cmp ax, [count]
    jb .look
    xor ax, ax
.look:
    mov bx, ax
    shl bx, 1
    mov bx, [order+bx]
    push ax
    mov al, [bx+I_NAME]
    call big
    cmp al, dl
    pop ax
    je choose
    loop .next
.done:
    ret

big:                        ; AL
    cmp al, 'a'
    jb .done
    cmp al, 'z'
    ja .done
    sub al, 20h
.done:
    ret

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

locate:                       ; DI = the cell in row DH, column DL
    push ax
    mov al, 80
    mul dh
    mov di, ax
    mov al, dl
    xor ah, ah
    add di, ax
    shl di, 1
    add di, cells
    pop ax
    ret

put:                        ; SI = text that ends with 0, AH = attribute, DI = cell. Goes behind both.
    lodsb
    test al, al
    jz .done
    stosw
    jmp put
.done:
    ret

frame:                      ; an empty window: DH = row, DL = column, BH = height, BL = width. Keeps DX and BX.
    push dx
    mov ax, PAPER*256+0DAh
    mov cx, PAPER*256+0BFh
    mov si, 0C4h
    call .row
    push bx
    sub bh, 2
.middle:
    inc dh
    mov ax, PAPER*256+0B3h
    mov cx, ax
    mov si, ' '
    call .row
    dec bh
    jnz .middle
    pop bx
    inc dh
    mov ax, PAPER*256+0C0h
    mov cx, PAPER*256+0D9h
    mov si, 0C4h
    call .row
    pop dx
    ret
.row:                       ; AX = left, SI = middle, CX = right
    call locate
    stosw
    push cx
    mov cl, bl
    xor ch, ch
    dec cx
    dec cx
    mov ax, si
    rep stosw
    pop ax
    stosw
    ret

title:                      ; SI = text in the top line of a window of width BL at DX. Keeps DX and BX.
    call locate
    mov cl, bl
    xor ch, ch
    push di
    mov ax, INK*256+' '
    rep stosw
    pop di
    inc di
    inc di
    mov ah, INK
    jmp put

draw_all:
    mov di, cells           ; the menu bar
    mov cx, 80
    mov ax, PAPER*256+' '
    rep stosw
    mov bx, menus
.menu:
    mov si, [bx]
    lodsb
    mov dl, al
    xor dh, dh
    call locate
    mov ah, PAPER
    call put
    inc bx
    inc bx
    cmp bx, menus.end
    jb .menu
    call draw_clock
    cmp byte [in_folder], 0
    jne .folder
    mov al, [pattern]       ; the desktop
    mov ah, INK
    mov di, cells+160
    mov cx, 23*80
    rep stosw
    mov si, hint_desktop
    jmp .items
.folder:
    mov dx, 100h
    mov bx, 23*256+80
    call frame
    mov si, folder
    call title
    call draw_bar
    call draw_status
    mov si, hint_folder
.items:
    mov dx, 24*256
    call locate
    push di
    mov cx, 80
    mov ax, PAPER*256+' '
    rep stosw
    pop di
    mov ah, PAPER
    call put
    mov ax, [first_row]
    mov cl, COLUMNS
    mul cl
    mov dx, 2*256+1
.item:
    cmp ax, [count]
    jae .done
    push ax
    push dx
    call draw_item
    pop dx
    pop ax
    inc ax
    add dl, CELL_WIDTH
    cmp dl, 1+COLUMNS*CELL_WIDTH
    jb .item
    mov dl, 1
    add dh, CELL_HEIGHT
    cmp dh, 2+ROWS*CELL_HEIGHT
    jb .item
.done:
    ret

draw_item:                  ; AX = number, DX = where
    mov bx, ax
    shl bx, 1
    mov bx, [order+bx]
    mov ch, PAPER
    cmp ax, [chosen]
    jne .plain
    mov ch, INK
.plain:
    push dx
    add dl, 3
    call locate
    mov al, 18
    mul byte [bx+I_ICON]
    mov ah, ch
    or ah, TILE
    mov cl, 3
.row:
    push cx
    mov cx, 6
.tile:
    stosw
    inc al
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
    cmp cx, ROWS
    jbe .done
    mov dx, 2*256+79
    call locate
    push cx
    mov cx, 20
.track:
    mov ax, PAPER*256+0B0h
    stosw
    add di, 158
    loop .track
    pop cx
    mov ax, [first_row]
    mov bl, 18
    mul bl
    sub cx, ROWS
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
    mov dx, 22*256+2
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
    mov dx, 22*256+52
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

put_two:                    ; AX = 0 to 99
    mov cl, 10
    div cl
    add ax, '00'
    push ax
    mov ah, PAPER
    stosw
    pop ax
    mov al, ah
    mov ah, PAPER
    stosw
    ret

put_number:                 ; DX:AX
    mov si, 10
    xor cx, cx
.digit:
    mov bx, ax
    mov ax, dx
    xor dx, dx
    div si
    xchg ax, bx
    div si
    push dx
    inc cx
    mov dx, bx
    mov bx, ax
    or bx, dx
    jnz .digit
.show:
    pop ax
    add al, '0'
    mov ah, PAPER
    stosw
    loop .show
    ret

draw_clock:
    push cx
    push dx
    mov ah, 2Ah
    int 21h
    push cx
    push dx
    mov dx, 62
    call locate
    pop dx
    push dx
    mov al, dl
    xor ah, ah
    call put_two
    mov ax, PAPER*256+'.'
    stosw
    pop dx
    mov al, dh
    xor ah, ah
    call put_two
    mov ax, PAPER*256+'.'
    stosw
    pop ax
    xor dx, dx
    call put_number
    mov ah, 2Ch
    int 21h
    add di, 2
    push cx
    mov al, ch
    xor ah, ah
    call put_two
    mov ax, PAPER*256+':'
    stosw
    pop ax
    xor ah, ah
    call put_two
    pop dx
    pop cx
    ret

; ---- The real screen ----

open_screen:
    mov ax, 40h
    push ds
    mov ds, ax
    mov al, [49h]
    pop ds
    mov byte [graphics], 0
    mov word [screen], 0B000h
    cmp al, 7
    je .cleared
    mov word [screen], 0B800h
    mov byte [graphics], 1
    mov ax, 6
    int 10h
    mov dx, 3D9h
    mov al, 0Fh             ; white ink
    out dx, al
.cleared:
    mov ah, 1               ; no cursor
    mov cx, 2000h
    int 10h
forget_screen:              ; everything has to be drawn again
    mov di, shown
    mov cx, 2000
    mov ax, 0FFFFh
    rep stosw
    ret

close_screen:               ; back to a clean text screen
    mov ax, 7
    cmp byte [graphics], 0
    je .set
    mov ax, 3
.set:
    int 10h
    ret

flush:
    push es
    push bp
    mov si, cells
    mov di, shown
    mov cx, 2000
.search:
    push ds
    pop es
    repe cmpsw
    je .same
    push cx
    push si
    push di
    mov ax, [si-2]
    mov [di-2], ax
    mov bx, si
    sub bx, cells+2
    shr bx, 1               ; the number of the cell
    mov es, [screen]
    cmp byte [graphics], 0
    jne .pixels
    call flush_text
    jmp .drawn
.pixels:
    call flush_pixels
.drawn:
    pop di
    pop si
    pop cx
    jcxz .same
    jmp .search
.same:
    pop bp
    pop es
    ret

flush_text:                 ; AX = cell, BX = its number
    test ah, TILE
    jz .plain
    mov di, bx
    mov bl, al
    xor bh, bh
    mov al, [text_pictures+bx]
    mov bx, di
.plain:
    test ah, INK
    mov ah, 07h
    jz .draw
    mov ah, 70h
.draw:
    cmp al, 0B0h            ; the pattern of the desktop stays dark
    jb .store
    cmp al, 0B2h
    ja .store
    mov ah, 07h
.store:
    shl bx, 1
    mov [es:bx], ax
    ret

flush_pixels:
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
    mov bh, 0FFh            ; ink is black on paper
    test ah, INK
    jz .colour
    mov bh, 0
.colour:
    mov bl, bh
    mov dx, 1               ; from one line of the character to the next
    test ah, TILE
    jnz .tile
    xor ah, ah
    mov cl, 3
    shl ax, cl
    mov si, ax
    add si, font
    jmp .lines
.tile:
    xor ah, ah              ; 18 tiles, each picture has 144 bytes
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

; ---- Small windows ----

box:                        ; SI = title, BH = height. A window in the middle, 60 wide. DX = where.
    push si
    mov dl, 10
    mov dh, 24
    sub dh, bh
    shr dh, 1
    mov bl, 60
    call frame
    pop si
    jmp title

message:                    ; SI = text of up to three lines, separated by LF. Waits for a key.
    push si
    mov si, title_message
    mov bh, 8
    call box
    pop si
    call lines_of_text
    mov si, button_ok
    call button
    call flush
.key:
    call get_key
    cmp ax, 13
    je .done
    cmp ax, 27
    je .done
    cmp ax, ' '
    jne .key
.done:
    ret

lines_of_text:              ; SI = text, DX = window. Keeps DX.
    push dx
    add dh, 2
    add dl, 3
.line:
    call locate
    mov ah, PAPER
.next:
    lodsb
    test al, al
    jz .done
    cmp al, 10
    je .new_line
    stosw
    jmp .next
.new_line:
    inc dh
    jmp .line
.done:
    pop dx
    ret

button:                     ; SI = text, below the lines of a message
    push dx
    add dh, 6
    add dl, 3
    call locate
    pop dx
    mov ah, INK
    jmp put

confirm:                    ; SI = question. AL = 'Y', 'N' or 27.
    push si
    mov si, title_question
    mov bh, 8
    call box
    pop si
    call lines_of_text
    mov si, button_yes
    call button
    call flush
.key:
    call get_key
    cmp ax, 27
    je .done
    test ah, ah
    jnz .key
    call big
    cmp al, 'Y'
    je .done
    cmp al, 'N'
    jne .key
.done:
    push ax
    call draw_all
    call flush
    pop ax
    ret

ask:                        ; SI = question, DI = answer that is there already, up to 50 letters. Carry when there is none.
    mov [answer], di
    push si
    mov si, title_question
    mov bh, 8
    call box
    pop si
    call lines_of_text
    mov si, button_enter
    call button
    add dh, 4
    add dl, 3
.show:
    call locate
    push di
    mov cx, 54
    mov ax, INK*256+' '
    rep stosw
    pop di
    mov si, [answer]
    mov ah, INK
    call put
    mov al, 0DBh
    stosw
    push dx
    call flush
    call get_key
    pop dx
    mov di, [answer]
.end:
    cmp byte [di], 0
    je .there
    inc di
    jmp .end
.there:
    cmp ax, 27
    je .none
    cmp ax, 13
    je .enter
    cmp ax, 8
    je .back
    cmp ax, ' '
    jb .show
    test ah, ah
    jnz .show
    mov cx, di
    sub cx, [answer]
    cmp cx, 50
    jae .show
    stosb
    mov byte [di], 0
    jmp .show
.back:
    cmp di, [answer]
    je .show
    mov byte [di-1], 0
    jmp .show
.enter:
    call draw_all
    call flush
    mov di, [answer]
    cmp byte [di], 1        ; carry when zero
    ret
.none:
    call draw_all
    call flush
    stc
    ret

busy:                       ; SI = what is going on, in the bottom line
    push bx
    mov dx, 24*256
    call locate
    push di
    mov cx, 80
    mov ax, INK*256+' '
    rep stosw
    pop di
    inc di
    inc di
    mov ah, INK
    call put
    call flush
    pop bx
    ret

help:
    mov si, help_text
    jmp show_page
about:
    mov si, about_text
show_page:                  ; SI = lines
    push si
    mov si, title_help
    mov dx, 2*256+6
    mov bx, 20*256+68
    push si
    call frame
    pop si
    call title
    pop si
    call lines_of_text
    call flush
    jmp get_key

; ---- The desktop ----

show_desktop:
    cmp byte [in_folder], 0
    je .there
    jmp load_desktop
.there:
    ret

clear_items:
    xor ax, ax
    mov [count], ax
    mov [chosen], ax
    mov [first_row], ax
    ret

load_desktop:
    mov byte [in_folder], 0
    call clear_items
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
    mov ax, T_DRIVE+ICON_FLOPPY*256
    call add_drive
    inc cl
    dec ch
    jnz .floppy
.disks:
    mov cl, 'C'
.disk:
    push cx
    mov dl, cl
    sub dl, 'A'-1
    mov ah, 36h
    int 21h
    pop cx
    cmp ax, -1
    je .no_disk
    mov ax, T_DRIVE+ICON_DISK*256
    call add_drive
    inc cl
    cmp cl, 'Z'
    jbe .disk
.no_disk:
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
    mov al, T_PROGRAM
    lea si, [bx+14]
    call add_item
    pop dx
    pop bx
    add dx, PATH_SIZE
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

add_item:                   ; SI = name, AL = type, AH = icon, DX = reference. BX = the entry.
    mov bx, [count]
    cmp bx, MAX_ITEMS
    jae .full
    inc word [count]
    push ax
    mov ax, ITEM
    push dx
    mul bx
    pop dx
    shl bx, 1
    add ax, items
    mov [order+bx], ax
    mov bx, ax
    pop ax
    mov [bx+I_TYPE], ax
    mov byte [bx+I_MARK], 0
    mov [bx+I_REF], dx
    mov di, bx
    mov cx, 12
.name:
    lodsb
    stosb
    test al, al
    jz .full
    loop .name
    mov byte [di], 0
.full:
    ret

; ---- Folders ----

go_out:                     ; to the folder that contains this one, or to the desktop
    cmp byte [in_folder], 0
    je show_desktop.there
    cmp byte [folder+3], 0
    je load_desktop
open_parent:
    mov si, folder          ; it will be chosen there
    call base_name
    mov di, came_from
    mov cx, 13
    rep movsb
    mov dx, name_parent
    call change_folder
    jc load_folder
    call load_folder
    xor ax, ax
.look:
    cmp ax, [count]
    jae .done
    mov bx, ax
    shl bx, 1
    mov si, [order+bx]
    mov di, came_from
    call same_text
    je .found
    inc ax
    jmp .look
.found:
    jmp choose
.done:
    ret

same_text:                  ; SI, DI. Keeps AX. Zero flag when equal.
    push ax
.next:
    lodsb
    scasb
    jne .done
    test al, al
    jnz .next
.done:
    pop ax
    ret

change_folder:              ; DX = path. Tells when it does not work, with carry.
    mov ah, 3Bh
    int 21h
    jnc .done
    mov si, error_folder
    call message
    stc
.done:
    ret

open_drive:                 ; AL = letter
    push ax
    mov si, text_reading
    call busy
    pop ax
    mov dl, al
    sub dl, 'A'
    mov ah, 0Eh
    int 21h
    mov dx, name_root
    call change_folder
    jc load_desktop
load_folder:                ; shows the current directory of DOS
    mov byte [in_folder], 1
    call clear_items
    mov ah, 19h
    int 21h
    add al, 'A'
    mov di, folder
    stosb
    mov ax, ':\'
    stosw
    mov si, di
    xor dl, dl
    mov ah, 47h
    int 21h
    jc .failed
    mov dx, found_file
    mov ah, 1Ah
    int 21h
    mov dx, name_all
    mov cx, 10h
    mov ah, 4Eh
    int 21h
    jnc .entry
    cmp ax, 18              ; no files at all
    je .loaded
    cmp ax, 2
    je .loaded
.failed:
    mov si, error_disk
    call message
    jmp load_desktop
.entry:
    call add_file
    mov ah, 4Fh
    int 21h
    jnc .entry
.loaded:
    xor dl, dl              ; free space
    mov ah, 36h
    int 21h
    cmp ax, -1
    je .failed
    mul cx                  ; bytes in a cluster, at most 32 K
    mul bx
    mov cx, 10
.kb:
    shr dx, 1
    rcr ax, 1
    loop .kb
    mov [free_kb], ax
    mov [free_kb+2], dx
    ret

add_file:                   ; what DOS has found goes to its place in the list
    mov si, found_file+1Eh
    cmp byte [si], '.'
    jne .named
    cmp byte [si+1], '.'
    jne .done               ; the folder itself
    mov ax, T_UP+ICON_UP*256
    jmp .add
.named:
    mov ax, T_FOLDER+ICON_FOLDER*256
    test byte [found_file+15h], 10h
    jnz .add
    call kind_of_file
    mov al, T_FILE
.add:
    cmp word [count], MAX_ITEMS
    jae .done
    call add_item
    mov ax, [found_file+1Ah]
    mov [bx+I_SIZE], ax
    mov ax, [found_file+1Ch]
    mov [bx+I_SIZE+2], ax
    mov ax, [found_file+18h]
    mov [bx+I_DATE], ax
    mov dx, bx
    mov bx, [count]
    dec bx
    shl bx, 1
.sort:                      ; the last one moves up as long as it is smaller
    test bx, bx
    jz .done
    mov di, dx
    mov si, [order+bx-2]
    mov al, [di+I_TYPE]
    cmp al, [si+I_TYPE]
    ja .done
    jb .swap
.compare:
    cmpsb
    ja .swap
    jb .done
    cmp byte [si-1], 0
    jne .compare
.swap:
    mov ax, [order+bx-2]
    mov [order+bx], ax
    mov [order+bx-2], dx
    dec bx
    dec bx
    jmp .sort
.done:
    ret

base_name:                  ; SI = path, then its last part. Uses AL.
    push bx
.part:
    mov bx, si
.next:
    lodsb
    cmp al, '\'
    je .part
    cmp al, ':'
    je .part
    test al, al
    jnz .next
    mov si, bx
    pop bx
    ret

extension:                  ; SI = name. DX:AX = the three letters behind the dot, or 0. Keeps SI.
    push si
    xor ax, ax
    xor dx, dx
.next:
    lodsb
    test al, al
    jz .none
    cmp al, '.'
    jne .next
    lodsw
    test al, al
    jz .none
    mov dl, [si]
    test ah, ah
    jnz .none
    xor dl, dl
.none:
    test al, al
    jnz .done
    xor ax, ax
.done:
    pop si
    ret

kind_of_file:               ; SI = name. AH = icon. Keeps SI.
    push si
    call extension
    mov si, kinds
.next:
    cmp si, kinds.end
    jae .unknown
    cmp [si], ax
    jne .other
    cmp [si+2], dl
    je .found
.other:
    add si, 4
    jmp .next
.unknown:
    mov si, kind_unknown-3
.found:
    mov ah, [si+3]
    pop si
    ret

mark:
    call current
    jc .done
    cmp byte [bx+I_TYPE], T_FOLDER
    je .mark
    cmp byte [bx+I_TYPE], T_FILE
    jne .done
.mark:
    xor byte [bx+I_MARK], 1
    mov ax, 1
    jmp go
.done:
    ret

look_again:                 ; after another floppy went in, for example
    cmp byte [in_folder], 0
    jne reload
    jmp load_desktop
reload:                     ; the folder, and stays where it was
    cmp byte [in_folder], 0
    je .done
    push word [chosen]
    call load_folder
    pop ax
    cmp byte [in_folder], 0
    je .done
    cmp ax, [count]
    jb .choose
    jmp go_end
.choose:
    jmp choose
.done:
    ret

; ---- Opening things ----

open_item:
    call current
    jc mark.done
    mov al, [bx+I_TYPE]
    cmp al, T_UP
    je open_parent
    cmp al, T_FOLDER
    je .folder
    cmp al, T_FILE
    je .file
    cmp al, T_DRIVE
    je .drive
    cmp al, T_DOS
    je .dos
    cmp byte [bx+I_ICON], ICON_NETWORK
    jne .start
    jmp menu_network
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
    call run_file
.stay:
    jmp load_desktop
.folder:
    mov dx, bx
    call change_folder
    jc .done
    jmp load_folder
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
.file:
    cmp byte [bx+I_ICON], ICON_PROGRAM
    je .program
    cmp byte [bx+I_ICON], ICON_TEXT
    je .text
    mov si, question_text
    call confirm
    cmp al, 'Y'
    jne .done
    call current
.text:
    jmp edit_this
.program:
    mov dx, bx
    mov al, 1
    call run_file
    jmp reload
.done:
    ret

go_there:                   ; SI = path of a file: its folder becomes the current one. Carry when it is gone.
    mov di, target
    mov bx, di
.next:
    lodsb
    stosb
    cmp al, '\'
    jne .not_end
    mov bx, di
.not_end:
    test al, al
    jnz .next
    cmp bx, target
    je .fine
    cmp bx, target+3        ; the root keeps its separator
    je .cut
    dec bx
.cut:
    mov byte [bx], 0
    cmp byte [target+1], ':'
    jne .folder
    mov dl, [target]
    sub dl, 'A'
    mov ah, 0Eh
    int 21h
.folder:
    mov dx, target
    jmp change_folder
.fine:
    clc
    ret

run_file:                   ; DX = path of a program, AL = 1 to wait for a key after it
    mov [wait_after], al
    mov si, dx              ; the list of files will not survive
    mov di, target
    call add_text
    mov byte [di], 0
    mov dx, target
    mov si, dx
    push dx
    call base_name
    call extension
    pop dx
    cmp ax, 'BA'
    je .batch
    mov word [tail], 0D00h
    jmp run
.batch:
    mov si, dx
    call begin_command
    jmp run_command

begin_command:              ; a command line for the shell, beginning with SI. DI = its end.
    push si
    mov di, tail+1
    mov si, text_switch
    call add_text
    pop si
add_text:                   ; SI goes to DI, without its zero
    lodsb
    test al, al
    jz .done
    stosb
    jmp add_text
.done:
    ret

run_command:                ; DI = end of the command line
    mov byte [di], 13
    mov ax, di
    sub ax, tail+1
    mov [tail], al
    mov dx, [shell]
run:                        ; DX = program; its command line is in `tail`
    push dx
    call close_screen
    cmp byte [say_exit], 0
    je .quiet
    mov byte [say_exit], 0
    mov dx, text_exit
    mov ah, 9
    int 21h
.quiet:
    pop dx
    mov ax, cs
    mov word [block], 0
    mov word [block+2], tail
    mov [block+4], ax
    mov word [block+6], 5Ch
    mov [block+8], ax
    mov word [block+10], 6Ch
    mov [block+12], ax
    mov [old_stack], sp
    push dx
    mov bx, stack_top       ; the other program may need the rest
    call resize
    pop dx
    mov bx, block
    mov ax, 4B00h
    int 21h
    mov bx, cs
    mov ds, bx
    mov es, bx
    cli
    mov ss, bx
    mov sp, [cs:old_stack]
    sti
    cld
    pushf
    mov bx, memory_end
    call resize
    jnc .memory
    mov dx, text_memory     ; something has stayed there, and Vikna cannot go on
    mov ah, 9
    int 21h
    mov ax, 4C01h
    int 21h
.memory:
    mov word [count], 0     ; the caller reads the folder again
    popf
    pushf
    jc .no_wait
    cmp byte [wait_after], 0
    je .no_wait
    mov dx, text_any_key
    mov ah, 9
    int 21h
    xor ah, ah
    int 16h
.no_wait:
    call open_screen
    call draw_all
    popf
    jnc .done
    mov si, error_run
    call message
    stc
.done:
    ret

run_line:
    mov byte [line], 0
    mov si, question_run
    mov di, line
    call ask
    jc .done
    mov si, line
    call begin_command
    mov byte [wait_after], 1
    call run_command
    jmp look_again
.done:
    ret

need_file:                  ; BX = the chosen file. Otherwise says so, with carry.
    call current
    jc .none
    cmp byte [bx+I_TYPE], T_FILE
    je .done
.none:
    mov si, error_file
    call message
    stc
    ret
.done:
    clc
    ret

edit_file:
    call need_file
    jc run_line.done
edit_this:                  ; BX = file
    mov si, name_edit
    push bx
    mov di, program
    call find_program
    pop bx
    mov si, error_edit
    jc complain
    mov di, tail+1
    mov al, ' '
    stosb
    mov si, bx
    call add_text
    mov byte [wait_after], 0
run_found:                  ; `program`, with the command line up to DI
    mov byte [di], 13
    mov ax, di
    sub ax, tail+1
    mov [tail], al
    mov dx, program
    call run
    jmp reload

complain:
    jmp message

print_file:
    call need_file
    jc run_line.done
    push bx
    mov si, command_print
    call begin_command
    pop si
    call add_text
    mov si, command_lpt
    call add_text
    mov byte [wait_after], 1
    call run_command
    jmp reload

send_file:
    call need_file
    jc run_line.done
    call ask_port
    jc run_line.done
    call current
    mov di, tail+1
    mov si, text_send
    call add_text
    mov si, bx
    call add_text
    jmp transfer
receive_file:
    cmp byte [in_folder], 0
    mov si, error_no_folder
    je complain
    call ask_port
    jc run_line.done
    mov di, tail+1
    mov si, text_get
    call add_text
transfer:
    mov al, ' '
    stosb
    mov al, [line]
    stosb
    push di
    mov si, name_xfer
    mov di, program
    call find_program
    pop di
    mov si, error_xfer
    jc complain
    mov byte [wait_after], 1
    jmp run_found

ask_port:                   ; `line` = its digit
    mov word [line], '1'
    mov si, question_port
    mov di, line
    call ask
    jc .done
    cmp byte [line], '1'
    jb .done
    cmp byte [line], '5'
    cmc
.done:
    ret

format_floppy:
    mov si, command_format
    jmp floppy_command
; ---- Network: the programs are on their own floppy ----

net_running:                ; carry when there is no packet driver
    push es
    mov al, 60h
.next:
    push ax
    mov ah, 35h
    int 21h
    lea di, [bx+3]
    mov si, driver_mark
    mov cx, 8
    repe cmpsb
    pop ax
    je .done                ; without carry
    inc al
    cmp al, 80h
    jb .next
    stc
.done:
    pop es
    ret

net_start:                  ; The driver must stay in memory, so DOS gets it when Vikna has gone. Then Vikna comes back.
    call net_running
    mov si, error_net_on
    jnc .complain
    mov si, name_net
    mov di, program
    call find_program
    mov si, error_net
    jc .complain
    mov si, question_net
    call ask_number
    jc .done
    cmp byte [line], 0
    mov si, error_number
    je .complain
    mov si, home
    call go_there
    call close_screen
    mov di, tail
    mov si, text_net
    call add_text
    mov si, line
    call add_text
    mov si, text_vikna
    call add_text
    mov byte [di], 0
    mov si, tail            ; as if somebody had typed it; the buffer has room for 15 keys and this has at most 14
    mov ax, 40h
    mov es, ax
    mov di, 1Eh
    xor ah, ah
    cli
    mov [es:1Ah], di
.key:
    lodsb
    test al, al
    jz .typed
    stosw
    jmp .key
.typed:
    mov [es:1Ch], di
    sti
    mov ax, 4C00h
    int 21h
.complain:
    jmp message
.done:
    ret

ask_number:                 ; SI = question. `line` = 1 to 254, or empty. Carry when there is none.
    mov byte [line], 0
    mov di, line
    call ask
    jc .done
    mov si, line
    xor cx, cx
    cmp byte [si], 0
    je .done
.digit:
    lodsb
    test al, al
    jz .end
    sub al, '0'
    cmp al, 9
    ja .bad
    xor ah, ah
    xchg ax, cx
    mov dx, 10
    mul dx
    add cx, ax
    cmp cx, 254
    jbe .digit
.bad:
    mov si, error_number
    call message
    stc
    ret
.end:
    jcxz .bad
    clc
.done:
    ret

net_share:
    mov byte [line], 0
    mov si, name_share
    mov di, text_space
    jmp net_run
net_open:
    mov si, question_open
    mov bx, name_ftp
    jmp net_other
net_ping:
    mov si, question_ping
    mov bx, name_ping
net_other:
    push bx
    call ask_number
    pop si
    jc ask_number.done
    cmp byte [line], 0
    je ask_number.done
    mov di, text_address
    jmp net_run
net_talk:
    mov si, question_talk
    call ask_number
    jc ask_number.done
    mov si, name_chat
    mov di, text_space
    jmp net_run
net_gate:
    call ask_port
    jc ask_number.done
    mov si, name_gate
    mov di, text_space
net_run:                    ; SI = program, DI = what goes between its name and `line`
    push di
    push si
    mov di, program
    call find_program
    pop ax
    mov si, error_net
    jc .complain
    call net_running
    mov si, error_net_off
    jc .complain
    mov si, program
    call begin_command
    pop si
    call add_text
    mov si, line
    call add_text
    mov byte [wait_after], 1
    call run_command
    jmp look_again
.complain:
    pop di
    jmp message

copy_floppy:
    mov si, command_diskcopy
floppy_command:
    push si
    mov word [line], 'A'
    mov si, question_drive
    mov di, line
    call ask
    pop si
    jc .done
    mov al, [line]
    call big
    cmp al, 'A'
    je .drive
    cmp al, 'B'
    jne .done
.drive:
    push ax
    call begin_command
    pop ax
    stosb
    mov al, ':'
    stosb
    mov byte [wait_after], 1
    call run_command
    jmp look_again
.done:
    ret

leave_vikna:
    mov si, question_leave
    call confirm
    cmp al, 'Y'
    jne floppy_command.done
    call close_screen
    mov ax, 4C00h
    int 21h

; ---- Files ----

count_marked:               ; AX
    xor ax, ax
    mov cx, [count]
    jcxz .done
    mov bx, items
.next:
    add al, [bx+I_MARK]
    adc ah, 0
    add bx, ITEM
    loop .next
.done:
    ret

targets:                    ; SI = what to do with each file or folder BX that is marked, or with the chosen one.
    mov [action], si        ; It returns carry to stop.
    call count_marked
    test ax, ax
    jz .one
    mov cx, [count]
    mov bx, items
.next:
    cmp byte [bx+I_MARK], 0
    je .skip
    push cx
    push bx
    call [action]
    pop bx
    pop cx
    jc .done
.skip:
    add bx, ITEM
    loop .next
.done:
    ret
.one:
    call current
    jmp [action]

need_targets:               ; carry when there is nothing to work on
    cmp byte [in_folder], 0
    je .none
    call count_marked
    test ax, ax
    jnz .fine
    call current
    jc .none
    cmp byte [bx+I_TYPE], T_UP
    je .none
.fine:
    clc
    ret
.none:
    mov si, error_file
    call message
    stc
    ret

move_items:
    mov byte [moving], 1
    mov si, question_move
    jmp transport
copy_items:
    mov byte [moving], 0
    mov si, question_copy
transport:
    push si
    call need_targets
    pop si
    jc .done
    mov byte [line], 0
    mov di, line
    call ask
    jc .done
    call find_directory
    mov si, error_no_folder
    jc .complain
    call count_marked
    cmp ax, 2
    jb .go
    cmp byte [dest_folder], 0
    mov si, error_many
    je .complain
.go:
    mov si, transport_one
    call targets
    jmp reload
.complain:
    call message
.done:
    ret

find_directory:             ; `line` is a folder, which then ends with a separator, or a new name. Carry when neither.
    mov di, line
.end:
    inc di
    cmp byte [di], 0
    jne .end
    mov byte [dest_folder], 1
    mov al, [di-1]
    cmp al, ':'
    je .fine
    cmp al, '\'
    jne .ask
    dec di
    cmp di, line
    je .root
    cmp byte [di-1], ':'
    je .root
    mov byte [di], 0
    call .attributes
    jc .missing
    test cl, 10h
    jz .missing
.root:
    mov word [di], '\'
.fine:
    clc
    ret
.ask:
    call .attributes
    jc .new
    test cl, 10h
    jnz .root
.name:
    mov byte [dest_folder], 0
    clc
    ret
.new:
    cmp ax, 2               ; no such file yet, but its folder is there
    je .name
.missing:
    stc
    ret
.attributes:
    mov dx, line
    mov ax, 4300h
    int 21h
    ret

transport_one:              ; BX = file or folder
    mov si, line
    mov di, target
    call add_text
    cmp byte [dest_folder], 0
    je .named
    mov si, bx
    call add_text
.named:
    mov byte [di], 0
    mov [entry], bx
    mov si, bx              ; copying a file onto itself would destroy it
    mov di, real_source
    mov ah, 60h
    int 21h
    mov si, target
    mov di, real_target
    mov ah, 60h
    int 21h
    jc .failed
    mov si, real_source
    mov di, real_target
    call same_text
    mov si, error_same
    je .stop
    mov si, text_copying
    cmp byte [moving], 0
    je .say
    mov si, text_moving
.say:
    call busy
    mov bx, [entry]
    cmp byte [bx+I_TYPE], T_FOLDER
    je .folder
    mov dx, target
    mov ax, 4300h
    int 21h
    jc .new
    test cl, 10h
    jnz .failed
    mov si, question_replace
    call confirm
    cmp al, 27
    stc
    je .return
    cmp al, 'N'
    clc
    je .return
    jmp .copy
.new:
    cmp byte [moving], 0
    je .copy
    call .rename
    jnc .return
.copy:                      ; also moves to another drive
    mov ax, [entry]
    mov [from], ax
    call copy_file
    mov si, error_copy
    jc .stop
    cmp byte [moving], 0
    je .fine
    mov dx, [entry]
    mov ah, 41h
    int 21h
    jc .failed
.fine:
    clc
.return:
    ret
.folder:
    cmp byte [moving], 0
    je .tree
    call .rename
    jnc .return
    mov si, error_move
    jmp .stop
.tree:
    mov si, real_source     ; a folder that goes into itself would never end
    mov di, real_target
.compare:
    lodsb
    test al, al
    jz .compared
    scasb
    je .compare
    jmp .apart
.compared:
    cmp byte [di], '\'
    mov si, error_inside
    je .stop
.apart:
    mov byte [deleting], 0
    mov si, bx
    call begin_tree
    call walk_tree
    mov si, error_copy
    jc .stop
    ret
.rename:
    mov dx, [entry]
    mov di, target
    mov ah, 56h
    int 21h
    ret
.failed:
    mov si, error_change
.stop:
    call message
    stc
    ret

copy_file:                  ; [from] to `target`. Carry when it fails; then there is no half of a file.
    mov dx, [from]
    mov ax, 3D00h
    int 21h
    jc .done
    mov [source], ax
    mov dx, target
    xor cx, cx
    mov ah, 3Ch
    int 21h
    jc .close_source
    mov [copy], ax
.next:
    mov bx, [source]
    mov cx, COPY_SIZE
    mov dx, copy_buffer
    mov ah, 3Fh
    int 21h
    jc .broken
    test ax, ax
    jz .complete
    mov cx, ax
    mov bx, [copy]
    mov ah, 40h
    int 21h
    jc .broken
    cmp ax, cx
    je .next
.broken:
    mov bx, [copy]
    mov ah, 3Eh
    int 21h
    mov dx, target
    mov ah, 41h
    int 21h
    stc
.close_source:
    pushf
    mov bx, [source]
    mov ah, 3Eh
    int 21h
    popf
.done:
    ret
.complete:
    mov bx, [source]        ; it keeps its date
    mov ax, 5700h
    int 21h
    mov bx, [copy]
    mov ax, 5701h
    int 21h
    mov ah, 3Eh
    int 21h
    jmp .close_source

new_folder:
    cmp byte [in_folder], 0
    mov si, error_no_folder
    je .complain
    mov byte [line], 0
    mov si, question_folder
    mov di, line
    call ask
    jc .done
    mov dx, line
    mov ah, 39h
    int 21h
    jnc .made
    mov si, error_change
    call message
.made:
    jmp reload
.complain:
    call message
.done:
    ret

delete_items:
    cmp byte [in_folder], 0
    je remove_link
    call need_targets
    jc new_folder.done
    call count_marked
    mov si, question_delete_all
    cmp ax, 1
    ja .ask
    mov si, question_delete
.ask:
    call confirm
    cmp al, 'Y'
    jne new_folder.done
    mov si, delete_one
    call targets
    jmp reload

delete_one:                 ; BX
    mov dx, bx
    cmp byte [bx+I_TYPE], T_FOLDER
    je .folder
    mov ah, 41h
    int 21h
    jnc .done
.failed:
    mov si, error_change
    call message
    stc
.done:
    ret
.folder:
    mov ah, 3Ah
    int 21h
    jnc .done
    cmp ax, 5
    jne .failed
    push bx
    mov si, question_tree
    call confirm
    pop bx
    cmp al, 'Y'
    clc
    jne .done
    push bx
    mov si, text_deleting
    call busy
    pop si
    mov byte [deleting], 1
    call begin_tree
    call walk_tree
    jc .failed
    ret

; ---- Folders with everything in them ----

begin_tree:                 ; SI = the folder. `target` is where it goes.
    mov di, tree
    call add_text
    mov byte [di], 0
    mov [tree_end], di
    mov di, target-1
.end:
    inc di
    cmp byte [di], 0
    jne .end
    mov [target_end], di
    ret

walk_tree:                  ; copies `tree` to `target`, or deletes it. Carry when it fails.
    cmp word [tree_end], tree+100
    jae .too_deep
    cmp word [target_end], target+100
    jae .too_deep
    push word [tree_end]
    push word [target_end]
    sub sp, 44              ; what DOS finds in this folder
    mov bp, sp
    cmp byte [deleting], 0
    jne .look
    mov dx, target
    mov ah, 39h
    int 21h                 ; if it is there already, the files join the others
.look:
    mov di, [tree_end]
    mov si, text_every
    call add_text
    mov byte [di], 0
    mov ah, 1Ah
    mov dx, bp
    int 21h
    mov dx, tree
    mov cx, 16h
    mov ah, 4Eh
    int 21h
.entry:
    jc .end
    cmp byte [bp+1Eh], '.'
    je .next
    mov di, [bp+46]
    call .add_name
    mov [tree_end], di
    mov di, [bp+44]
    call .add_name
    mov [target_end], di
    test byte [bp+15h], 10h
    jnz .folder
    cmp byte [deleting], 0
    jne .delete
    mov word [from], tree
    call copy_file
    jc .leave
    jmp .next
.delete:
    mov dx, tree
    mov ah, 41h
    int 21h
    jc .leave
    jmp .next
.folder:
    push bp
    call walk_tree
    pop bp
    jc .leave
.next:
    mov ah, 1Ah
    mov dx, bp
    int 21h
    mov ah, 4Fh
    int 21h
    jmp .entry
.end:
    cmp byte [deleting], 0  ; clears carry
    je .leave
    mov di, [bp+46]
    mov byte [di], 0
    mov dx, tree
    mov ah, 3Ah
    int 21h
.leave:
    lea sp, [bp+44]
    pop word [target_end]
    pop word [tree_end]
    ret
.too_deep:
    stc
    ret
.add_name:
    mov al, '\'
    stosb
    lea si, [bp+1Eh]
    call add_text
    mov byte [di], 0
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
    mov byte [pattern], 0B1h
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

; ---- Where things are ----

find_home:                  ; the folder of this program, the shell and PATH, from the environment
    mov word [shell], name_shell
    mov word [search], 0
    push ds
    mov ds, [2Ch]
    xor si, si
.variable:
    cmp byte [si], 0
    je .end
    cmp word [si], 'CO'
    jne .not_shell
    cmp word [si+2], 'MS'
    jne .not_shell
    cmp word [si+6], 'C='
    jne .not_shell
    push si
    add si, 8
    mov di, shell_path
    mov [cs:shell], di
.copy:
    lodsb
    stosb
    test al, al
    jnz .copy
    pop si
.not_shell:
    cmp word [si], 'PA'
    jne .skip
    cmp word [si+2], 'TH'
    jne .skip
    cmp byte [si+4], '='
    jne .skip
    lea ax, [si+5]
    mov [cs:search], ax
.skip:
    lodsb
    test al, al
    jnz .skip
    jmp .variable
.end:
    add si, 3
    mov di, home
    mov bx, di
.home:
    lodsb
    stosb
    cmp al, '\'
    jne .not_separator
    mov bx, di
.not_separator:
    test al, al
    jnz .home
    mov byte [es:bx], 0
    pop ds
    ret

find_program:               ; SI = its name, DI = room for the path. Looks next to VIKNA, then in PATH. Carry when missing.
    mov [wanted], si
    mov [room], di
    push si
    mov si, home
    call add_text
    pop si
    call add_text
    call .try
    jnc .done
    mov si, [search]
    test si, si
    jz .missing
.folder:
    mov di, [room]
    push ds
    mov ds, [2Ch]
.letter:
    lodsb
    cmp al, ';'
    je .end
    test al, al
    jz .end
    stosb
    jmp .letter
.end:
    pop ds
    cmp di, [room]
    je .next
    push ax
    push si
    cmp byte [di-1], '\'
    je .name
    mov al, '\'
    stosb
.name:
    mov si, [wanted]
    call add_text
    call .try
    pop si
    pop ax
    jnc .done
.next:
    test al, al
    jnz .folder
.missing:
    stc
.done:
    ret
.try:
    mov byte [di], 0
    mov dx, [room]
    mov ax, 4300h
    int 21h
    ret

; ---- Texts ----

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
            dw leave_vikna
            db 'Exit to DOS', 0, 'Alt+X', 0
.disk       db 8, ' Disk ', 0, 3
            dw look_again
            db 'Look again', 0, 'F9', 0
            dw copy_floppy
            db 'Copy a floppy...', 0, 0
            dw format_floppy
            db 'Format floppy...', 0, 0
.programs   db 15, ' Desktop ', 0, 3
            dw show_desktop
            db 'Show desktop', 0, 'Esc', 0
            dw next_pattern
            db 'Other pattern', 0, 0
            dw remove_link
            db 'Remove program', 0, 'Del', 0
.network    db 25, ' Network ', 0, 6
            dw net_start
            db 'Start network...', 0, 0
            dw net_share
            db 'Share my files', 0, 0
            dw net_open
            db 'Files of a computer...', 0, 0
            dw net_talk
            db 'Talk...', 0, 0
            dw net_ping
            db 'Does it answer?...', 0, 0
            dw net_gate
            db 'Join by radio...', 0, 0
.help       db 35, ' Help ', 0, 2
            dw help
            db 'Keys', 0, 'F1', 0
            dw about
            db 'About Vikna', 0, 0

; name of the file, icon, title
known       db 'EDIT.COM', 0, 0, 0, 0, 0, ICON_EDIT, 'Editor', 0, 0, 0, 0, 0, 0, 0
            db 'TERM.COM', 0, 0, 0, 0, 0, ICON_TERMINAL, 'Terminal', 0, 0, 0, 0, 0
            db 'COMM.COM', 0, 0, 0, 0, 0, ICON_PHONE, 'Modem calls', 0, 0
            db 'BBS.COM', 0, 0, 0, 0, 0, 0, ICON_BOARD, 'BBS', 0, 0, 0, 0, 0, 0, 0, 0, 0, 0
            db 'PBX.COM', 0, 0, 0, 0, 0, 0, ICON_EXCHANGE, 'Exchange', 0, 0, 0, 0, 0
            db 'MSC.COM', 0, 0, 0, 0, 0, 0, ICON_TOWER, 'Mobile net', 0, 0, 0
            db 'NET.BAT', 0, 0, 0, 0, 0, 0, ICON_NETWORK, 'Network', 0, 0, 0, 0, 0, 0
.end:

kinds       db 'COM', ICON_PROGRAM, 'EXE', ICON_PROGRAM, 'BAT', ICON_PROGRAM
            db 'TXT', ICON_TEXT, 'ASM', ICON_TEXT, 'INC', ICON_TEXT, 'INI', ICON_TEXT, 'CFG', ICON_TEXT
            db 'LOG', ICON_TEXT, 'DIR', ICON_TEXT, 'DOC', ICON_TEXT, 'BAS', ICON_TEXT, 'ME', 0, ICON_TEXT
.end:
kind_unknown db ICON_FILE

name_dos    db 'DOS prompt', 0
name_drive  db 'Disk A:', 0
name_parent db '..', 0
name_root   db '\', 0
name_all    db '*.*', 0
name_edit   db 'EDIT.COM', 0
name_xfer   db 'XFER.COM', 0
name_net    db 'NET.BAT', 0
name_share  db 'SHARE.BAT', 0
name_ftp    db 'FTP.EXE', 0
name_chat   db 'CHAT.BAT', 0
name_ping   db 'PING.EXE', 0
name_gate   db 'GATE.COM', 0
text_vikna  db 13, 'VIKNA', 13, 0
text_net    db 'NET ', 0
text_space  db ' ', 0
text_address db ' 192.168.1.', 0
driver_mark db 'PKT DRVR'
name_shell  db 'COMMAND.COM', 0
name_settings db 'VIKNA.INI', 0

title_message db 'Vikna', 0
title_question db 'Vikna asks', 0
title_help  db 'MidSoft Vikna 1.0', 0
button_ok   db ' OK (Enter) ', 0
button_yes  db ' Yes (Y) ', 0B3h, ' No (N) ', 0B3h, ' Cancel (Esc) ', 0
button_enter db ' OK (Enter) ', 0B3h, ' Cancel (Esc) ', 0
hint_desktop db ' Arrows choose   Enter opens   F10 menu   F1 help', 0
hint_folder db ' Enter open  Backspace up  Space mark  F5 copy  F6 move  F8 delete  F10 menu', 0
text_bytes  db ' bytes  ', 0
text_entries db ' entries, ', 0
text_free   db ' KB free', 0
text_reading db 'Reading the disk...', 0
text_copying db 'Copying...', 0
text_moving db 'Moving...', 0
text_deleting db 'Deleting...', 0
text_every  db '\*.*', 0
text_added  db 'It is on the desktop now.', 0
text_switch db ' /C ', 0
text_send   db ' SEND ', 0
text_get    db ' GET', 0
text_exit   db 'Type EXIT to return to Vikna.', 13, 10, '$'
text_memory db 13, 10, 'That program has kept the memory of Vikna. Restart the computer to use it again.', 13, 10, '$'
text_any_key db 13, 10, 'Press any key to return to Vikna.$'
command_print db 'COPY /B ', 0
command_lpt db ' LPT1', 0
command_format db 'FORMAT ', 0
command_diskcopy db 'DISKCOPY ', 0
question_run db 'What should DOS do?', 0
question_port db 'Through which COM port, 1 to 4?', 0
question_net db 'Which number should this computer have, 1 to 254?', 10, 'No two in the network may have the same.', 0
question_open db 'Whose files, 1 to 254? User and password: guest', 0
question_ping db 'Which computer, 1 to 254?', 0
question_talk db 'Call which computer, 1 to 254?', 10, 'Leave it empty to wait for a call.', 0
question_drive db 'Which drive, A or B?', 0
question_leave db 'Leave Vikna and go to DOS?', 0
question_text db 'Vikna does not know this kind of file.', 10, 'Open it as text?', 0
question_copy db 'Copy to which folder, drive or new name?', 0
question_move db 'Move to which folder, or rename to what?', 0
question_folder db 'Name of the new folder?', 0
question_replace db 'There is such a file already. Replace it?', 0
question_delete db 'Delete it for good?', 0
question_delete_all db 'Delete everything that is marked for good?', 0
question_tree db 'The folder is not empty.', 10, 'Delete it with everything inside?', 0
question_link db 'Take it off the desktop? The program itself stays.', 0
error_folder db 'That folder cannot be opened.', 10, 'Is there a disk in the drive?', 0
error_disk  db 'The disk cannot be read.', 0
error_file  db 'Choose a file in a folder first.', 0
error_no_folder db 'There is no such folder.', 10, 'Open a disk and a folder first.', 0
error_many  db 'Several files need a folder to go to.', 0
error_same  db 'That is the same file.', 0
error_inside db 'A folder cannot go into itself.', 0
error_copy  db 'It could not be copied.', 10, 'Is the disk full or protected?', 0
error_move  db 'A folder can only be moved on its own disk.', 10, 'Copy it and delete the old one.', 0
error_change db 'DOS refuses. Is the disk protected,', 10, 'or is there such a name already?', 0
error_run   db 'The program could not be started.', 10, 'There may be too little memory.', 0
error_edit  db 'Vikna needs EDIT.COM for this. It is on the Office', 10, 'and Programming floppies: copy it to C:\FREEDOS.', 0
error_xfer  db 'Vikna needs XFER.COM for this. It is on the FreeDOS', 10, 'floppy: copy it to C:\FREEDOS.', 0
error_net   db 'Vikna needs the Network floppy (Hayloft) for this.', 10, 'Put it in and run its INSTALL.', 0
error_net_on db 'The network is running already.', 0
error_net_off db 'The network is not running.', 10, 'Choose "Start network" first.', 0
error_number db 'It must be a number from 1 to 254.', 0
error_program db 'Only programs can go to the desktop.', 0
error_links db 'There is no more room on the desktop.', 0
error_fixed db 'Only programs that you have added can be removed.', 0
error_settings db 'This cannot be kept, because the disk is protected.', 10, 'Copy Vikna to the hard disk with INSTALL.', 0

help_text   db 'Arrows, PgUp, PgDn, Home, End   choose', 10
            db 'A letter                        next name that begins with it', 10
            db 'Enter                           open', 10
            db 'Backspace                       out of the folder', 10
            db 'Esc                             desktop', 10
            db 'Space                           mark several files', 10, 10
            db 'F2  run a command               F6  move or rename', 10
            db 'F3  print                       F7  new folder', 10
            db 'F4  edit                        F8  delete', 10
            db 'F5  copy                        F9  look at the disk again', 10
            db 'F10 menu                        Alt+X  exit to DOS', 10, 10
            db 'Programs that Vikna finds next to itself or in PATH are on', 10
            db 'the desktop. File, "Add to desktop" puts others there.', 0
about_text  db 'MidSoft Vikna 1.0', 10, 10
            db 'A window to your computer.', 10, 10
            db 'It wants an 8088, 256 KB of memory and one free afternoon.', 10
            db 'Pictures need a CGA card. A green screen shows the same', 10
            db 'with characters.', 10, 10
            db 'The source is on the floppy. Change it as you like.', 0

%include "vikna.icn"

font:
    incbin "font_8x8.bin"

last_look   dw 0
menu_now    db 0
line_now    db 0
in_folder   db 0
wait_after  db 0
say_exit    db 0

section .bss
screen      resw 1
menu_do     resw 1
answer      resw 1
shell       resw 1
search      resw 1
wanted      resw 1
room        resw 1
action      resw 1
entry       resw 1
source      resw 1
from        resw 1
tree_end    resw 1
target_end  resw 1
copy        resw 1
links_end   resw 1
old_stack   resw 1
count       resw 1
chosen      resw 1
first_row   resw 1
free_kb     resw 2
block       resw 7
graphics    resb 1
pattern     resb 1
lines       resb 1
moving      resb 1
deleting    resb 1
tree        resb 144
dest_folder resb 1
came_from   resb 13
title_buffer resb 13
found_file  resb 43
line        resb 56
tail        resb 130
folder      resb PATH_SIZE
home        resb 130
program     resb 144
target      resb 144
shell_path  resb 130
real_source resb 130
real_target resb 130
found       resb 6*130
links       resb MAX_LINKS*PATH_SIZE
            resb 2048
stack_top:
; From here on the memory belongs to other programs while they run.
order       resw MAX_ITEMS+1
items       resb MAX_ITEMS*ITEM
cells       resw 2000
shown       resw 2000
copy_buffer resb COPY_SIZE
memory_end:
