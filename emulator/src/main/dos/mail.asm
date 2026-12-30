; MAIL: letters between the users of a Novak NetWork server. They are text files in SYS:MAIL\NAME.
; Usage: MAIL             reads and writes letters
;        MAIL IVAN        writes to IVAN
;        MAIL IVAN A.TXT  sends him this text file
; Needs NVX. With WINDOW defined it becomes VMAIL, which runs in Vikna. Build with emulator/tools/build_dos.sh.
cpu 8086
org 100h
%ifdef WINDOW
%include "vikna.inc"
%endif
%include "nvx.inc"
%include "pane.inc"

LINE_SIZE   equ 72
SUBJECT_SIZE equ 48
ON_PAGE     equ 9
ROWS        equ 20                  ; of a letter at once

start:
    mov sp, stack_top
    mov si, 81h                     ; TO and a file
    mov di, whom
    mov cx, NAME_SIZE - 1
    call word_of_tail
    mov di, file
    mov cx, 78
    call word_of_tail
    call begin
    mov si, box_path                ; paths of files there: the draft and a letter
    mov di, draft_path
    mov ax, [box]
    stosw
    call copy_text
    mov si, me
    mov cx, 8                       ; more than that a directory cannot have
    call copy_some
    mov al, '\'
    stosb
    push di
    mov si, name_draft
    call copy_text
    pop cx
    sub cx, draft_path
    mov si, draft_path
    mov di, letter_path
    rep movsb
    mov [letter_name], di
    cmp byte [whom], 0
    je list
    cmp byte [file], 0
    je .write
    call check_to
    jc .no
    mov si, file
    mov di, subject
    mov cx, SUBJECT_SIZE - 1
    call copy_some
    call send_file
.no:
    mov ax, 4C00h
    int 21h
.write:
    call wipe
    call write_to
    jmp list

word_of_tail:                       ; the next word at SI in capitals to DI, at most CX letters
    lodsb
    cmp al, ' '
    je word_of_tail
.next:
    cmp al, ' '
    jbe .done
    jcxz .skip
    call capital
    stosb
    dec cx
.skip:
    lodsb
    jmp .next
.done:
    mov byte [di], 0
    dec si
    ret

copy_text:                          ; SI with its zero to DI, which then points to the zero
    lodsb
    stosb
    test al, al
    jnz copy_text
    dec di
    ret

copy_some:                          ; the same, at most CX letters
    lodsb
    test al, al
    jz .done
    stosb
    loop copy_some
.done:
    mov byte [di], 0
    ret

; ---- The list ----

list:
    mov word [before], 0
    mov word [before + 2], 0
.show:
    mov byte [where], 0
    call wipe
    mov si, before
    mov cx, 4
    mov dl, LETTERS
    call ask
    jnc .there
    mov dx, msg_no_answer
    jmp fail
.there:
    push es                         ; keep the answer, NVX needs its place again
    pop ds
    mov si, di
    push cs
    pop es
    mov di, page
    push cx
    rep movsb
    pop cx
    push cs
    pop ds
    mov byte [entries], 0
    mov si, msg_mail_of
    call print
    mov si, me
    call print
    mov si, msg_all
    call print
    mov al, [page]
    call print_number
    mov si, msg_new
    call print
    mov al, [page + 1]
    call print_number
    call new_line
    call new_line
    mov si, page + 2
    add cx, page
    mov [page_end], cx
.entry:
    cmp si, [page_end]
    jae .listed
    mov bl, [entries]
    xor bh, bh
    shl bx, 1
    mov [places + bx], si
    inc byte [entries]
    mov al, [entries]
    add al, '0'
    call put
    mov al, ' '
    call put
    add si, 8
    lodsb
    call put
    mov al, ' '
    call put
    mov cx, 74                      ; one line of the screen for each
.letter:
    lodsb
    test al, al
    jz .ended
    jcxz .letter
    dec cx
    call put
    jmp .letter
.ended:
    call new_line
    jmp .entry
.listed:
    cmp byte [entries], 0
    jne .some
    mov si, msg_none
    call print
.some:
    call new_line
%ifndef WINDOW
    mov si, msg_keys
    call print
%endif
.key:
    call key
    cmp al, 27
    je .quit
    call capital
    cmp al, 'W'
    je .write
    cmp al, 'O'
    je .older
    cmp al, 'N'
    je .newest
    cmp al, 13
    je .first
    sub al, '1'
    cmp al, [entries]
    jae .key
    mov bl, al
.open:
    xor bh, bh
    shl bx, 1
    mov si, [places + bx]
    call read_letter
    jmp .show
.first:                             ; the first that is new
    xor bx, bx
.look:
    cmp bl, [entries]
    jae .key
    push bx
    shl bx, 1
    mov si, [places + bx]
    pop bx
    cmp byte [si + 8], '*'
    je .open
    inc bx
    jmp .look
.quit:
    jmp quit
.write:
    call wipe
    mov byte [whom], 0
    call write_letter
.newest:
    jmp list
.older:
    cmp byte [entries], ON_PAGE
    jb .key
    mov si, [places + ON_PAGE * 2 - 2]
    call number_at
    mov [before], ax
    mov [before + 2], dx
    jmp .show

number_at:                          ; DX:AX = the 8 digits at SI
    xor ax, ax
    xor dx, dx
    mov cx, 8
.next:
    push cx
    mov cx, 10
    push ax
    mov ax, dx
    mul cx
    mov bx, ax
    pop ax
    mul cx
    add dx, bx
    mov bl, [si]
    inc si
    sub bl, '0'
    xor bh, bh
    add ax, bx
    adc dx, 0
    pop cx
    loop .next
    ret

print_number:                       ; AL
    xor ah, ah
    mov bl, 10
    div bl
    push ax
    test al, al
    jz .last
    call print_number
.last:
    pop ax
    mov al, ah
    add al, '0'
    jmp put

; ---- One letter ----

read_letter:                        ; SI = its line in the list
    mov di, [letter_name]
    push si
    mov cx, 8
    rep movsb
    mov si, name_end
    call copy_text
    pop si
    add si, 9                       ; who wrote it, for an answer
    mov di, whom
    mov cx, NAME_SIZE - 1
.name:
    lodsb
    cmp al, ' '
    jbe .named
    stosb
    loop .name
.named:
    mov byte [di], 0
    mov byte [where], 1
    call wipe
    mov dx, letter_path
    mov ax, 3D00h
    int 21h
    jnc .opened
    mov si, msg_gone
    call print
    call key
    ret
.opened:
    mov bx, ax
    mov byte [subject], 0
    mov word [row], 0
    mov byte [col], 0
    mov byte [stopped], 0
    mov byte [first_part], 1
.part:
    push bx
    mov dx, buffer
    mov cx, BUFFER_SIZE
    mov ah, 3Fh
    int 21h
    jc .end
    mov cx, ax
    jcxz .end
    cmp byte [first_part], 0
    je .shown
    mov byte [first_part], 0
    call find_subject
.shown:
    mov si, buffer
.character:
    lodsb
    call show_character
    cmp byte [stopped], 0
    jne .end
    loop .character
    pop bx
    jmp .part
.end:
    pop bx
    mov ah, 3Eh
    int 21h
    mov dx, letter_path             ; it is not new any more
    mov ax, 4301h
    xor cx, cx
    int 21h
    cmp byte [col], 0
    je .key_help
    call new_line
.key_help:
%ifndef WINDOW
    call new_line
    mov si, msg_letter_keys
    call print
%endif
.key:
    mov al, [stopped]               ; a key at the end of a page is as good
    mov byte [stopped], 0
    test al, al
    jnz .have_key
    call key
.have_key:
    call capital
    cmp al, 27
    je .done
    cmp al, 13
    je .done
    cmp al, 'A'
    je .answer
    cmp al, 'D'
    jne .key
    mov dx, letter_path
    mov ah, 41h
    int 21h
.done:
    ret
.answer:
    call new_line
    mov si, subject                 ; Re: once is enough
    cmp word [si], 'Re'
    je write_to.with_subject
    std
    mov si, subject + SUBJECT_SIZE - 5
    mov di, subject + SUBJECT_SIZE - 1
    mov cx, SUBJECT_SIZE - 4
    rep movsb
    cld
    mov byte [subject + SUBJECT_SIZE - 1], 0
    mov word [subject], 'Re'
    mov word [subject + 2], ': '
    jmp write_to.with_subject

find_subject:                       ; the fourth line of the letter. Keeps CX
    push cx
    mov si, buffer
    mov ah, 3
.line:
    lodsb
    dec cx
    jz .done
    cmp al, 10
    jne .line
    dec ah
    jnz .line
    add si, 9
    mov di, subject
    mov cx, SUBJECT_SIZE - 1
.letter:
    lodsb
    cmp al, ' '
    jb .end
    stosb
    loop .letter
.end:
    mov byte [di], 0
.done:
    pop cx
    ret

show_character:                     ; AL, and waits when the screen is full. [stopped] = a key that ends the reading
    cmp al, 9
    je .good
    cmp al, 13
    je .good
    cmp al, 10
    je .line
    cmp al, ' '
    jb .return
    inc byte [col]
    cmp byte [col], 78
    jb .good
.line:
    mov byte [col], 0
    inc word [row]
.good:
    call put
    cmp word [row], ROWS
    jb .return
    mov word [row], 0
    push cx
    push si
    push ax
    mov si, msg_more
    call print
    call key
    mov [last], al
    mov si, msg_no_more
    call print
    pop ax
    pop si
    pop cx
    mov al, [last]
    call capital
    cmp al, 27
    je .stop
    cmp al, 'A'
    je .stop
    cmp al, 'D'
    jne .return
.stop:
    mov [stopped], al
.return:
    ret

; ---- Writing ----

write_letter:
    mov byte [where], 2
    mov si, msg_to
    call print
    mov di, whom
    mov cx, NAME_SIZE - 1
    call read_line
    jc .no
    mov si, whom
    mov di, si
.letter:
    lodsb
    call capital
    stosb
    test al, al
    jnz .letter
    mov byte [subject], 0
    cmp byte [whom], 0
    je .no
    call check_to
    jnc write_to.known
    jmp write_to.wait
.no:
    ret

write_to:                           ; to [whom]
    mov byte [subject], 0
.with_subject:
    mov byte [where], 2
    call check_to
    jc .wait
    mov si, msg_to
    call print
    mov si, whom
    call print
    call new_line
.known:
    mov si, msg_subject
    call print
    cmp byte [subject], 0
    jne .has_subject
    mov di, subject
    mov cx, SUBJECT_SIZE - 1
    call read_line
    jc .no
    jmp short .text
.has_subject:
    mov si, subject
    call print
    call new_line
.text:
    mov si, msg_text
    call print
    mov dx, draft_path
    xor cx, cx
    mov ah, 3Ch
    int 21h
    mov dx, 5
    jc .problem
    mov [handle], ax
.line:
    mov di, line
    mov cx, LINE_SIZE
    call read_line
    jc .thrown_away
    cmp word [line], '.'
    je .end
    mov word [di], 0A0Dh
    inc di
    inc di
    mov cx, di
    mov dx, line
    sub cx, dx
    mov bx, [handle]
    mov ah, 40h
    int 21h
    jc .full
    cmp ax, cx
    je .line
.full:
    call .close
    mov si, msg_disk
    call print
    jmp short .remove_and_wait
.end:
    call .close
    call post
    jmp short .remove_and_wait
.thrown_away:
    call .close
    call remove_draft
.no:
    ret
.close:
    mov bx, [handle]
    mov ah, 3Eh
    int 21h
    ret
.problem:
    mov si, msg_disk
    call print
    jmp short .wait
.remove_and_wait:
    call remove_draft
.wait:
    mov si, msg_key
    call print
    call key
    ret

remove_draft:
    mov dx, draft_path
    mov ah, 41h
    int 21h
    ret

check_to:                           ; is there such a user? Carry and a message if not. The server looks at the name first.
    call remove_draft
    call ask_to_post
    jnc .good
    cmp al, 3                       ; only the file is missing
    je .good
    call complain
    stc
    ret
.good:
    clc
    ret

post:                               ; the draft, and says what became of it
    call ask_to_post
    jc complain
    mov si, msg_sent
    call print
    mov si, whom
    call print
    jmp new_line

complain:                           ; AL = error
    mov si, msg_nobody
    cmp al, 2
    je .name
    mov si, msg_full
    cmp al, 39
    je .name
    mov si, msg_offline
    call print
    ret
.name:
    call print
    mov si, whom
    call print
    jmp new_line

ask_to_post:
    mov si, whom
    mov di, request
    mov cx, NAME_SIZE / 2
    rep movsw
    mov si, subject
    mov cx, SUBJECT_SIZE / 2
    rep movsw
    mov si, draft_path + 2
    call copy_text
    mov cx, di
    mov si, request
    sub cx, si
    mov dl, POST
    call ask
    push cs
    pop es
    ret

send_file:                          ; [file] goes to the server first
    mov dx, file
    mov ax, 3D00h
    int 21h
    mov si, msg_no_file
    jc .say
    mov [handle], ax
    mov dx, draft_path
    xor cx, cx
    mov ah, 3Ch
    int 21h
    mov si, msg_disk
    jc .say
    mov [draft_handle], ax
.next:
    mov bx, [handle]
    mov dx, buffer
    mov cx, BUFFER_SIZE
    mov ah, 3Fh
    int 21h
    jc .read
    mov cx, ax
    jcxz .read
    mov bx, [draft_handle]
    mov ah, 40h
    int 21h
    mov si, msg_disk
    jc .stop
    cmp ax, cx
    je .next
.stop:
    call print
    call .close
    jmp remove_draft
.read:
    call .close
    call post
    jmp remove_draft
.close:
    mov bx, [draft_handle]
    mov ah, 3Eh
    int 21h
    ret
.say:
    jmp print

read_line:                          ; at most CX letters to DI, with a zero. DI = its end. Carry for Esc
    mov [line_start], di
    add cx, di
    mov [line_end], cx
.key:
    call key
    cmp al, 27
    je .escape
    cmp al, 13
    je .done
    cmp al, 8
    je .back
    cmp al, ' '
    jb .key
    cmp di, [line_end]
    jae .key
    stosb
    call put
    jmp .key
.back:
    cmp di, [line_start]
    je .key
    dec di
    call put
    mov al, ' '
    call put
    mov al, 8
    call put
    jmp .key
.escape:
    mov byte [di], 0
    call new_line
    stc
    ret
.done:
    mov byte [di], 0
    call new_line
    clc
    ret

%ifdef WINDOW
draw:
    mov si, title
    call pane_frame
    mov bl, [where]
    xor bh, bh
    shl bx, 1
    mov di, [button_lists + bx]
    mov dx, 1*256+2
    call pane_buttons
    jmp pane_draw
title       db 'Novak MAIL', 0
button_lists dw buttons_list, buttons_letter, buttons_writing
buttons_list dw 13
            db ' Next new (Enter) ', 0
            dw 'W'
            db ' Write (W) ', 0
            dw 'O'
            db ' Older (O) ', 0
            dw 'N'
            db ' Newest (N) ', 0
            dw 27
            db ' Exit (Esc) ', 0
            dw 0
buttons_letter dw 'A'
            db ' Answer (A) ', 0
            dw 'D'
            db ' Delete (D) ', 0
            dw 27
            db ' Back (Esc) ', 0
            dw 0
buttons_writing dw 13
            db ' Enter ', 0
            dw 27
            db ' Throw away (Esc) ', 0
            dw 0
%endif

%include "nvprog.inc"

name_draft  db 'DRAFT.$$$', 0
name_end    db '.MSG', 0
msg_mail_of db 'Mail of ', 0
msg_all     db '.  Letters: ', 0
msg_new     db ', new: ', 0
msg_none    db 'There are no letters here.', 13, 10, 0
msg_keys    db '1-9 read   Enter next new   W write   O older   N newest   Esc exit', 13, 10, 0
msg_letter_keys db 'A answer   D delete   Esc back', 13, 10, 0
msg_more    db 13, '-- more --', 0
msg_no_more db 13, '          ', 13, 0
msg_gone    db 'This letter cannot be opened. Press a key.', 0
msg_to      db 'To:      ', 0
msg_subject db 'Subject: ', 0
msg_text    db 'Type the letter. A line with only a dot sends it, Esc throws it away.', 13, 10, 13, 10, 0
msg_sent    db 'The letter is in the box of ', 0
msg_nobody  db 'There is no user ', 0
msg_full    db 'The letter is over 64 KB, or there is no room for more in the box of ', 0
msg_offline db 'The server does not answer, or nobody is logged in.', 13, 10, 0
msg_disk    db 'The server cannot keep the letter. Is its disk full?', 13, 10, 0
msg_no_file db 'There is no such file.', 13, 10, 0
msg_key     db 'Press a key.', 0
where       db 0                    ; 0 the list, 1 a letter, 2 writing

section .bss
BUFFER_SIZE equ 1024
before      resd 1
entries     resb 1
places      resw ON_PAGE
page_end    resw 1
page        resb 1100
letter_name resw 1
letter_path resb 48
draft_path  resb 48
row         resw 1
col         resb 1
last        resb 1
stopped     resb 1
first_part  resb 1
handle      resw 1
draft_handle resw 1
line_start  resw 1
line_end    resw 1
line        resb LINE_SIZE + 4
whom          resb NAME_SIZE
subject     resb SUBJECT_SIZE + 2
file        resb 80
request     resb NAME_SIZE + SUBJECT_SIZE + 48
buffer      resb BUFFER_SIZE
            resb 512
stack_top:
