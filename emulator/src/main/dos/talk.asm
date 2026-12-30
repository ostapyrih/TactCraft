; TALK: talks with the others who are logged in at a Novak NetWork server. Usage: TALK [room]
; Needs NVX. With WINDOW defined it becomes VTALK, which runs in Vikna. Build with emulator/tools/build_dos.sh.
cpu 8086
org 100h
%ifdef WINDOW
%include "vikna.inc"
%endif
%include "nvx.inc"
%include "pane.inc"

LINE_SIZE   equ 60
POLL        equ 9                   ; ticks between two questions to the server

start:
    mov sp, stack_top
    mov si, 81h
.argument:
    lodsb
    cmp al, 13
    je .named
    cmp al, ' '
    jbe .argument
    call take_room
.named:
    call begin
    mov si, msg_hello
    call print
    mov si, msg_help
    call print
    call enter

main:
    LOOK
    jz .none
    TAKE
    call typed
    jmp main
.none:
    REST
    push es
    mov ax, 40h
    mov es, ax
    mov ax, [es:6Ch]
    pop es
    mov dx, ax
    sub ax, [asked]
    cmp ax, POLL
    jb main
    mov [asked], dx
    call listen
    jmp main

enter:                              ; the room
    mov word [known], 0
    mov word [known + 2], 0
    call erase
    mov si, msg_room
    call print
    mov si, room
    call print
    call new_line
    call listen
    jmp show_line

take_room:                          ; a name from AL and SI to [room]
    mov di, room
    mov cx, NAME_SIZE - 1
.next:
    cmp al, ' '
    jbe .done
    call capital
    stosb
    lodsb
    loop .next
.done:
    xor al, al
    inc cx
    rep stosb
    ret

listen:
.again:
    mov si, known                   ; the room is behind it
    mov cx, 4 + NAME_SIZE
    mov dl, LISTEN
    call ask
    jc .failed
    push word [es:di]
    pop word [known]
    push word [es:di + 2]
    pop word [known + 2]
    add di, 4
    sub cx, 4
    jz .done
    call erase
    push cx
.next:
    mov al, [es:di]
    inc di
    test al, al
    jz .line
    call put
    jmp short .counted
.line:
    push es
    push cs
    pop es
    call new_line
    pop es
.counted:
    loop .next
    push cs
    pop es
    call show_line
    pop cx
    cmp cx, 900                     ; that was not all
    jae .again
.done:
    push cs
    pop es
    ret
.failed:
    push cs
    pop es
    mov dx, msg_no_answer
    jmp fail

erase:                              ; what is being typed, so that a message can take its place
    push cx
    mov al, 13
    call put
    mov cx, [length]
    inc cx
    inc cx
.next:
    mov al, ' '
    call put
    loop .next
    mov al, 13
    call put
    pop cx
    ret

show_line:
    mov si, prompt
    call print
    mov bx, [length]
    mov byte [line + bx], 0
    mov si, line
    jmp print

typed:                              ; AX
    mov bx, [length]
    cmp al, 27
    je leave_all
    cmp al, 13
    je .enter
    cmp al, 8
    je .back
    cmp al, ' '
    jb .done
%ifdef WINDOW
    cmp ah, 4
    jb .letter
    mov cx, ax
    and ch, 0FEh
    cmp ch, 4
    je .done
.letter:
%endif
    cmp bx, LINE_SIZE
    jae .done
    mov [line + bx], al
    inc word [length]
    jmp put
.back:
    test bx, bx
    jz .done
    dec word [length]
    call put
    mov al, ' '
    call put
    mov al, 8
    jmp put
.done:
    ret
.enter:
    test bx, bx
    jz .done
    call erase
    mov bx, [length]
    mov byte [line + bx], 0
    mov word [length], 0
    cmp byte [line], '/'
    je .command
    mov si, line
    mov cx, bx
    inc cx
    mov dl, SAY
    call ask
    push cs
    pop es
    jnc .said
    mov dx, msg_no_answer
    jmp fail
.said:
    call show_line
    jmp listen
.command:
    mov al, [line + 1]
    call capital
    cmp al, 'W'
    je .who
    cmp al, 'R'
    je .room
    cmp al, 'Q'
    je leave_all
    mov si, msg_help
    call print
    jmp show_line
.room:
    mov si, line + 1
.word:
    lodsb
    test al, al
    jz .no_room
    cmp al, ' '
    ja .word
    lodsb
    cmp al, ' '
    jbe .no_room
    call take_room
    jmp enter
.no_room:
    mov si, msg_help
    call print
    jmp show_line
.who:
    mov dl, USERLIST
    xor cx, cx
    call ask
    jc .shown
    mov si, msg_users
    call print
.user:
    cmp cx, NAME_SIZE
    jb .shown
    push cx
    xor bx, bx
.name:
    mov al, [es:di + bx]
    test al, al
    jz .named
    call put
    inc bx
    cmp bx, NAME_SIZE
    jb .name
.named:
    mov al, ' '
    call put
    call put
    pop cx
    add di, NAME_SIZE
    sub cx, NAME_SIZE
    jmp .user
.shown:
    push cs
    pop es
    call new_line
    jmp show_line

leave_all:
    mov dl, LEAVE_ROOM
    xor cx, cx
    call ask
    push cs
    pop es
    jmp quit

%ifdef WINDOW
draw:
    mov si, title
    call pane_frame
    mov di, buttons
    mov dx, 1*256+2
    call pane_buttons
    mov dx, 1*256+50
    mov si, room
    mov al, VK_BLUE
    call vk_print
    jmp pane_draw
title       db 'Novak TALK', 0
buttons     dw 13
            db ' Say (Enter) ', 0
            dw 27
            db ' Leave (Esc) ', 0
            dw 0
%endif

%include "nvprog.inc"

prompt      db '> ', 0
msg_hello   db 'Novak TALK. Type and press Enter, Esc ends.', 13, 10, 0
msg_help    db '/WHO: who is logged in.  /ROOM GAMES: into another room.  /QUIT', 13, 10, 0
msg_room    db 'Room ', 0
msg_users   db 'Logged in: ', 0
length      dw 0
asked       dw 0
known       dd 0
room        db 'LOBBY'
            times NAME_SIZE - 5 db 0

section .bss
line        resb LINE_SIZE + 4
            resb 512
stack_top:
