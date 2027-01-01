; Everything that the shells OC and VIKNA have in common: small windows, folders, files and starting programs.
; The program puts everything into `cells` first, 80 of them in a row like on a text screen: a character and an
; attribute. `flush` draws those that have changed. DS and ES point to the program all the time, except where it says so.
;
; The program defines SELF and SELF_NAME (its name for people and for DOS), COLUMNS (entries in a row), CELLS, CLOCK_AT,
; and has: draw_all, get_key, open_screen, close_screen, load_desktop, open_special, suggest_target, remove_link,
; no_zones and button_done (for a mouse).

PAPER       equ 0           ; styles; `colours` says how they look
INK         equ 1           ; titles and what is chosen
BUTTON      equ 7
TILE        equ 8           ; the character is a part of a picture

; An entry of a folder or of the desktop
I_NAME      equ 0           ; up to 12 letters and a zero
I_TYPE      equ 13
I_ICON      equ 14
I_MARK      equ 15
I_SIZE      equ 16
I_DATE      equ 20
I_REF       equ 22          ; desktop: address of the path, or the letter of a drive
ITEM        equ 24
%ifdef POINTER
MAX_ITEMS   equ 265         ; the pictures need their room
%else
MAX_ITEMS   equ 400
%endif

T_UP        equ 0           ; in the order in which they are shown
T_FOLDER    equ 1
T_FILE      equ 2
T_DRIVE     equ 3
T_PROGRAM   equ 4
T_DOS       equ 5

PATH_SIZE   equ 80
MAX_LINKS   equ 16
%ifdef POINTER
%if VERSION = 2
COPY_SIZE   equ 2560            ; it has a font inside, so there is less room
%else
COPY_SIZE   equ 4096
%endif
%else
COPY_SIZE   equ 8192
%endif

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

; ---- Which entry is chosen ----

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

go_page_up:
    call page
    neg ax
    jmp go
go_page_down:
    call page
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
page:                       ; AX = how many are shown
    mov ax, COLUMNS
    mul word [rows]
    ret

go_home:
    xor ax, ax
    jmp choose
go_end:
    mov ax, [count]
    dec ax
    js choose.done
choose:                     ; AX. Scrolls so that it can be seen.
    mov [chosen], ax
    xor dx, dx
    mov bx, COLUMNS
    div bx                  ; its row
    cmp ax, [first_row]
    jae .below
    mov [first_row], ax
.below:
    sub ax, [rows]
    inc ax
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

; ---- Drawing into the cells ----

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

put_two:                    ; AX = 0 to 99
    mov cl, 10
    div cl
    add ax, '00'
    push ax
    mov ah, [style]
    stosw
    pop ax
    mov al, ah
    mov ah, [style]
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
    mov ah, [style]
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
    mov dx, CLOCK_AT
    call locate
    pop dx
    push dx
    mov al, dl
    xor ah, ah
    call put_two
    mov ah, [style]
    mov al, '.'
    stosw
    pop dx
    mov al, dh
    xor ah, ah
    call put_two
    mov ah, [style]
    mov al, '.'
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
    mov ah, [style]
    mov al, ':'
    stosw
    pop ax
    xor ah, ah
    call put_two
    pop dx
    pop cx
    ret

; ---- The screen gets what has changed ----

forget_screen:              ; everything has to be drawn again
    mov di, shown
    mov cx, CELLS
    mov ax, 0FFFFh
    rep stosw
    ret


flush:
%ifdef POINTER
    call pointer_off
%endif
    push es
    push bp
    mov si, cells
    mov di, shown
    mov cx, CELLS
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
    call [draw_cell]
    pop di
    pop si
    pop cx
    jcxz .same
    jmp .search
.same:
    pop bp
    pop es
%ifdef POINTER
    jmp pointer_on
%else
    ret
%endif

flush_text:                 ; AX = cell, BX = its number
%ifdef PICTURES
    test ah, TILE
    jz .plain
    mov cl, ah
    and cl, 15
    cmp cl, 12              ; more colours, which this screen does not have
    jae .plain
    mov di, bx
    mov bx, ax
    mov cl, 4
    shr bh, cl
    and bh, 1
    mov al, [text_pictures+bx]
    mov bx, di
.plain:
%endif
    mov di, bx
    mov bl, ah
    and bx, 15
    add bx, [colours]
    mov ah, [bx]
    shl di, 1
    mov [es:di], ax
    ret

; ---- Small windows ----

box:                        ; SI = title, BH = height. A window in the middle, 60 wide. DX = where.
    push si
    mov dl, 10
    call no_zones
    mov dh, [last_row]
    sub dh, bh
    shr dh, 1
    mov bl, 60
    call frame
    pop si
    jmp title

message:                    ; SI = text of up to three lines, separated by LF. Waits for a key.
    cmp byte [quiet], 0
    jne .quiet
    push si
    mov si, title_message
    mov bh, 8
    call box
    pop si
    call lines_of_text
    mov si, button_ok
    call buttons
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
.quiet:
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

buttons:                    ; SI = pairs of a key and a text, then 0. Below the lines of a message in the window at DX.
    push dx
    add dh, 6
    add dl, 3
.next:
    lodsw
    test ax, ax
    jz .done
    mov cx, ax
    call locate
    push di
    mov ah, BUTTON
    call put
    mov bx, di
    pop di
    call button_done        ; from DI to BX, for the key CX, at DX
    sub bx, di
    shr bx, 1
    add dl, bl
    add dl, 2
    jmp .next
.done:
    pop dx
    ret

confirm:                    ; SI = question. AL = 'Y', 'N' or 27.
    push si
    mov si, title_question
    mov bh, 8
    call box
    pop si
    call lines_of_text
    mov si, button_yes
    call buttons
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
    mov byte [fresh], 1     ; the first letter replaces that answer
    mov [answer], di
    push si
    mov si, title_question
    mov bh, 8
    call box
    pop si
    call lines_of_text
    mov si, button_enter
    call buttons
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
    cmp byte [fresh], 0
    je .add
    mov di, [answer]
.add:
    mov byte [fresh], 0
    mov cx, di
    sub cx, [answer]
    cmp cx, 50
    jae .show
    stosb
    mov byte [di], 0
    jmp .show
.back:
    mov byte [fresh], 0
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
    mov dh, [last_row]
    xor dl, dl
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
    call no_zones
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

clear_items:
    xor ax, ax
    mov [count], ax
    mov [chosen], ax
    mov [first_row], ax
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
    je mark.done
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

%ifndef TWO_FOLDERS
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
%endif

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
    jmp open_special        ; drives and the like, only on a desktop
.folder:
    mov dx, bx
    call change_folder
    jc .done
    jmp load_folder
.file:
    cmp byte [bx+I_ICON], ICON_PROGRAM
    je .program
%ifdef POINTER
    cmp byte [bx+I_ICON], ICON_PAINT
    je open_picture
%endif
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
%ifdef POINTER
    call begin_guest        ; has it windows? Then the screen stays as it is.
    jnc .quiet
%endif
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
%ifdef POINTER
    cmp byte [guest], 0
    je .size
    mov bx, guest_end
.size:
%endif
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
%ifdef POINTER
    call end_guest
%endif
    mov bx, memory_end
    call resize
    jnc .memory
    mov dx, text_memory     ; something has stayed there, and we cannot go on
    mov ah, 9
    int 21h
    mov ax, 4C01h
    int 21h
.memory:
%ifdef KEEP_ITEMS
    cmp byte [painter+3], 0FFh
    jne .forget
    cmp byte [keep_items], 1
    jne .forget
    inc byte [keep_items]   ; the desktop is as it was
    jmp .kept
.forget:
    mov byte [keep_items], 0
%endif
    mov word [count], 0     ; the caller reads the folder again
%ifndef POINTER
    mov word [other_panel+count-panel], 0 ; the other program was where both lists are
%endif
.kept:
    popf
    pushf
    jc .no_wait
%ifdef POINTER
    cmp byte [painter+3], 0FFh ; its window is still there
    je .open
%endif
    cmp byte [wait_after], 0
    je .no_wait
    mov dx, text_any_key
    mov ah, 9
    int 21h
    xor ah, ah
    int 16h
.no_wait:
    call open_screen
.open:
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
%ifdef POINTER
    call run_window         ; the shell would start it without us
    jnc .done
%endif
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
%ifdef POINTER
    mov si, name_notepad    ; the one with a window is nicer, unless the file is too long for it
    push bx
    mov di, program
    call find_program
    pop bx
    jc .dos
    cmp word [bx+I_SIZE+2], 0
    jne .dos
    cmp word [bx+I_SIZE], 30000
    jb .found
.dos:
%endif
    mov si, name_edit
    push bx
    mov di, program
    call find_program
    pop bx
    mov si, error_edit
    jc complain
.found:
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

net_possible:               ; carry without a network card and without anything switched on at a COM port
    mov dx, 300h            ; where the drivers expect the card. Without one nothing answers there.
    in al, dx
    cmp al, 0FFh
    jne .yes
    push ds
    mov ax, 40h
    mov ds, ax
    xor si, si
.port:
    mov dx, [si]
    test dx, dx
    jz .next
    add dx, 6
    in al, dx
    test al, 30h
    jnz .found
.next:
    inc si
    inc si
    cmp si, 8
    jb .port
    pop ds
    stc
    ret
.found:
    pop ds
.yes:
    clc
    ret

net_login:                  ; drive F: of a Novak server
    mov si, name_novak
    mov di, program
    call find_program
    mov si, error_novak
    jc net_start.complain
    call net_possible
    mov si, error_net_card
    jc net_start.complain
    mov byte [line], 0
    mov si, text_novak
    mov bx, text_after_novak
    jmp short net_start.type_and_leave

net_start:                  ; The driver must stay in memory, so DOS gets it when it has gone. Then this program comes back.
    mov si, name_net
    mov di, program
    call find_program
    mov si, error_net
    jc .complain
    call net_possible       ; NET would say so, too, but this program covers its words at once.
    mov si, error_net_card
    jc .complain
    call net_running
    mov si, error_net_on
    jnc .complain
    mov si, question_net
    call ask_who
    jc .done
    cmp byte [line], 0
    je .again
    call is_number
    mov si, error_number
    jc .complain
    mov si, name_net        ; NET SET remembers it, so that DOS needs few keys then
    mov di, text_set
    mov byte [wait_after], 0
    call net_command
    mov byte [line], 0
.again:
    mov si, text_net
    mov bx, text_again
.type_and_leave:             ; SI, `line`, BX = parts of what DOS gets
    push bx
    push si
    mov si, home
    call go_there
    call close_screen
    mov di, tail
    pop si
    call add_text
    mov si, line
    call add_text
    pop si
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

ask_who:                    ; SI = question. `line` = the answer, may be empty. Carry for Esc.
    mov byte [line], 0
    mov di, line
    jmp ask

is_number:                  ; carry when `line` is not 1 to 254, two of these with a dot, or AUTO
    mov si, line
    mov al, [si]
    or al, 20h
    cmp al, 'a'
    je .good
    call .part
    jc .done
    test al, al
    jz .good
    cmp al, '.'
    jne .bad
    call .part
    jc .done
    test al, al
    jnz .bad
.good:
    clc
.done:
    ret
.part:                      ; AL = what is behind it
    xor cx, cx
.digit:
    lodsb
    sub al, '0'
    cmp al, 9
    ja .end
    xor ah, ah
    xchg ax, cx
    mov dx, 10
    mul dx
    add cx, ax
    cmp cx, 254
    jbe .digit
.bad:
    stc
    ret
.end:
    jcxz .bad
    add al, '0'
    clc
    ret

net_share:
    mov byte [line], 0
    mov si, name_share
    mov di, text_space
    jmp net_run
net_open:
    mov si, question_open
    call ask_who
    jc net_start.done
    cmp byte [line], 0
    je net_start.done
    mov si, name_netset
    mov di, text_ftp
    jmp net_run
net_ping:
    mov si, question_ping
    call ask_who
    jc net_start.done
    mov si, name_net
    mov di, text_test
    jmp net_run
net_talk:
    mov si, question_talk
    call ask_who
    jc net_start.done
    mov si, name_chat
    mov di, text_space
    jmp net_run
net_gate:
    call ask_port
    jc net_start.done
    mov si, name_gate
    mov di, text_space
net_run:                    ; SI = program, DI = what goes between its name and `line`
    mov byte [wait_after], 1
net_command:
    push di
    push si
    mov di, program
    call find_program
    pop ax
    mov si, error_net
    jc .complain
    cmp ax, name_net        ; it finds out itself what is wrong
    je .start
    call net_running
    mov si, error_net_off
    jc .complain
.start:
    mov si, program
    call begin_command
    pop si
    call add_text
    mov si, line
    call add_text
    call run_command
    jmp look_again
.complain:
    mov byte [wait_after], 0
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

leave:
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
    push si
    call suggest_target
    pop si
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

find_program:               ; SI = its name, DI = room for the path. Looks next to this program, then in PATH. Carry when missing.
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
    call .is_home           ; PATH often has it, too, and looking twice takes time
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
.is_home:                   ; zero flag when the folder before DI is that of this program. Keeps the registers.
    push ax
    push bx
    push si
    push di
    mov si, home
    mov bx, di
    mov di, [room]
.letter_of_home:
    cmp di, bx
    jae .all
    lodsb
    scasb
    je .letter_of_home
    jmp .compared
.all:
    lodsb                   ; home ends with \
    cmp al, '\'
    jne .compared
    cmp byte [si], 0
.compared:
    pop di
    pop si
    pop bx
    pop ax
    ret
.try:
    mov byte [di], 0
    mov dx, [room]
    mov ax, 4300h
    int 21h
    ret

; ---- Texts ----

; name of the file, icon, title; 80h: when it is there, the next one is left out
known:
            db 'EDIT.COM', 0, 0, 0, 0, 0, ICON_EDIT, 'Editor', 0, 0, 0, 0, 0, 0, 0
            db 'BASIC.COM', 0, 0, 0, 0, ICON_PROGRAM, 'BASIC', 0, 0, 0, 0, 0, 0, 0, 0
            db 'GAME.COM', 0, 0, 0, 0, 0, ICON_PROGRAM, 'Game kit', 0, 0, 0, 0, 0
            db 'TERM.COM', 0, 0, 0, 0, 0, ICON_TERMINAL, 'Terminal', 0, 0, 0, 0, 0
%ifdef POINTER
            db 'VCOMM.COM', 0, 0, 0, 0, ICON_PHONE+80h, 'Modem calls', 0, 0
%endif
            db 'COMM.COM', 0, 0, 0, 0, 0, ICON_PHONE, 'Modem calls', 0, 0
%ifdef POINTER
            db 'VBBS.COM', 0, 0, 0, 0, 0, ICON_BOARD+80h, 'BBS', 0, 0, 0, 0, 0, 0, 0, 0, 0, 0
%endif
            db 'BBS.COM', 0, 0, 0, 0, 0, 0, ICON_BOARD, 'BBS', 0, 0, 0, 0, 0, 0, 0, 0, 0, 0
%ifdef POINTER
            db 'VPBX.COM', 0, 0, 0, 0, 0, ICON_EXCHANGE+80h, 'Exchange', 0, 0, 0, 0, 0
%endif
            db 'PBX.COM', 0, 0, 0, 0, 0, 0, ICON_EXCHANGE, 'Exchange', 0, 0, 0, 0, 0
%ifdef POINTER
            db 'VMSC.COM', 0, 0, 0, 0, 0, ICON_TOWER+80h, 'Mobile net', 0, 0, 0
%endif
            db 'MSC.COM', 0, 0, 0, 0, 0, 0, ICON_TOWER, 'Mobile net', 0, 0, 0
%ifdef POINTER
            db 'VMAIL.COM', 0, 0, 0, 0, ICON_MAIL+80h, 'Mail', 0, 0, 0, 0, 0, 0, 0, 0, 0
%endif
            db 'MAIL.COM', 0, 0, 0, 0, 0, ICON_MAIL, 'Mail', 0, 0, 0, 0, 0, 0, 0, 0, 0
%ifdef POINTER
            db 'VTALK.COM', 0, 0, 0, 0, ICON_TALK+80h, 'Talk', 0, 0, 0, 0, 0, 0, 0, 0, 0
%endif
            db 'TALK.COM', 0, 0, 0, 0, 0, ICON_TALK, 'Talk', 0, 0, 0, 0, 0, 0, 0, 0, 0
%ifdef POINTER
            db 'VMOZAIKA.COM', 0, ICON_NETWORK+80h, 'Mozaika', 0, 0, 0, 0, 0, 0
%endif
            db 'MOZAIKA.COM', 0, 0, ICON_NETWORK, 'Mozaika', 0, 0, 0, 0, 0, 0
            db 'DRVLINK.COM', 0, 0, ICON_NETWORK, 'Drive link', 0, 0, 0
%ifdef POINTER
            db 'VPLAY.COM', 0, 0, 0, 0, ICON_TALK+80h, 'Music', 0, 0, 0, 0, 0, 0, 0, 0
%endif
            db 'PLAY.COM', 0, 0, 0, 0, 0, ICON_TALK, 'Music', 0, 0, 0, 0, 0, 0, 0, 0
%ifdef POINTER
            db 'VREPO.COM', 0, 0, 0, 0, ICON_NETWORK, 'GitHub', 0, 0, 0, 0, 0, 0, 0
%endif
.networks:                  ; OC has a menu for these
            db 'NOVAK.BAT', 0, 0, 0, 0, ICON_NETWORK, 'Novak server', 0
            db 'NET.BAT', 0, 0, 0, 0, 0, 0, ICON_NETWORK, 'Network', 0, 0, 0, 0, 0, 0
%ifdef POINTER
            db 'WORKGRP.COM', 0, 0, ICON_GROUP, 'Workgroups', 0, 0, 0
            db 'DATEBOOK.COM', 0, ICON_DATES, 'Date book', 0, 0, 0, 0
            db 'PHONES.COM', 0, 0, 0, ICON_ADDRESS, 'Phone book', 0, 0, 0
            db 'NOTEPAD.COM', 0, 0, ICON_NOTEPAD, 'Notepad', 0, 0, 0, 0, 0, 0
            db 'PAINT.COM', 0, 0, 0, 0, ICON_PAINT, 'Paintbrush', 0, 0, 0
            db 'CALC.COM', 0, 0, 0, 0, 0, ICON_CALC, 'Calculator', 0, 0, 0
            db 'CLOCK.COM', 0, 0, 0, 0, ICON_CLOCK, 'Clock', 0, 0, 0, 0, 0, 0, 0, 0
            db 'CARDS.COM', 0, 0, 0, 0, ICON_CARDS, 'Solitaire', 0, 0, 0, 0
            db 'MINES.COM', 0, 0, 0, 0, ICON_MINES, 'Minesweeper', 0, 0
%endif
.end:

kinds       db 'COM', ICON_PROGRAM, 'EXE', ICON_PROGRAM, 'BAT', ICON_PROGRAM
            db 'TXT', ICON_TEXT, 'ASM', ICON_TEXT, 'INC', ICON_TEXT, 'INI', ICON_TEXT, 'CFG', ICON_TEXT
            db 'LOG', ICON_TEXT, 'DIR', ICON_TEXT, 'DOC', ICON_TEXT, 'BAS', ICON_TEXT, 'ME', 0, ICON_TEXT
%ifdef POINTER
            db 'BMP', ICON_PAINT
%endif
.end:
kind_unknown db ICON_FILE

name_parent db '..', 0
name_root   db '\', 0
name_all    db '*.*', 0
name_edit   db 'EDIT.COM', 0
%ifdef POINTER
name_notepad db 'NOTEPAD.COM', 0
name_paint  db 'PAINT.COM', 0
%endif
name_xfer   db 'XFER.COM', 0
name_net    db 'NET.BAT', 0
name_novak  db 'NOVAK.BAT', 0
name_share  db 'SHARE.BAT', 0
name_netset db 'NETSET.COM', 0
name_chat   db 'CHAT.BAT', 0
name_gate   db 'GATE.COM', 0
text_again  db 13, SELF_NAME, 13, 0
text_net    db 'NET', 0
text_set    db ' SET ', 0
text_test   db ' TEST ', 0
text_ftp    db ' FTP ', 0
text_novak  db 'NOVAK . ', 0
text_after_novak db SELF_NAME, 13, 0
text_space  db ' ', 0
driver_mark db 'PKT DRVR'
name_shell  db 'COMMAND.COM', 0

title_message db SELF, 0
title_question db SELF, ' asks', 0
button_ok   dw 13
            db ' OK (Enter) ', 0
            dw 0
button_yes  dw 'Y'
            db ' Yes (Y) ', 0
            dw 'N'
            db ' No (N) ', 0
            dw 27
            db ' Cancel (Esc) ', 0
            dw 0
button_enter dw 13
            db ' OK (Enter) ', 0
            dw 27
            db ' Cancel (Esc) ', 0
            dw 0
text_bytes  db ' bytes  ', 0
text_entries db ' entries, ', 0
text_free   db ' KB free', 0
text_reading db 'Reading the disk...', 0
text_copying db 'Copying...', 0
text_moving db 'Moving...', 0
text_deleting db 'Deleting...', 0
text_every  db '\*.*', 0
text_switch db ' /C ', 0
text_send   db ' SEND ', 0
text_get    db ' GET', 0
text_exit   db 'Type EXIT to return to ', SELF, '.', 13, 10, '$'
text_memory db 13, 10, 'That program has kept the memory of ', SELF, '. Restart the computer to use it again.', 13, 10, '$'
text_any_key db 13, 10, 'Press any key to return to ', SELF, '.$'
command_print db 'COPY /B ', 0
command_lpt db ' LPT1', 0
command_format db 'FORMAT ', 0
command_diskcopy db 'DISKCOPY ', 0
question_run db 'What should DOS do?', 0
question_port db 'Through which COM port, 1 to 4?', 0
question_net db 'Number of this computer: 5, or 2.5 in network 2.', 10, 'AUTO: from a server. Empty: the same as last time.', 0
question_open db 'Whose files? A number or name. User, password: guest', 0
question_ping db 'Which computer? A number or name.', 10, 'Leave it empty to test only this one.', 0
question_talk db 'Call which computer? A number or name.', 10, 'Leave it empty to wait for a call.', 0
question_drive db 'Which drive, A or B?', 0
question_leave db LEAVING, 0
question_text db 'This kind of file is not known.', 10, 'Open it as text?', 0
question_copy db 'Copy to which folder, drive or new name?', 0
question_move db 'Move to which folder, or rename to what?', 0
question_folder db 'Name of the new folder?', 0
question_replace db 'There is such a file already. Replace it?', 0
question_delete db 'Delete it for good?', 0
question_delete_all db 'Delete everything that is marked for good?', 0
question_tree db 'The folder is not empty.', 10, 'Delete it with everything inside?', 0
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
error_edit  db SELF, ' needs EDIT.COM for this. It is on the Office', 10, 'and Programming floppies: copy it to C:\FREEDOS.', 0
error_xfer  db SELF, ' needs XFER.COM for this. It is on the FreeDOS', 10, 'floppy: copy it to C:\FREEDOS.', 0
error_net   db SELF, ' needs the Network floppy (Hayloft) for this.', 10, 'Put it in and run its INSTALL.', 0
error_novak db SELF, ' needs the Novak floppy for this.', 10, 'Put it in and run its INSTALL.', 0
error_net_card db 'There is no network card in this computer.', 10, 'A radio modem at a COM port does, too, when it is on.', 0
error_net_on db 'The network is running already.', 0
error_net_off db 'The network is not running.', 10, 'Choose "Start network" first.', 0
error_number db 'Use numbers from 1 to 254, such as 5 or 2.5.', 0

last_look   dw 0
in_folder   db 0
wait_after  db 0
say_exit    db 0
style       db PAPER
quiet       db 0            ; no messages
fresh       db 0

; What has to stay while other programs run. The rest is `order`, `items`, `cells`, `shown` and `copy_buffer`.
%macro SHELL_DATA 0
screen      resw 1
draw_cell   resw 1
colours     resw 1
rows        resw 1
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
old_stack   resw 1
block       resw 7
last_row    resb 1
moving      resb 1
deleting    resb 1
tree        resb 144
dest_folder resb 1
came_from   resb 13
found_file  resb 43
line        resb 56
tail        resb 130
home        resb 130
program     resb 144
target      resb 144
shell_path  resb 130
real_source resb 130
real_target resb 130
%ifdef POINTER
found       resb 25*PATH_SIZE+50   ; all of `known`, without the sisters of window programs
%else
found       resb 14*PATH_SIZE+50
%endif
%endmacro
