; How GATE and NETCOM send Ethernet frames through a serial port, over a radio modem or a null modem cable.
; On the link a frame travels in pieces. Each is a KISS frame, as in XFER, with an AX.25 header and then
;     'G', link, sender, frame number, piece number (+80h in the last one), up to PIECE bytes, CRC (2)
; Lost pieces are not repeated: TCP notices and sends again.
; A piece with the type 'H' and one byte asks who has a gate there (0), or answers that (1).
; Needs linkdef.inc and serial.inc. The program has `arrived`, for a frame of CX bytes in `whole`, and `hello`, AL = byte.

; ---- The modem ----

greet:                      ; asks a radio modem for its speed and tells it to pass frames
    mov si, msg_ask
    call send_text
    call clock
    mov bx, ax
.wait:
    call receive
    jnc .character
    hlt
    call clock
    sub ax, bx
    cmp ax, 18
    jb .wait
    jmp .kiss
.character:
    mov ah, [answer+1]      ; the last four characters
    mov [answer], ah
    mov ah, [answer+2]
    mov [answer+1], ah
    mov ah, [answer+3]
    mov [answer+2], ah
    mov [answer+3], al
    cmp word [answer], '12'
    jne .not_slow
    cmp word [answer+2], '00'
    jne .not_slow
    mov byte [speed], 3     ; 1200 baud: eight bytes in each clock tick
.not_slow:
    cmp word [answer], '96'
    jne .wait
    cmp word [answer+2], '00'
    jne .wait
    mov byte [speed], 6
    jmp .wait
.kiss:
    mov si, msg_kiss

send_text:                  ; at SI, up to a zero
    lodsb
    test al, al
    jz .done
    mov dl, al
    call send
    jmp send_text
.done:
    ret

; ---- Out ----

say_hello:                  ; AL
    push ax
    mov di, output
    mov si, ax25_header
    mov cx, HEADER/2
    rep movsw
    mov al, 'H'
    stosb
    mov al, [link]
    stosb
    mov al, [sender]
    stosb
    mov ax, 8000h
    stosw
    pop ax
    stosb
    jmp finish

send_pieces:                ; the frame at SI, CX bytes
    inc byte [serial]
    xor bl, bl              ; piece
.piece:
    push cx
    push si
    mov di, output
    mov si, ax25_header
    mov dx, cx
    mov cx, HEADER/2
    rep movsw
    mov al, 'G'
    stosb
    mov al, [link]
    stosb
    mov al, [sender]
    stosb
    mov al, [serial]
    stosb
    mov al, bl
    cmp dx, PIECE
    ja .more
    or al, 80h
    jmp .index
.more:
    mov dx, PIECE
.index:
    stosb
    pop si
    mov cx, dx
    rep movsb
    push si
    push dx
    call finish
    pop dx
    pop si
    pop cx
    inc bl
    sub cx, dx
    jnz .piece
    ret

finish:                     ; adds the CRC to `output` and sends it. DI = end of data
    push bx
    mov cx, di
    sub cx, output+HEADER
    mov si, output+HEADER
    call checksum
    mov ax, dx
    stosw
    mov dl, FEND
    call send
    xor dl, dl
    call send
    mov si, output
.next:
    lodsb
    mov dl, al
    cmp al, FEND
    mov ah, TFEND
    je .escape
    cmp al, FESC
    mov ah, TFESC
    jne .plain
.escape:
    mov dl, FESC
    push ax
    call send
    pop ax
    mov dl, ah
.plain:
    call send
    cmp si, di
    jb .next
    mov dl, FEND
    call send
    pop bx
    ret

checksum:                   ; of CX bytes at SI: DX = CRC-16/CCITT
    mov dx, 0FFFFh
.byte:
    lodsb
    xor dh, al
    mov ah, 8
.bit:
    shl dx, 1
    jnc .zero
    xor dx, 1021h
.zero:
    dec ah
    jnz .bit
    loop .byte
    ret

; ---- In ----

from_link:
.next:
    call receive
    jnc .character
    ret
.character:
    cmp al, FEND
    je .end
    cmp byte [escaped], 0
    jne .unescape
    cmp al, FESC
    jne .store
    mov byte [escaped], 1
    jmp .next
.unescape:
    mov byte [escaped], 0
    cmp al, TFEND
    jne .not_fend
    mov al, FEND
    jmp .store
.not_fend:
    cmp al, TFESC
    jne .store
    mov al, FESC
.store:
    mov di, [filled]
    cmp di, FRAME_SIZE+1
    jae .next
    mov [frame-1+di], al    ; the KISS command goes before the frame
    inc word [filled]
    jmp .next
.end:
    mov byte [escaped], 0
    mov cx, [filled]
    mov word [filled], 0
    sub cx, 1+DATA+2
    jbe .next
    cmp byte [frame-1], 0
    jne .next
    push cx
    add cx, DATA-HEADER
    mov si, frame+HEADER
    call checksum
    pop cx
    cmp dx, [si]
    je .whole
    inc word [damaged]
    mov byte [changed], 1
    jmp .next
.whole:
    mov al, [link]
    cmp al, [frame+LINK]
    jne .next
    cmp byte [frame+TYPE], 'H'
    jne .no_hello
    mov al, [frame+DATA]
    call hello
    jmp .next
.no_hello:
    cmp byte [frame+TYPE], 'G'
    jne .next
    call assemble
    jmp .next

assemble:                   ; a good piece with CX bytes
    mov ax, [frame+SENDER]  ; and the number of the frame
    mov bl, [frame+INDEX]
    and bl, 7Fh
    jnz .goes_on
    mov [origin], ax
    mov byte [expected], 0
    mov word [joined], 0
.goes_on:
    cmp ax, [origin]
    jne .missing
    cmp bl, [expected]
    jne .missing
    inc byte [expected]
    mov di, [joined]
    mov ax, di
    add ax, cx
    cmp ax, LONGEST
    ja .missing
    mov [joined], ax
    add di, whole
    mov si, frame+DATA
    rep movsb
    test byte [frame+INDEX], 80h
    jz .done
    mov byte [expected], 0FFh
    mov cx, [joined]
    cmp cx, 42
    jb .done
    jmp arrived
.done:
    ret
.missing:
    mov byte [expected], 0FFh
    ret

; To GATE-0 from GATE-0, an unnumbered frame without a protocol
ax25_header     db 'G'*2, 'A'*2, 'T'*2, 'E'*2, ' '*2, ' '*2, 60h, 'G'*2, 'A'*2, 'T'*2, 'E'*2, ' '*2, ' '*2, 61h, 3, 0F0h
msg_ask         db FEND, 0FFh, FEND, 3, 'BAUD', 13, 0
msg_kiss        db 3, 'KISS ON', 13, 'RESTART', 13, 0

section .bss
sender          resb 1
link            resb 1
serial          resb 1
speed           resb 1
answer          resb 4
damaged         resw 1
changed         resb 1
escaped         resb 1
filled          resw 1
origin          resw 1
expected        resb 1
joined          resw 1
output          resb FRAME_SIZE
                resb 2
frame           resb FRAME_SIZE+2
whole           resb LONGEST
section .text
