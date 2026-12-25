; EDIT: a small text editor for any PC with 128 KB.
; Usage: EDIT [file]    F1 shows the keys.
; The text lives in a segment of its own, up to 60 KB, with a single LF at the end of each line.
; ES points there all the time, except while the screen is drawn.
; Build with emulator/tools/build_dos.sh.

; With WINDOW defined it becomes NOTEPAD, which runs in Vikna: see notepad.inc.

cpu 8086
org 100h
%ifdef WINDOW
%include "vikna.inc"
%define TEXT_ROWS word [cs:text_rows]
%define ROWS_LESS_1 word [cs:rows_less_1]
%define ALL_CELLS word [cs:all_cells]
%define BOTTOM word [cs:bottom]
%define BOTTOM_END word [cs:bottom_end]
%macro KEY_READY 0
    call key_ready
%endmacro
%macro GET_KEY 0
    call next_key
%endmacro
%else
%define TEXT_ROWS 23        ; between the title and the bottom line
%define ROWS_LESS_1 TEXT_ROWS-1
%define ALL_CELLS TEXT_ROWS*80
%define BOTTOM 24*160
%define BOTTOM_END 25*160
%macro KEY_READY 0
    mov ah, 1
    int 16h
%endmacro
%macro GET_KEY 0
    xor ah, ah
    int 16h
%endmacro
%endif
LIMIT       equ 0F000h
CUT_SIZE    equ 4096
CHUNK       equ 2048
WRAP_AT     equ 72
NAME_SIZE   equ 64
LF          equ 10
TITLE       equ 70h         ; colours that a green screen has, too
PLAIN       equ 07h

%ifdef WINDOW
main:
%else
start:
%endif
    cld
    mov sp, stack_top
    mov si, 81h
    mov di, name
.skip:
    lodsb
    cmp al, ' '
    je .skip
.name:
    cmp al, ' '
    jbe .named
    cmp di, name+NAME_SIZE-1
    jae .named
    stosb
    lodsb
    jmp .name
.named:
    mov byte [di], 0
    mov bx, stack_top+15    ; give back the rest, then ask for 64 KB of it
    mov cl, 4
    shr bx, cl
    mov ah, 4Ah
    int 21h
    mov bx, 1000h
    mov ah, 48h
    int 21h
    mov dx, msg_memory
    jc fail
    mov [text], ax
    mov es, ax
    mov dx, ignore
    mov ax, 2523h
    int 21h
    mov dx, critical
    mov ax, 2524h
    int 21h
    call load
    jc fail
%ifdef WINDOW
    call open_window
%else
    mov ah, 0Fh             ; a text screen with 80 columns
    int 10h
    cmp al, 7
    je .mono
    mov word [screen], 0B800h
    cmp al, 3
    je .ready
    cmp al, 2
    je .ready
    mov ax, 3
    int 10h
    jmp .ready
.mono:
    mov word [screen], 0B000h
%endif
.ready:

edit:
    KEY_READY               ; draw when nobody is typing
    jnz .key
    call place
    call draw
.key:
    GET_KEY
    mov word [note], 0
    call obey
    mov al, [cut_now]
    mov [cut_last], al
    mov byte [cut_now], 0
    cmp byte [vertical], 0
    jne .vertical
    mov word [want], -1
.vertical:
    mov byte [vertical], 0
    jmp edit

critical:
    mov al, 3
ignore:
    iret

fail:                       ; DX = text, before the screen is ours
    mov ah, 9
    int 21h
    mov ax, 4C01h
    int 21h

obey:                       ; AX = key
    cmp al, ' '
    jae type_character
    mov si, controls
    test al, al
    jnz .find
    mov si, specials
    mov al, ah
.find:
    cmp byte [si], 0
    je .none
    cmp [si], al
    je .do
    add si, 3
    jmp .find
.do:
    jmp [si+1]
.none:
    ret

controls:
    db 8
    dw rub_out
    db 9
    dw tab
    db 13
    dw new_line
    db 27
    dw quit
    db 'Y'-40h
    dw cut
    db 'U'-40h
    dw paste
    db 0
specials:
    db 4Bh
    dw left
    db 4Dh
    dw right
    db 48h
    dw up
    db 50h
    dw down
    db 49h
    dw page_up
    db 51h
    dw page_down
    db 47h
    dw home
    db 4Fh
    dw end_
    db 77h
    dw top_
    db 75h
    dw bottom_
    db 53h
    dw delete
    db 3Bh
    dw help
    db 3Ch
    dw save
    db 3Dh
    dw find
    db 3Eh
    dw find_next
    db 3Fh
    dw save_as
    db 40h
    dw toggle_wrap
    db 41h
    dw print_text
    db 2Dh
    dw quit                 ; Alt+X
%ifdef WINDOW
    db 31h
    dw new_text             ; Alt+N
    db 18h
    dw open_text            ; Alt+O
%endif
    db 0

; ---- Finding places in the text. ES:DI = place. ----

line_start:                 ; DI = the start of its line
    test di, di
    jz .done
    cmp byte [es:di-1], LF
    je .done
    dec di
    jmp line_start
.done:
    ret

line_end:                   ; DI = its LF or the end of the text
    cmp di, [len]
    jae .done
    cmp byte [es:di], LF
    je .done
    inc di
    jmp line_end
.done:
    ret

column:                     ; AX = column of DI, counted from 0. Keeps DI.
    mov si, di
    xchg si, di
    call line_start
    xchg si, di             ; SI = start of the line
    xor ax, ax
.next:
    cmp si, di
    jae .done
    cmp byte [es:si], 9
    jne .one
    or al, 7
.one:
    inc ax
    inc si
    jmp .next
.done:
    ret

at_column:                  ; DI = start of a line, CX = column. DI = that place, or the end of a shorter line.
    xor ax, ax
.next:
    cmp di, [len]
    jae .done
    cmp byte [es:di], LF
    je .done
    mov bx, ax
    cmp byte [es:di], 9
    jne .one
    or bl, 7
.one:
    inc bx
    cmp bx, cx
    ja .done
    mov ax, bx
    inc di
    jmp .next
.done:
    ret

count_lines:                ; DX = line ends from DI to SI
    push cx
    xor dx, dx
    mov cx, si
    sub cx, di
    mov al, LF
.next:
    jcxz .done
    repne scasb
    jne .done
    inc dx
    jmp .next
.done:
    pop cx
    ret

move_to:                    ; the cursor goes to DI
    mov si, [cur]
    mov [cur], di
    cmp di, si
    ja .forward
    call count_lines
    sub [line], dx
    ret
.forward:
    xchg si, di
    call count_lines
    add [line], dx
    ret

; ---- Moving ----

left:
    mov di, [cur]
    test di, di
    jz .done
    dec di
    jmp move_to
.done:
    ret

right:
    mov di, [cur]
    cmp di, [len]
    jae left.done
    inc di
    jmp move_to

home:
    mov di, [cur]
    call line_start
    jmp move_to

end_:
    mov di, [cur]
    call line_end
    jmp move_to

top_:
    xor di, di
    jmp move_to

bottom_:
    mov di, [len]
    jmp move_to

keep_column:                ; short lines on the way do not change the column
    mov byte [vertical], 1
    cmp word [want], -1
    jne .done
    mov di, [cur]
    call column
    mov [want], ax
.done:
    mov di, [cur]
    ret

page_up:
    mov dx, ROWS_LESS_1
    jmp up.go
up:
    mov dx, 1
.go:
    call keep_column
.step:
    call line_start
    test di, di
    jz .there
    dec di
    dec dx
    jnz .step
    call line_start
.there:
    mov cx, [want]
    call at_column
    jmp move_to

page_down:
    mov dx, ROWS_LESS_1
    jmp down.go
down:
    mov dx, 1
.go:
    call keep_column
.step:
    call line_end
    cmp di, [len]
    jae .last
    inc di
    dec dx
    jnz .step
    jmp up.there
.last:
    call line_start
    jmp up.there

; ---- Changing ----

make_room:                  ; CX bytes at the cursor. Carry when the text is too long.
    mov ax, [len]
    add ax, cx
    jc .full
    cmp ax, LIMIT
    ja .full
    push cx
    push ds
    mov si, [len]
    dec si
    dec si
    mov di, si
    add di, cx
    mov cx, [len]
    sub cx, [cur]
    mov [len], ax
    push es
    pop ds
    std
    shr cx, 1
    rep movsw
    jnc .even
    inc si
    inc di
    movsb
.even:
    cld
    pop ds
    pop cx
    mov byte [changed], 1
    clc
    ret
.full:
    mov word [note], msg_full
    stc
    ret

insert:                     ; AL
    push ax
    mov cx, 1
    call make_room
    pop ax
    jc .done
    mov di, [cur]
    mov [es:di], al
    inc di
    jmp move_to
.done:
    ret

remove:                     ; CX bytes at the cursor
    push ds
    mov di, [cur]
    mov si, di
    add si, cx
    sub [len], cx
    mov cx, [len]
    sub cx, di
    push es
    pop ds
    shr cx, 1
    rep movsw
    jnc .even
    movsb
.even:
    pop ds
    mov byte [changed], 1
    ret

type_character:
    cmp al, ' '
    je insert
    cmp byte [wrap], 0
    je insert
    push ax
    mov di, [cur]
    call column
    cmp ax, WRAP_AT
    jb .fits
    mov di, [cur]           ; the last blank becomes a line end
.back:
    test di, di
    jz .fits
    dec di
    mov al, [es:di]
    cmp al, LF
    je .fits
    cmp al, ' '
    jne .back
    mov byte [es:di], LF
    inc word [line]
.fits:
    pop ax
    jmp insert

new_line:
    mov al, LF
    jmp insert

tab:
    mov di, [cur]
    call column
    and ax, 7
    mov cx, 8
    sub cx, ax
.next:
    push cx
    mov al, ' '
    call insert
    pop cx
    loop .next
    ret

rub_out:
    mov di, [cur]
    test di, di
    jz delete.done
    dec di
    call move_to
delete:
    mov di, [cur]
    cmp di, [len]
    jae .done
    mov cx, 1
    jmp remove
.done:
    ret

cut:                        ; lines cut one after another stay together
    mov di, [cur]
    call line_end
    cmp di, [len]
    adc di, 0               ; with its LF, if there is one
    mov cx, di
    mov di, [cur]
    call line_start
    sub cx, di
    jz .done
    xor bx, bx
    cmp byte [cut_last], 0
    je .first
    mov bx, [cut_len]
.first:
    mov ax, bx
    add ax, cx
    cmp ax, CUT_SIZE
    ja .long
    mov [cut_len], ax
    mov byte [cut_now], 1
    push cx
    push di
.copy:
    mov al, [es:di]
    mov [cut_text+bx], al
    inc di
    inc bx
    loop .copy
    pop di
    call move_to
    pop cx
    jmp remove
.long:
    mov word [note], msg_cut
.done:
    ret

paste:
    mov cx, [cut_len]
    jcxz cut.done
    call make_room
    jc cut.done
    mov di, [cur]
    mov si, cut_text
    rep movsb
    jmp move_to

toggle_wrap:
    xor byte [wrap], 1
    ret

; ---- The screen ----

place:                      ; chooses the part of the text that is shown
    mov di, [cur]
    mov si, di
    mov di, [top]
    cmp si, di
    jb .above
    call count_lines
    cmp dx, TEXT_ROWS
    jb .row
    mov di, [cur]
    call line_start
    mov cx, ROWS_LESS_1
.back:
    test di, di
    jz .back_done
    dec di
    call line_start
    loop .back
.back_done:
    mov [top], di
    mov dx, ROWS_LESS_1
    jmp .row
.above:
    mov di, si
    call line_start
    mov [top], di
    xor dx, dx
.row:
    mov [row], dl
    mov di, [cur]
    call column
    mov [col], ax
    cmp ax, [left_col]
    jb .left
    sub ax, [left_col]
    cmp ax, 80
    jb .done
    mov ax, [col]
    sub ax, 72
    mov [left_col], ax
.done:
    ret
.left:
    sub ax, 8
    jnc .set
    xor ax, ax
.set:
    mov [left_col], ax
    ret

draw:
    push es
    mov es, [screen]
    xor di, di
    mov ah, TITLE
    mov si, msg_title
    call put
    mov si, name
    cmp byte [si], 0
    jne .named
    mov si, msg_nameless
.named:
    call put
    cmp byte [changed], 0
    je .same
    mov al, '*'
    stosw
.same:
    mov cx, 2*46
    call pad
    mov si, msg_line
    call put
    mov ax, [line]
    inc ax
    call put_number
    mov cx, 2*58
    call pad
    mov si, msg_column
    call put
    mov ax, [col]
    inc ax
    call put_number
    mov cx, 2*70
    call pad
    cmp byte [wrap], 0
    je .no_wrap
    mov si, msg_wrap
    call put
.no_wrap:
    mov cx, 2*80
    call pad

    mov si, [top]
    mov bp, [len]
    mov bx, [left_col]
    push ds
    mov ds, [text]
    mov cx, TEXT_ROWS
.row:
    push cx
    mov cx, 80
    xor dx, dx              ; column in the text
.next:
    cmp si, bp
    jae .fill
    lodsb
    cmp al, LF
    je .fill
    cmp al, 9
    je .tab
    cmp dx, bx
    inc dx                  ; keeps the carry
    jb .next
    jcxz .next
    mov ah, PLAIN
    stosw
    dec cx
    jmp .next
.tab:
    cmp dx, bx
    inc dx
    jb .hidden
    jcxz .hidden
    mov ax, PLAIN*256+' '
    stosw
    dec cx
.hidden:
    test dl, 7
    jnz .tab
    jmp .next
.fill:
    mov ax, PLAIN*256+' '
    rep stosw
    pop cx
    loop .row
    pop ds
    pop es
    mov si, [note]
    test si, si
    jnz .note
    mov si, msg_keys
.note:
    call bottom_line
    mov dh, [row]
    inc dh
    mov dl, [col]
    sub dl, [left_col]
set_cursor:                 ; DH = row, DL = column
%ifdef WINDOW
    mov [cursor], dx
    ret
%endif
    mov ah, 2
    xor bh, bh
    int 10h
    ret

put:                        ; SI = text that ends with 0, AH = colour, ES:DI = screen
    lodsb
    test al, al
    jz .done
    stosw
    jmp put
.done:
    ret

pad:                        ; blanks up to CX. Text that is too long stays.
    cmp di, cx
    jae put.done
    mov ax, TITLE*256+' '
    stosw
    jmp pad

put_number:                 ; AX
    push bx
    xor cx, cx
    mov bx, 10
.digit:
    xor dx, dx
    div bx
    push dx
    inc cx
    test ax, ax
    jnz .digit
.show:
    pop ax
    mov ah, TITLE
    add al, '0'
    stosw
    loop .show
    pop bx
    ret

bottom_line:                ; SI = text. Returns DI = behind it.
    push es
    mov es, [screen]
    mov di, BOTTOM
    mov ah, TITLE
    call put
    push di
    mov cx, BOTTOM_END
    call pad
    pop di
    pop es
    ret

help:
    push es
    mov es, [screen]
    mov di, 160
    mov ax, PLAIN*256+' '
    mov cx, ALL_CELLS
    rep stosw
    mov si, msg_help
    mov di, 160
    mov bx, di
.next:
    lodsb
    test al, al
    jz .done
    cmp al, LF
    je .line
    stosw
    jmp .next
.line:
    add bx, 160
    mov di, bx
    jmp .next
.done:
    pop es
    mov si, msg_any_key
    call bottom_line
    GET_KEY
    ret

; ---- Questions in the bottom line ----

%ifdef WINDOW
%include "notepad.inc"
%else
ask:                        ; SI = question, DI = answer of up to CX letters that is there already. Carry after Esc.
    mov [question], si
    mov [answer], di
    add cx, di
    mov [answer_end], cx
.show:
    mov si, [question]
    call bottom_line
    push es
    mov es, [screen]
    mov ah, TITLE
    mov si, [answer]
    call put
    pop es
    mov ax, di
    sub ax, BOTTOM
    shr ax, 1
    mov dl, al
    mov dh, 24
    call set_cursor
    GET_KEY
    mov di, [answer]
.end:
    cmp byte [di], 0
    je .key
    inc di
    jmp .end
.key:
    cmp al, 27
    stc
    je .done
    cmp al, 13
    je .enter
    cmp al, 8
    je .back
    cmp al, ' '
    jb .show
    cmp di, [answer_end]
    jae .show
    mov ah, 0
    mov [di], ax
    jmp .show
.back:
    cmp di, [answer]
    je .show
    mov byte [di-1], 0
    jmp .show
.enter:
    clc
.done:
    ret

confirm:                    ; SI = question. AL = y, n or 27.
    call bottom_line
    mov ax, di
    sub ax, BOTTOM
    shr ax, 1
    mov dl, al
    mov dh, 24
    call set_cursor
.key:
    GET_KEY
    cmp al, 27
    je .done
    or al, 20h
    cmp al, 'y'
    je .done
    cmp al, 'n'
    jne .key
.done:
    ret

%endif

; ---- Finding ----

find:
    mov byte [query], 0
    mov si, msg_find
    mov di, query
    mov cx, 40
    call ask
    jc find_next.done
find_next:
    cmp byte [query], 0
    je .done
    mov dx, [len]
    mov di, [cur]
.place:
    test dx, dx
    jz .nowhere
    dec dx
    inc di
    cmp di, [len]
    jb .compare
    xor di, di              ; goes on at the start
.compare:
    mov si, query
    mov bx, di
.letter:
    lodsb
    test al, al
    jz .found
    cmp bx, [len]
    jae .place
    call small
    mov ah, al
    mov al, [es:bx]
    call small
    inc bx
    cmp al, ah
    je .letter
    jmp .place
.found:
    jmp move_to
.nowhere:
    mov word [note], msg_not_found
.done:
    ret

small:
    cmp al, 'A'
    jb .done
    cmp al, 'Z'
    ja .done
    add al, 20h
.done:
    ret

; ---- Files ----

load:                       ; Carry and DX = text when it is no use to go on
    cmp byte [name], 0
    je .fine
    mov dx, name
    mov ax, 3D00h
    int 21h
    jnc .opened
    mov dx, msg_no_read
    cmp ax, 2
    stc
    jne .return
    mov word [note], msg_new
.fine:
    clc
.return:
    ret
.opened:
    mov bx, ax
    xor di, di
.chunk:
    mov dx, chunk
    mov cx, CHUNK
    mov ah, 3Fh
    int 21h
    mov dx, msg_no_read
    jc .close
    mov cx, ax
    jcxz .end
    mov si, chunk
.next:
    lodsb
    cmp al, 13
    je .skip
    cmp al, 1Ah
    je .end
    cmp di, LIMIT
    mov dx, msg_big
    je .too_big
    stosb
.skip:
    loop .next
    jmp .chunk
.too_big:
    stc
    jmp .close
.end:
    mov [len], di
    clc
.close:
    pushf
    mov ah, 3Eh
    int 21h
    popf
    ret

save_as:
    mov si, name
    mov di, new_name
    push es
    push ds
    pop es
    mov cx, NAME_SIZE
    rep movsb
    pop es
    mov si, msg_name
    mov di, new_name
    mov cx, NAME_SIZE-2
    call ask
    jc save.failed
    cmp byte [new_name], 0
    je save.failed
    mov dx, new_name
    mov ax, 3D00h
    int 21h
    jc .free
    mov bx, ax
    mov ah, 3Eh
    int 21h
    mov si, msg_exists
    call confirm
    cmp al, 'y'
    jne save.failed
.free:
    mov si, new_name
    mov di, name
    push es
    push ds
    pop es
    mov cx, NAME_SIZE
    rep movsb
    pop es
    jmp save.named

save:                       ; Carry when it is not saved
    cmp byte [name], 0
    je save_as
.named:
    mov dx, name
    xor cx, cx
    mov ah, 3Ch
    int 21h
    mov word [note], msg_no_write
    jc .failed
    mov bx, ax
    xor si, si
.fill:
    mov di, chunk
.next:
    cmp si, [len]
    jae .write
    mov al, [es:si]
    inc si
    cmp al, LF
    jne .plain
    mov byte [di], 13
    inc di
.plain:
    mov [di], al
    inc di
    cmp di, chunk+CHUNK-1
    jb .next
.write:
    mov cx, di
    mov dx, chunk
    sub cx, dx
    jcxz .written           ; writing nothing would be fine, too
    mov ah, 40h
    int 21h
    jc .broken
    cmp ax, cx
    mov word [note], msg_disk_full
    jne .broken
    cmp si, [len]
    jb .fill
.written:
    mov ah, 3Eh
    int 21h
    mov word [note], msg_no_write
    jc .failed
    mov word [note], msg_saved
    mov byte [changed], 0
    clc
    ret
.broken:
    mov ah, 3Eh
    int 21h
.failed:
    stc
    ret

quit:
    cmp byte [changed], 0
    je .leave
    mov si, msg_save
    call confirm
    cmp al, 27
    je .stay
    cmp al, 'n'
    je .leave
    call save
    jc .stay
.leave:
%ifndef WINDOW
    mov ah, 0Fh             ; clears the screen
    int 10h
    xor ah, ah
    int 10h
%endif
    mov ax, 4C00h
    int 21h
.stay:
    ret

; ---- Printing ----

print_text:
    push es
    mov ax, 40h
    mov es, ax
    mov ax, [es:8]          ; the address of LPT1
    pop es
    mov word [note], msg_no_port
    test ax, ax
    jz .done
    mov si, msg_printing
    call bottom_line
    xor si, si
    mov byte [print_col], 0
.next:
    cmp si, [len]
    jae .end
    mov al, [es:si]
    inc si
    cmp al, 9
    je .tab
    cmp al, LF
    je .line
    call print_character
    jc .stopped
    jmp .next
.tab:
    mov al, ' '
    call print_character
    jc .stopped
    test byte [print_col], 7
    jnz .tab
    jmp .next
.line:
    mov al, 13
    call print_character
    jc .stopped
    mov byte [print_col], 0
    mov al, LF
    call print_character
    jc .stopped
    mov byte [print_col], 0
    KEY_READY               ; Esc stops
    jz .next
    GET_KEY
    cmp al, 27
    jne .next
.end:
    mov al, 12
    call print_character
    jc .stopped
    mov word [note], msg_printed
    ret
.stopped:
    mov word [note], msg_no_printer
.done:
    ret

print_character:            ; AL. Carry when the printer does not take it.
    push si
    xor ah, ah
    xor dx, dx
    int 17h
    pop si
    inc byte [print_col]
    test ah, 29h            ; time out, error, no paper
    jz .done
    stc
.done:
    ret

; ---- Data ----

want        dw -1           ; column to keep while going up and down, or -1
len         dw 0
cur         dw 0
line        dw 0
top         dw 0
left_col    dw 0
note        dw 0            ; text for the bottom line until the next key
cut_len     dw 0
changed     db 0
wrap        db 0
vertical    db 0
cut_now     db 0
cut_last    db 0
query       db 0
            times 41 db 0

msg_title   db ' EDIT  ', 0
msg_nameless db '(no name yet)', 0
msg_line    db 'Line ', 0
msg_column  db 'Column ', 0
msg_wrap    db 'Wrap', 0
msg_keys    db ' F1 Help  F2 Save  F3 Find  F6 Wrap  F7 Print  ^Y Cut  ^U Paste  Esc Exit', 0
msg_any_key db ' Press any key', 0
msg_find    db ' Find: ', 0
msg_name    db ' Save as: ', 0
msg_save    db ' Save the changes? (Y/N, Esc goes back) ', 0
msg_exists  db ' There is such a file. Write over it? (Y/N) ', 0
msg_printing db ' Printing. Esc stops.', 0
msg_printed db ' Printed.', 0
msg_no_printer db ' The printer does not answer. Is it on, and does it have paper?', 0
msg_no_port db ' This computer has no printer port.', 0
msg_not_found db ' Not found.', 0
msg_full    db ' The text is too long.', 0
msg_cut     db ' No room to keep more lines.', 0
msg_saved   db ' Saved.', 0
msg_new     db ' A new file.', 0
msg_no_write db ' Cannot write that file. Is the disk protected?', 0
msg_disk_full db ' The disk is full. Save the text on another one with F5.', 0
msg_memory  db 'EDIT needs 128 KB of memory.', 13, 10, '$'
msg_no_read db 'Cannot read that file.', 13, 10, '$'
msg_big     db 'That file is longer than 60 KB.', 13, 10, '$'
msg_help    db LF
            db '  Arrows, Home, End, PgUp, PgDn    move around', LF
            db '  Ctrl+Home, Ctrl+End              start and end of the text', LF
            db '  Backspace, Del                   delete a letter', LF
            db LF
            db '  Ctrl+Y                           cut the line; several ones in a row stay together', LF
            db '  Ctrl+U                           paste what was cut, as often as you like', LF
            db LF
            db '  F2                               save', LF
            db '  F5                               save under another name', LF
            db '  F3                               find a word', LF
            db '  F4                               find it again', LF
            db '  F6                               start a new line by itself when one gets long', LF
            db '  F7                               print on LPT1', LF
            db '  Esc or Alt+X                     exit', 0

%ifdef WINDOW
text_rows   dw 0
rows_less_1 dw 0
all_cells   dw 0
bottom      dw 0            ; the place of the last line in the picture
bottom_end  dw 0
cursor      dw 0
waiting     db 0            ; a key is in next
next        dw 0
%endif

section .bss
%ifdef WINDOW
picture     resw 80*30+8
title_text  resb 80
%endif
text        resw 1
screen      resw 1
col         resw 1
question    resw 1
answer      resw 1
answer_end  resw 1
row         resb 1
print_col   resb 1
name        resb NAME_SIZE
new_name    resb NAME_SIZE
cut_text    resb CUT_SIZE
chunk       resb CHUNK
            resb 512
stack_top:
