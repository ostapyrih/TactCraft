; WINDOW: a small program for MidSoft Vikna. Make it with BUILD WINDOW and start it from Vikna.
; VIKNA.INC draws the windows and describes everything else that you can use.

        org 0x100
        %include "vikna.inc"

start:
again:
        call vk_desk                    ; draw everything
        mov si, title
        mov dx, 0x0514                  ; row 5, column 20
        mov bx, 0x0a28                  ; 10 rows, 40 columns
        call vk_window

        mov si, text
        mov dx, 0x0817
        mov al, VK_PAPER
        call vk_print
        push dx                         ; it goes on behind the text
        mov ax, [clicks]
        xor dx, dx
        mov di, number
        call vk_number
        pop dx
        mov si, number
        mov al, VK_BLUE
        call vk_print

        mov si, button_more
        mov dx, 0x0b17
        mov cx, 13                      ; a click is the same as Enter
        call vk_button
        mov si, button_exit
        mov cx, 27                      ; and here as Esc
        call vk_button

        call vk_wait                    ; for a key or a click
        cmp ax, 27
        je done
        cmp ax, 13
        jne again
        inc word [clicks]
        jmp again

done:   mov ax, 0x4c00
        int 0x21

title:  db "My first window", 0
text:   db "Clicks so far: ", 0
button_more: db " One more (Enter) ", 0
button_exit: db " Exit (Esc) ", 0
clicks: dw 0
number: db 0, 0, 0, 0, 0, 0
