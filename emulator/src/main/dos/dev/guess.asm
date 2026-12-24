; A game: find a number from 1 to 99. Build it with: BUILD GUESS

        cpu 8086
        org 0x100

start:
        mov ah,0                ; clock ticks since midnight are random enough
        int 0x1a
        mov ax,dx
        xor dx,dx
        mov bx,99
        div bx                  ; DX = 0 to 98
        inc dx
        mov [secret],dl
        mov dx,m_hello
        call print
round:
        mov dx,m_ask
        call print
        call number
        cmp al,0                ; nothing typed: enough
        je quit
        cmp al,[secret]
        je found
        mov dx,m_low
        jb .tell
        mov dx,m_high
.tell:
        call print
        jmp round
found:
        mov dx,m_found
        call print
quit:
        mov ax,0x4c00
        int 0x21

number:                         ; reads a number into AL
        xor bl,bl
.key:
        mov ah,1                ; "read a key and show it"
        int 0x21
        cmp al,13
        je .done
        sub al,'0'
        cmp al,9
        ja .key
        mov cl,al
        mov al,bl
        mov ah,10
        mul ah
        add al,cl
        mov bl,al
        jmp .key
.done:
        push bx
        mov dx,m_line
        call print
        pop ax
        ret

print:
        mov ah,9
        int 0x21
        ret

secret: db 0
m_hello: db "I have a number from 1 to 99.",13,10,"$"
m_ask:  db "Your guess: $"
m_low:  db "Too low.",13,10,"$"
m_high: db "Too high.",13,10,"$"
m_found: db "That is it!",13,10,"$"
m_line: db 13,10,"$"
