; What MAIL and TALK have in common: the start, the server, and text in DOS or in a window of Vikna.
; Include it between code and data. The program has a routine `draw` for its window, see pane.inc.

begin:                              ; finds NVX, the drive and who uses this computer
    cld
%ifdef WINDOW
    mov al, 3
    call pane_open
    mov byte [pane_cursor], VK_INK^VK_PAPER
%endif
    mov ax, NVX_ID << 8
    int 2Fh
    mov dx, msg_no_nvx
    cmp al, 0FFh
    jne fail
    cmp bx, 'NV'
    jne fail
    mov al, [es:di + INFO_DRIVE]
    mov [box], al
    push cs
    pop es
    mov dl, WHO
    xor cx, cx
    call ask
    jc .failed
    cmp byte [es:di], 0
    mov dx, msg_no_login
    je fail
    mov si, di
    mov di, me
    mov cx, NAME_SIZE / 2
    push es
    pop ds
    push cs
    pop es
    rep movsw
    push cs
    pop ds
    ret
.failed:
    mov dx, msg_no_answer
fail:                               ; DX = message
    push cs
    pop ds
    push cs
    pop es
%ifdef WINDOW
    jmp pane_fail
%endif
    mov ah, 9
    int 21h
    mov ax, 4C01h
    int 21h

ask:                                ; DL = function, CX = bytes at SI. Returns ES:DI -> CX bytes, or carry and AL
    mov ax, NVX_ID << 8 | 1
    int 2Fh
    cld
    ret

put:                                ; AL. Keeps all registers
%ifdef WINDOW
    jmp pane_put
%else
    push ax
    push bx
    push bp
    mov ah, 0Eh
    mov bx, 7
    int 10h
    pop bp
    pop bx
    pop ax
    ret
%endif

print:                              ; the text at SI up to its zero. Returns SI behind it
    push ax
.next:
    lodsb
    test al, al
    jz .done
    call put
    jmp .next
.done:
    pop ax
    ret

new_line:
    push si
    mov si, end_of_line
    call print
    pop si
    ret

wipe:                               ; an empty screen
%ifdef WINDOW
    mov al, [pane_top]
    jmp pane_open
%else
    mov ah, 0Fh
    int 10h
    xor ah, ah
    int 10h
    ret
%endif

key:                                ; waits for one: AX
    LOOK
    jnz .there
    REST
    jmp key
.there:
    TAKE
%ifdef WINDOW
    cmp ah, 4                       ; a click on a place without a meaning
    jb .done
    test al, al
    jnz key
.done:
%endif
    ret

capital:
    cmp al, 'a'
    jb .done
    cmp al, 'z'
    ja .done
    sub al, 32
.done:
    ret

quit:
%ifndef WINDOW
    call new_line
%endif
    mov ax, 4C00h
    int 21h

end_of_line db 13, 10, 0
msg_no_nvx  db 'Type NOVAK first: it connects this computer to a server.', 13, 10, '$'
msg_no_login db 'Nobody is logged in here. Type LOGIN.', 13, 10, '$'
msg_no_answer db 'The server does not answer, or nobody is logged in.', 13, 10, '$'
box         db 'F:'                 ; these two belong together: what the server calls the path is behind the drive
box_path    db '\SYS\MAIL\', 0
me          times NAME_SIZE db 0
