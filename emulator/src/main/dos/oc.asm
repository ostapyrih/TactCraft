; OC: Otaman Commander, two folders side by side for computers without a mouse.
; Usage: OC    F1 shows the keys.
; Most of the work is done by shell.inc, which the graphical shell Vikna uses, too.
; Build with emulator/tools/build_dos.sh.

cpu 8086
org 100h

%define SELF 'Otaman'
%define SELF_NAME 'OC'
%define LEAVING 'Leave Otaman and go to DOS?'
%define TWO_FOLDERS
COLUMNS     equ 1
CELLS       equ 2000
CLOCK_AT    equ 62
LIST_ROWS   equ 18
HALF        equ 40

PANEL       equ 2           ; more styles
PANEL_INK   equ 3
MARKED      equ 4
MARKED_INK  equ 5
HEAD        equ 6
LINE        equ 8
KEY         equ 9

ICON_FOLDER equ 0           ; only kinds here
ICON_UP     equ 0
ICON_PROGRAM equ 1
ICON_TEXT   equ 2
ICON_FILE   equ 3
ICON_EDIT   equ 1
ICON_TERMINAL equ 1
ICON_PHONE  equ 1
ICON_BOARD  equ 1
ICON_EXCHANGE equ 1
ICON_TOWER  equ 1
ICON_NETWORK equ 1
ICON_MAIL   equ 1
ICON_TALK   equ 1

start:
    cld
    mov sp, stack_top
    mov bx, memory_end
    call resize
    jnc .memory
    mov dx, text_little
    mov ah, 9
    int 21h
    mov ax, 4C01h
    int 21h
.memory:
    mov dx, ignore
    mov ax, 2523h
    int 21h
    mov dx, critical
    mov ax, 2524h
    int 21h
    mov byte [in_folder], 1
    mov byte [last_row], 24
    mov word [rows], LIST_ROWS
    mov byte [side], 0
    mov byte [command], 0
    call find_home
    call open_screen
    call load_folder
    mov si, folder          ; both sides begin with the same
    mov di, other_panel
    mov cx, PATH_SIZE
    rep movsb
    mov word [other_panel+O_CHOSEN], 0
    call load_other

main:
    call draw_all
    call flush
    call get_key
    call obey
    jmp main

; ---- Keys ----

get_key:                    ; AX = the character, or 100h + the number of a key that has none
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
    jnz .search
    cmp al, ' '
    jb .done
    mov di, command-1       ; it goes to the command line
.end:
    inc di
    cmp byte [di], 0
    jne .end
    cmp di, command+100
    jae .done
    xor ah, ah
    stosw
.done:
    ret
.search:                    ; Alt and a letter
    mov si, alt_letters
    sub al, 10h
    jb .done
    cmp al, alt_letters.end-alt_letters
    jae .done
    xor ah, ah
    add si, ax
    lodsb
    cmp al, ' '
    je .done
    jmp find_letter

alt_letters db 'QWERTYUIOP    ASDFGHJKL     ZXCVBNM'
.end:

keys:
    dw 148h, go_up, 150h, go_down, 147h, go_home, 14Fh, go_end, 149h, go_page_up, 151h, go_page_down
    dw 14Bh, go_page_up, 14Dh, go_page_down, 13, enter, 27, clear_command, 8, backspace, 9, other_side
    dw 152h, mark, 12h, reload, 168h, drive_left, 169h, drive_right
    dw 13Bh, help, 13Ch, programs, 13Dh, view_file, 13Eh, edit_file, 13Fh, copy_items, 140h, move_items
    dw 141h, new_folder, 142h, delete_items, 153h, delete_items, 143h, commands, 144h, leave
    dw 0

go_up:
    mov ax, -1
    jmp go
go_down:
    mov ax, 1
    jmp go

clear_command:
    mov byte [command], 0
    ret

backspace:
    mov di, command
    cmp byte [di], 0
    je .out
.end:
    inc di
    cmp byte [di], 0
    jne .end
    mov byte [di-1], 0
.done:
    ret
.out:
    cmp byte [folder+3], 0
    je .done
    jmp open_parent

enter:
    mov si, command
    cmp byte [si], 0
    jne .run
    jmp open_item
.run:
    call begin_command
    mov byte [command], 0
    mov byte [wait_after], 1
    call run_command
    jmp reload

view_file:
    call need_file
    jc backspace.done
    push bx
    mov si, command_view
    call begin_command
    pop si
    call add_text
    mov byte [wait_after], 1
    call run_command
    jmp reload

; ---- The two sides. The side that is worked on is always in `panel`, `order` and `items`. ----

swap:
    mov si, panel
    mov di, other_panel
    mov cx, PANEL_SIZE/2
    call .words
    mov si, order
    mov di, other_order
    mov cx, (LIST_SIZE+1)/2
.words:
    mov ax, [di]
    xchg ax, [si]
    stosw
    inc si
    inc si
    loop .words
    ret

other_side:
    call swap
    xor byte [side], 1
enter_folder:               ; makes `folder` the current one of DOS. Carry when it is gone.
    mov dl, [folder]
    sub dl, 'A'
    mov ah, 0Eh
    int 21h
    mov dx, folder
    mov ah, 3Bh
    int 21h
    ret

load_other:                 ; without a word when its floppy is gone
    mov byte [quiet], 1
    call swap
    push word [chosen]
    call enter_folder
    jnc .there
    call load_desktop
    jmp .loaded
.there:
    call load_folder
.loaded:
    pop ax
    call choose_near
    call swap
    call enter_folder
    mov byte [quiet], 0
    ret

choose_near:                ; AX, or the last one
    cmp word [count], 0
    je .done
    cmp ax, [count]
    jb .choose
    jmp go_end
.choose:
    jmp choose
.done:
    ret

look_again:
reload:                     ; both, because the other one may be the same folder
    push word [chosen]
    call load_folder
    pop ax
    call choose_near
    jmp load_other

load_desktop:               ; there is none: the side stays empty
    call clear_items
    mov word [free_kb], 0
    mov word [free_kb+2], 0
open_special:
remove_link:
no_zones:
button_done:
    ret

suggest_target:             ; `line` = the folder on the other side
    mov byte [line], 0
    mov si, other_panel
    mov di, folder
    call same_text
    je .done
    mov si, other_panel
    mov cx, 50
.length:
    lodsb
    test al, al
    jz .fits
    loop .length
.done:
    ret
.fits:
    mov si, other_panel
    mov di, line
    call add_text
    mov byte [di], 0
    ret

drive_left:
    mov al, 0
    jmp drive
drive_right:
    mov al, 1
drive:                      ; AL = side
    push ax
    mov word [line], 0
    mov si, question_side
    mov di, line
    call ask
    pop ax
    jc .done
    cmp al, [side]
    je .here
    call other_side
    call .here
    jmp other_side
.here:
    mov al, [line]
    call big
    cmp al, 'A'
    jb .done
    cmp al, 'Z'
    ja .done
    call open_drive
    cmp word [count], 0
    jne .done
    call enter_folder       ; it may not have worked: back to where we were
    jc .done
    jmp load_folder
.done:
    ret

; ---- Menus ----

programs:                   ; those that can be found
    mov word [menu_end], menu_made
    mov bx, known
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
    mov di, [menu_end]
    mov ax, start_program
    stosw
    lea ax, [bx+14]
    stosw
    mov ax, dx
    stosw
    mov [menu_end], di
    add dx, PATH_SIZE
.missing:
    add bx, 27
    cmp bx, known.networks  ; these have a menu
    jb .known
    mov di, [menu_end]
    mov ax, network
    stosw
    mov ax, text_network
    stosw
    xor ax, ax
    stosw
    stosw
    mov si, menu_made
    mov dx, title_programs
    jmp menu

network:
    mov si, menu_network
    mov dx, title_network
    jmp menu
commands:
    mov si, menu_commands
    mov dx, title_commands
menu:                       ; SI = entries of three words: what to do, its text, data in DX. Ends with 0. DX = title.
    mov [menu_now], si
    mov [menu_title], dx
    mov byte [line_now], 0
.draw:
    call draw_all
    mov si, [menu_now]
    xor bh, bh
.count:
    cmp word [si], 0
    je .counted
    add si, 6
    inc bh
    jmp .count
.counted:
    mov [lines], bh
    add bh, 2
    mov bl, 34
    mov dl, 23
    mov dh, 22
    sub dh, bh
    shr dh, 1
    push bx
    push dx
    call frame
    mov si, [menu_title]
    call title
    pop dx
    pop bx
    add dl, 2
    mov si, [menu_now]
    xor cx, cx
.line:
    inc dh
    call locate
    mov ah, PAPER
    cmp cl, [line_now]
    jne .plain
    mov ah, BUTTON
    push cx
    push di
    mov cx, 30
    mov al, ' '
    rep stosw
    pop di
    pop cx
    mov [menu_line], si
.plain:
    push si
    mov si, [si+2]
    stosw                   ; keeps one free cell; its character is set right below
    mov byte [di-2], ' '
    call put
    pop si
    add si, 6
    inc cx
    cmp cl, [lines]
    jb .line
    call flush
    call get_key
    cmp ax, 27
    je .close
    cmp ax, 144h
    je .close
    cmp ax, 148h
    je .up
    cmp ax, 150h
    je .down
    cmp ax, 13
    je .enter
    jmp .draw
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
    call draw_all
    call flush
    mov si, [menu_line]
    mov dx, [si+4]
    jmp [si]
.close:
    ret

start_program:              ; DX = path. A program works best in its own folder.
    mov si, dx
    push dx
    call go_there
    pop dx
    jc .back
    mov al, 1
    call run_file
.back:
    call enter_folder
    jmp reload

; ---- Drawing ----

draw_all:
    mov al, [side]
    mov ah, HALF
    mul ah
    mov dl, al
    push dx
    xor bx, bx
    xor bp, bp
    mov byte [lit], 1
    call draw_side
    pop dx
    mov al, HALF
    sub al, dl
    mov dl, al
    mov bx, other_panel-panel
    mov bp, other_order-order
    mov byte [lit], 0
    call draw_side
    mov dx, 23*256          ; the command line
    call locate
    push di
    mov cx, 80
    mov ax, LINE*256+' '
    rep stosw
    pop di
    mov ah, LINE
    mov si, folder
    call put
    mov al, '>'
    stosw
    mov si, command
    mov cx, di              ; its end stays visible
    sub cx, cells+23*160
    shr cx, 1
    neg cx
    add cx, 78
.length:
    lodsb
    test al, al
    jz .fits
    loop .length
.longer:
    lodsb
    test al, al
    jnz .longer
    mov cx, di
    sub cx, cells+23*160
    shr cx, 1
    sub cx, 78
    add si, cx
    dec si
    jmp .command
.fits:
    mov si, command
.command:
    call put
    mov ax, di
    sub ax, cells+23*160
    shr ax, 1
    mov dl, al
    mov dh, 23
    mov bh, 0
    mov ah, 2
    int 10h
    mov di, cells+24*160    ; the function keys
    mov si, key_names
    mov bl, '1'
.key:
    mov ah, KEY
    mov al, ' '
    cmp bl, '1'
    je .digit
    stosw
.digit:
    mov al, bl
    cmp al, '9'
    jbe .one
    mov al, '1'
    stosw
    mov al, '0'
.one:
    stosw
    mov ah, BUTTON
    mov cx, 6
.name:
    lodsb
    stosw
    loop .name
    inc bl
    cmp bl, '9'+1
    jbe .key
    mov ah, KEY
    mov al, ' '
.rest:
    cmp di, cells+25*160
    jae .done
    stosw
    jmp .rest
.done:
    ret

draw_side:                  ; DL = its left column, BX and BP = how much further its data are
    mov [left], dl
    mov [data_1], bx
    mov ax, PANEL*256+0C9h
    mov cx, 0CDBBh
    mov dh, 0
    call .line
    mov dh, 1
.rows:
    mov ax, PANEL*256+0BAh
    mov cx, 20BAh
    call .line
    cmp dh, 20
    ja .next
    push dx
    add dl, 14
    call locate
    mov ax, PANEL*256+0B3h
    stosw
    add di, 11*2
    stosw
    pop dx
.next:
    inc dh
    cmp dh, 22
    jb .rows
    mov ax, PANEL*256+0C8h
    mov cx, 0CDBCh
    call .line
    mov dh, 20
    mov ax, PANEL*256+0C7h
    mov cx, 0C4B6h
    call .line
    mov si, folder          ; the path in the middle of the upper edge
    add si, [data_1]
    push si
    xor cx, cx
.length:
    lodsb
    inc cx
    test al, al
    jnz .length
    pop si
    cmp cx, 34
    jbe .fits
    add si, cx              ; or the end of it
    sub si, 34
    mov cx, 34
.fits:
    mov al, HALF
    sub al, cl
    shr al, 1
    mov dl, [left]
    add dl, al
    dec dl
    xor dh, dh
    call locate
    mov ah, PANEL
    cmp byte [lit], 0
    je .path
    mov ah, PANEL_INK
.path:
    mov al, ' '
    stosw
    call put
    mov al, ' '
    stosw
    mov dh, 1
    mov dl, [left]
    add dl, 5
    call locate
    mov ah, HEAD
    mov si, head_name
    call put
    add dl, 13
    call locate
    mov si, head_size
    call put
    add dl, 12
    call locate
    mov si, head_date
    call put
    mov dh, 2
    mov bx, [data_1]
    mov ax, [bx+first_row]
.entry:
    mov bx, [data_1]
    cmp ax, [bx+count]
    jae .foot
    push ax
    push dx
    call draw_entry
    pop dx
    pop ax
    inc ax
    inc dh
    cmp dh, 2+LIST_ROWS
    jb .entry
.foot:
    jmp draw_foot
.line:                      ; row DH: AL left, CH in the middle, CL right. Keeps DX.
    push dx
    mov dl, [left]
    call locate
    stosw
    push cx
    mov al, ch
    mov cx, HALF-2
    rep stosw
    pop cx
    mov al, cl
    stosw
    pop dx
    ret

draw_entry:                 ; AX = number, DH = row
    mov si, ax
    shl si, 1
    mov si, [ds:bp+si+order]
    add si, bp
    mov cl, PANEL
    cmp byte [si+I_MARK], 0
    je .unmarked
    mov cl, MARKED
.unmarked:
    cmp byte [lit], 0
    je .style
    cmp ax, [chosen]
    jne .style
    inc cx                  ; the same as the chosen one
    push cx
    mov ah, cl
    mov dl, [left]
    inc dl
    call locate
    mov cx, HALF-2
.bar:
    inc di
    mov [di], ah
    inc di
    loop .bar
    pop cx
.style:
    mov [style], cl
    mov ah, cl
    mov dl, [left]
    add dl, 2
    call locate
    push si
    call put
    pop si
    add dl, 13
    call locate
    mov bx, text_up
    cmp byte [si+I_TYPE], T_UP
    je .word
    mov bx, text_folder
    cmp byte [si+I_TYPE], T_FOLDER
    jne .size
.word:
    push si
    mov si, bx
    call put
    pop si
    jmp .date
.size:
    push si
    push di
    mov ax, [si+I_SIZE]
    mov dx, [si+I_SIZE+2]
    mov di, number          ; first aside, to know its length
    call put_number
    mov cx, di
    sub cx, number
    pop di
    add di, 20
    sub di, cx
    mov si, number
    rep movsb
    pop si
.date:
    mov ax, [si+I_DATE]
    test ax, ax
    jz .done
    push ax
    add di, 4
    cmp byte [si+I_TYPE], T_FILE
    je .day
    inc di
    inc di
.day:
    pop ax
    push ax
    and ax, 31
    call put_two
    mov al, '.'
    stosw
    pop ax
    push ax
    mov cl, 5
    shr ax, cl
    and ax, 15
    call put_two
    mov al, '.'
    stosw
    pop ax
    mov cl, 9
    shr ax, cl
    add ax, 1980
    xor dx, dx
    call put_number
.done:
    mov byte [style], PAPER
    ret

draw_foot:                  ; how much is marked or chosen, and how much room there is
    mov byte [style], PANEL
    mov dh, 21
    mov dl, [left]
    add dl, 2
    call locate
    mov bx, [data_1]
    mov cx, [bx+count]
    mov si, items
    add si, bp
    xor ax, ax
    jcxz .counted
.next:
    add al, [si+I_MARK]
    adc ah, 0
    add si, ITEM
    loop .next
.counted:
    mov si, text_marked
    test ax, ax
    jnz .show
    mov ax, [bx+count]
    mov si, text_entries
.show:
    push si
    xor dx, dx
    call put_number
    pop si
    mov ah, PANEL
    call put
    mov bx, [data_1]
    mov ax, [bx+free_kb]
    mov dx, [bx+free_kb+2]
    call put_number
    mov ah, PANEL
    mov si, text_free
    call put
    mov byte [style], PAPER
    ret

; ---- The screen ----

open_screen:
    mov word [draw_cell], flush_text
    push ds
    mov ax, 40h
    mov ds, ax
    mov al, [49h]
    pop ds
    mov word [screen], 0B000h
    mov word [colours], colours_mono
    cmp al, 7
    je .cleared
    mov word [screen], 0B800h
    mov word [colours], colours_cga
    mov ax, 3
    int 10h
.cleared:
    jmp forget_screen

close_screen:
    push ds
    mov ax, 40h
    mov ds, ax
    mov al, [49h]
    pop ds
    xor ah, ah
    int 10h
    ret

colours_cga  db 70h, 0Fh, 1Bh, 30h, 1Eh, 3Eh, 1Eh, 30h, 07h, 07h
colours_mono db 70h, 0Fh, 07h, 70h, 0Fh, 78h, 0Fh, 0Fh, 07h, 07h

%include "shell.inc"

title_programs db 'Programs', 0
title_network db 'Network', 0
title_commands db 'Commands', 0
text_network db 'Network...', 0

menu_network dw net_start, .start, 0, net_share, .share, 0, net_open, .open, 0, net_talk, .talk, 0
            dw net_ping, .ping, 0, net_gate, .gate, 0, net_login, .login, 0, 0
.start      db 'Start network...', 0
.share      db 'Share my files', 0
.open       db 'Files of a computer...', 0
.talk       db 'Talk...', 0
.ping       db 'Test the network...', 0
.gate       db 'Join two networks...', 0
.login      db 'Novak server...', 0

menu_commands dw print_file, .print, 0, send_file, .send, 0, receive_file, .receive, 0, copy_floppy, .copy, 0
            dw format_floppy, .format, 0, drive_left, .left, 0, drive_right, .right, 0, reload, .again, 0
            dw network, text_network, 0, about, .about, 0, 0
.print      db 'Print', 0
.send       db 'Send by COM...', 0
.receive    db 'Receive by COM...', 0
.copy       db 'Copy a floppy...', 0
.format     db 'Format a floppy...', 0
.left       db 'Drive on the left   Alt+F1', 0
.right      db 'Drive on the right  Alt+F2', 0
.again      db 'Read again          Ctrl+R', 0
.about      db 'About Otaman', 0

key_names   db 'Help  Menu  View  Edit  Copy  RenMovMkDir DeleteMore  Quit  '
head_name   db 'Name', 0
head_size   db 'Size', 0
head_date   db 'Date', 0
text_up     db ' ', 10h, 'UP-DIR', 11h, 0
text_folder db ' ', 10h, 'FOLDER', 11h, 0
text_marked db ' marked, ', 0
text_little db 'OC needs more memory.', 13, 10, '$'
command_view db 'MORE < ', 0
question_side db 'Which drive, for example A?', 0
title_help  db 'Otaman Commander 1.0', 0
help_text   db 'Tab         the other side          Enter  open or start', 10
            db 'Backspace   out of the folder       Ins    mark a file', 10
            db 'Alt+letter  next name with it       Ctrl+R read again', 10
            db 'Alt+F1, F2  another drive on the left or right', 10, 10
            db 'F1  this page                F6  move or rename', 10
            db 'F2  programs and network     F7  new folder', 10
            db 'F3  view                     F8  delete', 10
            db 'F4  edit                     F9  print, send, floppies', 10
            db 'F5  copy to the other side   F10 back to DOS', 10, 10
            db 'What you type goes to the line at the bottom, and Enter', 10
            db 'gives it to DOS. Esc clears it.', 10, 10
            db 'Programs come on their own floppies: copy them to', 10
            db 'C:\FREEDOS, and F2 finds them.', 0
about_text  db 'Otaman Commander 1.0', 10, 10
            db 'Two folders, ten keys and no mouse at all.', 10, 10
            db 'It wants an 8088, 256 KB of memory and any screen.', 10
            db 'Computers with a mouse deserve MidSoft Vikna.', 10, 10
            db 'The source is on the floppy. Change it as you like.', 0

section .bss
panel:                      ; what each side has of its own
folder      resb PATH_SIZE
count       resw 1
chosen      resw 1
O_CHOSEN    equ chosen-panel
first_row   resw 1
free_kb     resw 2
PANEL_SIZE  equ $-panel
other_panel resb PANEL_SIZE
SHELL_DATA
menu_now    resw 1
menu_title  resw 1
menu_line   resw 1
menu_end    resw 1
menu_made   resw 3*16        ; all of `known` before `.networks`, the network and the end
data_1      resw 1
side        resb 1
lit         resb 1
left        resb 1
lines       resb 1
line_now    resb 1
number      resb 24
command     resb 104
            resb 2048
stack_top:
; From here on the memory belongs to other programs while they run.
order       resw MAX_ITEMS+1
items       resb MAX_ITEMS*ITEM
LIST_SIZE   equ $-order
other_order resb LIST_SIZE
cells       resw CELLS
shown       resw CELLS
copy_buffer resb COPY_SIZE
memory_end:
