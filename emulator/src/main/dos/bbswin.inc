; The window of BBS. Its buttons are the keys of the menu.

draw:
    mov si, title_waits
    mov di, buttons_waits
    cmp byte [where], 0
    je .title
    mov si, title_here
    mov di, buttons_line
    cmp byte [local], 0
    jne .title
    mov si, title_caller
    mov di, buttons_caller
    jmp .show
.title:
    cmp byte [where], 2
    jne .show
    mov di, buttons_menu
.show:
    call pane_frame
    mov dx, 1*256+2
    call pane_buttons
    cmp byte [where], 0     ; and who is it?
    je .nobody
    mov dx, 1*256+60
    mov si, user
    mov al, VK_BLUE
    call vk_print
.nobody:
    jmp pane_draw

title_waits db 'Hayloft BBS - waits for a call', 0
title_here  db 'Hayloft BBS - you are here yourself', 0
title_caller db 'Hayloft BBS - somebody has called', 0
ask_modem   db 'At which COM port is the modem? 1 to 4.', 0
buttons_waits dw 'l'
            db ' Log in here ', 0
            dw 27
            db ' Exit ', 0
            dw 0
buttons_line dw 13
            db ' Enter ', 0
            dw 27
            db ' Goodbye ', 0
            dw 0
buttons_caller dw 27
            db ' End the call ', 0
            dw 0
buttons_menu dw 'r'
            db ' Read ', 0
            dw 'l'
            db ' List ', 0
            dw 'p'
            db ' Post ', 0
            dw 'k'
            db ' Delete ', 0
            dw 'f'
            db ' Files ', 0
            dw 'w'
            db ' People ', 0
            dw 27
            db ' Goodbye ', 0
            dw 0

section .bss
where       resb 1          ; 0 waiting, 1 in a session, 2 in its menu
section .text
