; The first program. Build it with: BUILD HELLO

        cpu 8086
        org 0x100               ; DOS loads a .COM file here

        mov dx,message
        mov ah,9                ; "print a text that ends with a dollar"
        int 0x21                ; ask DOS to do it
        mov ax,0x4c00           ; "back to DOS, no error"
        int 0x21

message:
        db "Hello from my own program!",13,10,"$"
