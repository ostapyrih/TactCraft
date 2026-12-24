; The brain of a telephone exchange at COM1. Build it with: BUILD SWITCH
; Whoever lifts the handset dials the two digits of a line, 01 to 24. That is all it can do;
; EXCHANGE.TXT has everything that the exchange understands. Make a better one!

        cpu 8086
        org 0x100

LINES:  equ 24

start:
        cld
        call com_open
        mov dx,m_hello
        mov ah,9
        int 0x21
        mov si,t_reset
        call com_text
        mov di,text

main:                           ; gather one line of text from the exchange
        mov ah,1
        int 0x16
        jz .no_key
        mov ah,0
        int 0x16
        cmp al,27
        je quit
.no_key:
        call com_read
        jnc .got
        hlt                     ; sleep until something happens
        jmp main
.got:
        cmp al,10
        je main
        cmp al,13
        je .line
        cmp di,text+60
        jnb main
        stosb
        jmp main
.line:
        mov byte [di],0
        call event
        mov di,text
        jmp main

quit:
        mov si,t_reset
        call com_text
        call com_close
        mov ax,0x4c00
        int 0x21

event:                          ; the first letters are enough to tell them apart
        mov si,text
        cmp word [text],'O'+'F'*256
        je lifted
        cmp word [text],'O'+'N'*256
        je put_down
        cmp word [text],'D'+'I'*256
        je digit
        ret

number:                         ; skips a word, then BX = the number behind it
        lodsb
        cmp al,0
        je .bad
        cmp al,' '
        jne number
        xor bx,bx
.next:
        lodsb
        sub al,'0'
        cmp al,9
        ja .done
        mov cl,al
        mov al,10
        mul bl
        add al,cl
        mov bl,al
        jmp .next
.bad:
        xor bx,bx
.done:
        dec si
        ret

lifted:                         ; OFFHOOK line
        call number
        mov byte [bx+off],1
        mov byte [bx+first],0
        mov al,[bx+partner]
        cmp al,0
        je .dial
        mov si,t_connect        ; it was ringing: CONNECT line partner
        call command
        mov al,' '
        call com_write
        mov bl,[bx+partner]
        jmp send_number
.dial:
        mov si,t_dial
        jmp tone

put_down:                       ; ONHOOK line
        call number
        mov byte [bx+off],0
        mov al,[bx+partner]
        cmp al,0
        je .done
        mov byte [bx+partner],0
        mov bl,al
        mov byte [bx+partner],0
        cmp byte [bx+off],0
        je .ringing
        mov si,t_busy           ; the other one hears that it is over
        jmp tone
.ringing:
        mov si,t_stop
        jmp send_command
.done:
        ret

digit:                          ; DIGIT line digit
        call number
        inc si
        mov al,[si]
        sub al,'0'
        cmp al,9
        ja .ignore
        cmp byte [bx+partner],0
        jne .ignore
        cmp byte [bx+first],0
        jne .second
        add al,'0'              ; keep it as a letter, so that it is never 0
        mov [bx+first],al
        mov si,t_off
        jmp tone
.ignore:
        ret
.second:
        mov cl,al
        mov al,[bx+first]
        sub al,'0'
        mov ah,10
        mul ah
        add al,cl
        mov byte [bx+first],0
        mov ah,0
        mov di,ax               ; the line that is called
        cmp al,0
        je .busy
        cmp al,LINES
        ja .busy
        cmp byte [di+off],0
        jne .busy
        cmp byte [di+partner],0
        jne .busy
        mov [bx+partner],al
        mov [di+partner],bl
        mov si,t_ringing
        call tone
        mov bx,di
        mov si,t_ring
        jmp send_command
.busy:
        mov si,t_busy

tone:                           ; TONE line what; BX = line, SI = what
        push si
        mov si,t_tone
        call command
        pop si
        call com_text
        jmp end_line

send_command:                   ; SI = command, BX = line
        call command
        jmp end_line

command:
        call com_text
        push bx
        call digits
        pop bx
        ret

send_number:
        call digits
end_line:
        mov al,13
        jmp com_write

digits:                         ; BL as two digits
        mov al,bl
        mov ah,0
        mov cl,10
        div cl
        push ax
        add al,'0'
        call com_write
        pop ax
        mov al,ah
        add al,'0'
        jmp com_write

%include "comport.inc"

m_hello: db "The exchange at COM1 works for me now. Esc ends it.",13,10,"$"
t_reset: db "RESET",13,0
t_tone: db "TONE ",0
t_dial: db " DIAL",0
t_busy: db " BUSY",0
t_ringing: db " RINGING",0
t_off:  db " OFF",0
t_ring: db "RING ",0
t_stop: db "STOP ",0
t_connect: db "CONNECT ",0

off:    times 25 db 0           ; is the handset lifted? The first one is not used.
first:  times 25 db 0           ; the first digit, or 0
partner: times 25 db 0          ; who it talks to or rings
text:   times 64 db 0
