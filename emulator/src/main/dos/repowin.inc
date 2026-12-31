; The window of REPO: the buttons put together the same commands as in DOS

window_main:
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
    jmp .next
.folder:
    mov si, folder
    mov di, words_typed
    call settings_copy
    mov dx, ask_folder
    call ask_offered
    jc .next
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
    mov dx, msg_no_folder
    jc .bad
    mov dx, words_typed
    mov ah, 3Bh
    int 21h
.changed:
    call read_folder
    jmp .next
.bad:
    call print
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
buttons     dw 11Fh
            db ' Status ', 0
            dw 12Eh
            db ' Commit ', 0
            dw 119h
            db ' Pull ', 0
            dw 131h
            db ' New ', 0
            dw 122h
            db ' Get ', 0
            dw 126h
            db ' Log ', 0
            dw 116h
            db ' Login ', 0
            dw 121h
            db ' Folder ', 0
            dw 27
            db ' Exit ', 0
            dw 0

; key, word, question behind it. Without a word: another folder
choices     dw 1F00h, word_status, 0
            dw 2E00h, word_commit, ask_commit
            dw 1900h, word_pull, 0
            dw 3100h, word_new, ask_new
            dw 2200h, word_get, ask_get
            dw 2600h, word_log, 0
            dw 1600h, word_login, 0
            dw 2100h, 0, 0
            dw 0
word_status db 'STATUS', 0
word_commit db 'COMMIT', 0
word_pull   db 'PULL', 0
word_new    db 'NEW', 0
word_get    db 'GET', 0
word_log    db 'LOG', 0
word_login  db 'LOGIN', 0
ask_commit  db 'What is new in this version?$'
ask_new     db 'Name of the new program, up to 8 letters:$'
ask_get     db 'Whose program? As in IVAN/SNAKE$'
ask_folder  db 'Folder with one program. A new name makes a folder.$'
msg_no_folder db 'There is no such folder.', 13, 10, '$'
msg_sign    db 13, 10, '> REPO $'
msg_welcome db 'Keeps the program in this folder on GitHub, for all worlds. Alt and the first', 13, 10
            db 'letter work, too (Login: Alt+U).', 13, 10, '$'

section .bss
folder      resb 70
words_typed resb 100
section .text
