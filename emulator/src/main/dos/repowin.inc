; The window of REPO: the buttons put together the same commands as in DOS

window_main:
    mov word [listing], 0   ; and browsing: this memory is not cleared
    mov al, 3
    call pane_open
    mov byte [pane_cursor], VK_INK^VK_PAPER
    call read_folder
    mov dx, msg_welcome
    call print
.next:
    LOOK
    jz .next
    TAKE
    cmp al, 27
    je .exit
    mov si, choices
.find:
    cmp word [si], 0
    je .next
    cmp ax, [si]
    je .found
    add si, 6
    jmp .find
.exit:
    mov ax, 4C00h
    int 21h
.found:
    cmp word [si+2], 1
    je .programs
    cmp word [si+2], 0
    je .folder
    push si
    mov di, command
    mov bx, [si+2]
    call .add               ; the word
    pop si
    mov dx, [si+4]
    test dx, dx
    jz .run
    mov al, ' '
    stosb
    push di
    call ask_words
    pop di
    jc .next
    mov bx, words_typed
    call .add
.run:
    mov byte [di], 13
    sub di, command
    mov [command_size], di
    mov dx, msg_sign
    call print
    mov si, command         ; so that one learns the commands
    mov cx, di
    call show_text
    mov dx, msg_line
    call print
    call work
    call read_folder        ; a new program has a new one
    jmp .next
.folder:
    mov si, folder
    mov di, words_typed
    call settings_copy
    mov dx, ask_folder
    call ask_offered
    jc .next
    call change_folder
    jc .bad
    jmp .next
.bad:
    call print
    jmp .next
.programs:
    call browse
    jmp .next
.add:                       ; BX = text to DI, which goes on behind it
    mov al, [bx]
    test al, al
    jz .added
    stosb
    inc bx
    jmp .add
.added:
    ret

change_folder:              ; to words_typed, which it makes if necessary. Carry: DX = message
    mov dx, words_typed
    cmp byte [words_typed+1], ':'
    jne .change
    mov dl, [words_typed]
    and dl, 0DFh
    sub dl, 'A'
    mov ah, 0Eh
    int 21h
    mov dx, words_typed
    cmp byte [words_typed+2], 0
    je .changed
.change:
    mov ah, 3Bh
    int 21h
    jnc .changed
    mov dx, words_typed     ; a new one, as for a new program
    mov ah, 39h
    int 21h
    jc .bad
    mov dx, words_typed
    mov ah, 3Bh
    int 21h
.changed:
    call read_folder
    clc
    ret
.bad:
    call read_folder
    mov dx, msg_no_folder
    stc
    ret

; ---- The list of all programs ----

ROW         equ 77          ; a line of the list with its zero
MOST_ROWS   equ 320

browse:
    mov word [words_typed], 0
.again:                     ; words_typed = what to look for
    mov di, command
    mov bx, word_list
    call window_main.add
    mov bx, words_typed
    call window_main.add
    mov byte [di], 13
    sub di, command
    mov [command_size], di
    push di
    mov dx, msg_asking
    call print
    pop di
    xor ax, ax
    mov [rows], ax
    mov [first], ax
    mov [chosen], ax
    mov [column], ax
    mov byte [listing], 1
    mov byte [pane_new], 1
    call work
    mov byte [listing], 0
    cmp word [column], 0    ; the last line has no end when somebody pressed Esc
    je .show
    mov word [column], 0
.show:
    cmp word [rows], 0
    jne .look
    ret                     ; the pane says why
.look:
    mov byte [browsing], 1
    mov byte [pane_new], 1
.next:
    LOOK
    jz .next
    TAKE
    cmp ax, 400h
    jb .key
    cmp ax, 400h+30
    jae .key
    sub ax, 400h            ; a click on a line, two take it
    add ax, [first]
    cmp ax, [rows]
    jae .next
    mov [chosen], ax
    cmp byte [pane_times], 2
    jb .next
.install:                   ; REPO knows where
    mov bx, word_install
    mov di, command
    call window_main.add
    jmp .command
.key:
    cmp al, 27
    je .close
    cmp al, 13
    je .install
    cmp ax, 1F00h           ; Alt+S
    je .take
    cmp ax, 2100h           ; Alt+F
    je .find
    mov bx, [chosen]
    mov cl, [page]
    xor ch, ch
    cmp ax, 4800h
    je .up
    cmp ax, 5000h
    je .down
    cmp ax, 4900h
    je .page_up
    cmp ax, 5100h
    je .page_down
    cmp ax, 4700h
    je .home
    cmp ax, 4F00h
    jne .next
    mov bx, [rows]
.up:
    dec bx
    jmp .there
.down:
    inc bx
    jmp .there
.page_up:
    sub bx, cx
    jmp .there
.page_down:
    add bx, cx
    jmp .there
.home:
    xor bx, bx
.there:
    test bx, bx
    jns .not_above
    xor bx, bx
.not_above:
    cmp bx, [rows]
    jb .not_below
    mov bx, [rows]
    dec bx
.not_below:
    mov [chosen], bx
    mov ax, bx              ; and the page goes with it
    cmp ax, [first]
    jb .scroll
    sub ax, cx
    inc ax
    js .next
    cmp ax, [first]
    jle .next
.scroll:
    mov [first], ax
    jmp .next
.close:
    mov byte [browsing], 0
    mov byte [pane_new], 1
    ret
.find:
    mov dx, ask_find
    call ask_words
    mov byte [browsing], 0
    jmp .again
.take:
    call chosen_row         ; the name of its folder: what is behind the slash, up to 8 letters
    mov bx, si
.slash:
    lodsb
    cmp al, '/'
    jne .not_slash
    mov bx, si
.not_slash:
    cmp al, ' '
    ja .slash
    mov si, bx
    mov di, words_typed
    push ds                 ; programs live on the hard disk, if there is one
    mov ax, 40h
    mov ds, ax
    mov al, [75h]
    pop ds
    test al, al
    mov al, 'C'
    jnz .drive
    mov al, [folder]
.drive:
    stosb
    mov ax, ':\'
    stosw
    mov cx, 8
.name:
    lodsb
    cmp al, ' '
    jbe .named
    cmp al, '.'
    je .named
    cmp al, 'a'
    jb .capital
    cmp al, 'z'
    ja .capital
    sub al, 32
.capital:
    stosb
    loop .name
.named:
    mov byte [di], 0
    mov dx, ask_where
    call ask_offered
    jc .next_far
    call change_folder
    jnc .get
    mov si, dx
    call pane_text
    call vk_message
.next_far:
    mov byte [pane_new], 1
    jmp .next
.get:
    mov di, command
    mov bx, word_get
    call window_main.add
.command:
    mov al, ' '
    stosb
    call chosen_row
.address:
    lodsb
    cmp al, ' '
    jbe .ready
    stosb
    jmp .address
.ready:
    mov byte [di], 13
    sub di, command
    mov [command_size], di
    mov byte [browsing], 0
    mov byte [pane_new], 1
    mov dx, msg_sign
    call print
    mov si, command
    mov cx, [command_size]
    call show_text
    mov dx, msg_line
    call print
    jmp work

chosen_row:                 ; SI
    mov ax, [chosen]
row_place:                  ; of the row AX
    push dx
    mov dx, ROW
    mul dx
    add ax, list_rows
    mov si, ax
    pop dx
    ret

list_ends:                  ; words behind the list are for people
    cmp byte [result], 0
    je .done
    mov byte [listing], 0
.done:
    ret

list_text:                  ; CX letters at SI, not 0, go to the list
    push di
    push bx
.next:
    lodsb
    cmp al, 13
    je .skip
    cmp al, 10
    je .line
    cmp word [rows], MOST_ROWS
    jae .skip
    mov bx, [column]
    cmp bx, ROW-1
    jae .skip
    push ax
    push si
    mov ax, [rows]
    call row_place
    mov di, si
    pop si
    pop ax
    mov [di+bx], al
    mov byte [di+bx+1], 0
    inc word [column]
.skip:
    loop .next
    mov byte [pane_new], 1
    pop bx
    pop di
    ret
.line:
    cmp word [column], 0
    je .skip
    mov word [column], 0
    inc word [rows]
    jmp .skip

draw_list:
    mov si, title_list
    call pane_frame
    mov di, buttons_list
    mov dx, 1*256+2
    call pane_buttons
    mov ax, [chosen]        ; which one it is, and how many there are
    inc ax
    xor dx, dx
    mov di, count
    call vk_number
    mov si, text_of
    call vk_add
    mov ax, [rows]
    xor dx, dx
    call vk_number
    mov si, count
    mov dx, 1*256+62
    mov al, VK_PAPER
    call vk_print
    mov cl, [vk_last_row]
    sub cl, 3
    mov [page], cl
    xor ch, ch
    mov dh, 3
    mov ax, [first]
.row:
    cmp ax, [rows]
    jae .done
    push ax
    push cx
    mov cl, VK_PAPER
    cmp ax, [chosen]
    jne .style
    mov cl, VK_INK
.style:
    push ax
    mov ch, cl              ; the whole line in this style
    mov cl, ' '
    mov bx, 1*256+78
    mov dl, 1
    call vk_fill
    pop ax
    call row_place
    mov al, ch
    mov dl, 2
    call vk_print
    mov dl, 1
    mov cl, dh
    sub cl, 3
    mov ch, 4
    mov bx, 1*256+78
    call vk_zone
    inc dh
    pop cx
    pop ax
    inc ax
    loop .row
.done:
    ret

ask_words:                  ; DX = question. Carry without an answer
    mov byte [words_typed], 0
ask_offered:
    call pane_all
    call pane_text
    mov di, words_typed
    call vk_ask
    mov byte [pane_new], 1
    jc .done
    cmp byte [words_typed], 1   ; carry when it is empty
.done:
    ret

read_folder:
    mov ah, 19h
    int 21h
    add al, 'A'
    mov [folder], al
    mov word [folder+1], ':\'
    mov si, folder+3
    xor dl, dl
    mov ah, 47h
    int 21h
    mov byte [folder+66], 0
    mov byte [pane_new], 1
    ret

draw:
    cmp byte [browsing], 0
    jne draw_list
    mov si, title
    call pane_frame
    mov di, buttons
    mov dx, 1*256+2
    call pane_buttons
    mov si, folder
    mov dx, 2*256+2
    mov al, VK_PAPER
    call vk_print
    jmp pane_draw

put:
    jmp pane_put

key:                        ; AL = key, or ZF. Nothing for a click, but Esc
    LOOK
    jz .done
    TAKE
    cmp ah, 4
    jb .key
    xor al, al
.key:
    or ah, 1
.done:
    ret

rest:                       ; LOOK has waited already
    ret

stop_key:
tcp_idle:
    call key
    jz .no
    cmp al, 27
    stc
    je .done
.no:
    clc
.done:
    ret

title       db 'Hayloft REPO', 0
buttons     dw 11Eh
            db ' All programs ', 0
            dw 11Fh
            db ' Status ', 0
            dw 12Eh
            db ' Commit ', 0
            dw 119h
            db ' Pull ', 0
            dw 131h
            db ' New ', 0
            dw 130h
            db ' Build ', 0
            dw 126h
            db ' Log ', 0
            dw 116h
            db ' Login ', 0
            dw 121h
            db ' Folder ', 0
            dw 0

; key, word, question behind it. Without a word: another folder
choices     dw 1E00h, 1, 0
            dw 1F00h, word_status, 0
            dw 2E00h, word_commit, ask_commit
            dw 1900h, word_pull, 0
            dw 3100h, word_new, ask_new
            dw 3000h, word_build, 0
            dw 2600h, word_log, 0
            dw 1600h, word_login, 0
            dw 2100h, 0, 0
            dw 0
word_status db 'STATUS', 0
word_pull   db 'PULL', 0
word_new    db 'NEW', 0
word_get    db 'GET', 0
word_install db 'INSTALL', 0
word_log    db 'LOG', 0
word_login  db 'LOGIN', 0
msg_asking  db 'Asking the ender archive for its programs...', 13, 10, '$'
word_list   db 'LIST ', 0
ask_commit  db 'What is new in this version?$'
ask_new     db 'Name of the new program, up to 8 letters:$'
ask_find    db 'Part of a name or of its line, empty for all:$'
ask_where   db 'Folder for its source. A new name makes a folder.$'
title_list  db 'Programs in the ender archive', 0
text_of     db ' of ', 0
buttons_list dw 13
            db ' Install ', 0
            dw 11Fh
            db ' Source ', 0
            dw 121h
            db ' Find ', 0
            dw 149h
            db ' Up ', 0
            dw 151h
            db ' Down ', 0
            dw 27
            db ' Close ', 0
            dw 0
ask_folder  db 'Folder with one program. A new name makes a folder.$'
msg_no_folder db 'There is no such folder.', 13, 10, '$'
msg_sign    db 13, 10, '> REPO $'
msg_welcome db 'Keeps the program in this folder on GitHub, for all worlds. Alt and the first', 13, 10
            db 'letter work, too (Login: Alt+U).', 13, 10, '$'

section .bss
folder      resb 70
words_typed resb 100
listing     resb 1          ; texts go to the list
browsing    resb 1          ; the list is on the screen
rows        resw 1
first       resw 1          ; at the top of the screen
chosen      resw 1
column      resw 1
page        resb 1
count       resb 20
list_rows   resb (MOST_ROWS+1)*ROW
section .text
