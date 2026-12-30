; NETCARD: which network card is at 300h, or with NETCARD 340 at 340h? For NET.BAT and ROUTE.BAT, because each driver believes whatever it finds there.
; Leaves the errorlevel 0 for an NE1000, 1 for none, 2 for an NE2000
; and 3 when a packet driver works with it already: looking at the card would stop it.
        cpu 8086
        org 100h

        cld
        push es
        mov ax, 3560h
        cmp byte [80h], 0
        je .first
        mov word [base], 340h
        inc ax                  ; its driver has the next interrupt
.first:
        int 21h
        lea di, [bx + 3]
        mov si, mark
        mov cx, 4
        repe cmpsw
        pop es
        jne .look
        mov ax, 4C03h
        int 21h
.look:  mov dx, [base]
        add dx, 1Fh             ; reading resets the card
        in al, dx
        out dx, al
        mov cx, 1000
.settle:
        loop .settle
        mov si, setup
        mov cx, (setup.end - setup) / 2
.next:  lodsw                   ; register and value
        mov dx, [base]
        add dl, al
        mov al, ah
        out dx, al
        loop .next
        mov dx, [base]
        in al, dx
        cmp al, 0Ah
        jne .none
        mov di, address
        mov cx, 32
        mov dx, [base]
        add dx, 10h
.read:  in al, dx
        stosb
        loop .read
        cmp word [address + 28], 5757h  ; an NE2000 shows each byte twice, also its mark at the end
        je .wide
        cmp word [address + 14], 5757h
        jne .none
        mov ax, 4C00h
        int 21h
.wide:  mov ax, 4C02h
        int 21h
.none:  mov ax, 4C01h
        int 21h

base    dw 300h
mark:   db 'PKT DRVR'
setup:  db 0, 21h, 0Eh, 48h, 0Ch, 20h, 0Dh, 2, 0Fh, 0, 7, 0FFh, 0Ah, 32, 0Bh, 0, 8, 0, 9, 0, 0, 0Ah
.end:
address:
