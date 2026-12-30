; The commands of Novak NetWork for DOS, one program for each of LOGIN, LOGOUT, SETPASS, WHOAMI, SLIST and USERLIST:
; build_dos.sh defines TOOL_LOGIN and so on. They need NVX.
    cpu 8086
    org 100h
%include "nvx.inc"

    cld
    mov ax, NVX_ID << 8
    int 2Fh
    mov dx, msg_no_nvx
    cmp al, 0FFh
    jne fail
    cmp bx, 'NV'
    jne fail
    mov al, [es:di + INFO_DRIVE]
    mov [drive], al
    push cs
    pop es
    jmp start

fail:                               ; DX = message
    mov ah, 9
    int 21h
    mov ax, 4C01h
    int 21h

print:                              ; the text at SI, which ends with 0
    lodsb
    test al, al
    jz .done
    mov dl, al
    mov ah, 2
    int 21h
    jmp print
.done:
    ret

print_name:                         ; at most NAME_SIZE characters at ES:DI
    mov cx, NAME_SIZE
.next:
    mov dl, [es:di]
    test dl, dl
    jz .done
    mov ah, 2
    int 21h
    inc di
    loop .next
.done:
    ret

new_line:
    mov si, end_of_line
    jmp print

; Asks the server: DL = function, CX = bytes at SI. Returns ES:DI -> CX bytes, or does not return.
ask:
    mov ax, NVX_ID << 8 | 1
    int 2Fh
    cld
    jc explain
    ret

explain:
    mov dx, msg_no_answer
    cmp al, 54
    je fail
    mov dx, msg_no_login
    jmp fail

; A line without echo of letters, but stars, in capitals to DI, at most 15
read_password:
    xor bx, bx
.next:
    mov ah, 8
    int 21h
    cmp al, 13
    je .done
    cmp al, 3
    je .stop
    cmp al, 8
    je .back
    cmp al, ' '
    jb .next
    cmp bx, NAME_SIZE - 1
    jae .next
    call capital
    mov [di + bx], al
    inc bx
    mov dl, '*'
.show:
    mov ah, 2
    int 21h
    jmp .next
.back:
    test bx, bx
    jz .next
    dec bx
    mov si, rub_out
    push bx
    call print
    pop bx
    jmp .next
.stop:
    mov ax, 4C01h
    int 21h
.done:
    mov byte [di + bx], 0
    jmp new_line

capital:
    cmp al, 'a'
    jb .done
    cmp al, 'z'
    ja .done
    sub al, 32
.done:
    ret

%macro make_key 1                   ; a secret at %1, twice, is a key
    mov si, %1
    mov di, key
    mov cx, 4
    rep movsw
    mov si, %1
    mov cx, 4
    rep movsw
%endmacro

; The cipher TEA: v = the eight bytes at BP, with [key]
sum     dd 0

half_round:                         ; the long at DI += f(the long at SI) with the key at BX
    mov ax, [si]
    mov dx, [si + 2]
    mov cx, 4
.left:
    shl ax, 1
    rcl dx, 1
    loop .left
    add ax, [bx]
    adc dx, [bx + 2]
    push dx
    push ax
    mov ax, [si]
    mov dx, [si + 2]
    mov cx, 5
.right:
    shr dx, 1
    rcr ax, 1
    loop .right
    add ax, [bx + 4]
    adc dx, [bx + 6]
    pop cx
    xor ax, cx
    pop cx
    xor dx, cx
    push dx
    push ax
    mov ax, [si]
    mov dx, [si + 2]
    add ax, [sum]
    adc dx, [sum + 2]
    pop cx
    xor ax, cx
    pop cx
    xor dx, cx
    add [di], ax
    adc [di + 2], dx
    ret

encode:
    mov word [sum], 0
    mov word [sum + 2], 0
    mov byte [rounds], 32
.next:
    add word [sum], 79B9h
    adc word [sum + 2], 9E37h
    mov di, bp
    lea si, [bp + 4]
    mov bx, key
    call half_round
    lea di, [bp + 4]
    mov si, bp
    mov bx, key + 8
    call half_round
    dec byte [rounds]
    jnz .next
    ret

mix:                                ; [secret] with the text at SI
    mov di, key
    mov cx, NAME_SIZE / 2
    xor ax, ax
    push di
    rep stosw
    pop di
    mov cx, NAME_SIZE - 1
.next:
    lodsb
    test al, al
    jz .ends
    call capital
    stosb
    loop .next
.ends:
    mov si, secret
    mov di, block
    mov cx, 4
    rep movsw
    mov bp, block
    call encode
    mov si, block
    mov di, secret
    mov cx, 4
.more:
    lodsw
    xor [di], ax
    inc di
    inc di
    loop .more
    ret

make_secret:                        ; [secret] from [password] and [name]
    mov di, secret
    xor ax, ax
    mov cx, 4
    rep stosw
    mov si, password
    call mix
    mov si, name
    jmp mix

end_of_line db 13, 10, 0
rub_out     db 8, ' ', 8, 0
msg_no_nvx  db 'Type NOVAK first: it starts the network and NVX', 13, 10, '$'
msg_no_answer db 'The server does not answer', 13, 10, '$'
msg_no_login db 'Not logged in. Type LOGIN', 13, 10, '$'
drive       db 0

start:
%ifdef TOOL_LOGIN
; LOGIN [server/][name]
    mov si, 81h
    mov di, name
    mov cx, NAME_SIZE - 1
.next:
    lodsb
    cmp al, 13
    je .named
    cmp al, ' '
    je .next
    cmp al, '/'
    je .server
    cmp al, '\'
    je .server
    call capital
    jcxz .next
    stosb
    dec cx
    jmp .next
.server:                            ; what came until now was the server
    push si
    mov byte [di], 0
    mov si, name
    mov di, wanted
    mov cx, NAME_SIZE / 2
    rep movsw
    pop si
    mov di, name
    mov cx, NAME_SIZE - 1
    jmp .next
.named:
    mov byte [di], 0
    mov ax, NVX_ID << 8 | 2
    int 2Fh
    cld
    mov dx, msg_no_server
    jcxz .fail
.look:
    cmp byte [wanted], 0
    je .this
    push cx
    push di
    add di, 6
    mov si, wanted
    mov cx, NAME_SIZE
.compare:
    lodsb
    cmp al, [es:di]
    jne .other
    inc di
    test al, al
    jz .same
    loop .compare
.same:
    pop di
    pop cx
    jmp short .this
.other:
    pop di
    pop cx
    add di, FOUND_SIZE
    loop .look
.fail:
    jmp fail
.this:                              ; DS:SI -> its address
    push es
    pop ds
    mov si, di
    mov ax, NVX_ID << 8 | 3
    int 2Fh
    push cs
    pop ds
    push cs
    pop es
    cld
    mov dl, HELLO
    xor cx, cx
    call ask
    lea si, [di + NAME_SIZE]        ; the riddle
    push ds
    push es
    pop ds
    push cs
    pop es
    push di
    mov di, riddle
    mov cx, 4
    rep movsw
    pop di
    push ds
    pop es
    pop ds
    mov si, msg_server
    call print
    call print_name
    call new_line
    push cs
    pop es
    cmp byte [name], 0
    jne .have_name
    mov si, msg_name
    call print
    mov dx, line
    mov ah, 0Ah
    int 21h
    call new_line
    mov si, line + 2
    mov di, name
    mov cl, [line + 1]
    xor ch, ch
    jcxz .end
.copy:
    lodsb
    call capital
    stosb
    loop .copy
    mov byte [di], 0
.have_name:
    mov byte [password], 0          ; many have none
    call try
    jnc .in
    mov si, msg_password
    call print
    mov di, password
    call read_password
    call try
    mov dx, msg_wrong
    jc .fail
.in:
    mov [home], di
    mov [home + 2], es
    push cs
    pop es
    mov si, msg_welcome
    call print
    mov si, name
    call print
    mov si, msg_home
    call print
    mov di, path                    ; and go there on the network drive
    mov al, [drive]
    mov ah, ':'
    stosw
    push ds
    lds si, [home]
.next_letter:
    lodsb
    stosb
    test al, al
    jnz .next_letter
    pop ds
    mov si, path
    call print
    call new_line
    mov dx, path
    mov ah, 3Bh
    int 21h
.end:
    mov ax, 4C00h
    int 21h

try:                                ; carry when name and password are wrong. Else ES:DI -> home
    call make_secret
    make_key secret
    mov si, riddle
    mov di, answer
    mov cx, 4
    rep movsw
    mov bp, answer
    call encode
    mov si, name
    mov di, request
    mov cx, NAME_SIZE / 2
    rep movsw
    mov si, answer
    mov cx, 4
    rep movsw
    mov al, [password]              ; without one it is only a try
    stosb
    mov si, request
    cmp byte [password], 0
    je .empty
    mov byte [request + NAME_SIZE + 8], 1
.empty:
    mov cx, NAME_SIZE + 9
    mov ax, NVX_ID << 8 | 1
    mov dl, LOGIN
    int 2Fh
    cld
    jnc .good
    cmp al, 5
    jne explain
    stc
.good:
    ret

msg_no_server db 'No server answers. SLIST shows those that do', 13, 10, '$'
msg_server  db 'Server ', 0
msg_name    db 'Your name: ', 0
msg_password db 'Password: ', 0
msg_wrong   db 'Wrong name or password', 13, 10, '$'
msg_welcome db 'Welcome, ', 0
msg_home    db '. Your directory is ', 0
wanted      times NAME_SIZE db 0
line        db NAME_SIZE, 0
            times NAME_SIZE db 0
%endif

%ifdef TOOL_LOGOUT
    mov dl, LOGOUT
    xor cx, cx
    call ask
    mov dx, msg_bye
    mov ah, 9
    int 21h
    mov ax, 4C00h
    int 21h
msg_bye     db 'Logged out', 13, 10, '$'
%endif

%ifdef TOOL_WHOAMI
    mov dl, WHO
    xor cx, cx
    call ask
    cmp byte [es:di], 0
    jne .in
    mov dx, msg_no_login
    jmp fail
.in:
    push di
    call print_name
    mov si, msg_at
    call print
    pop di
    add di, NAME_SIZE
    call print_name
    call new_line
    mov ax, 4C00h
    int 21h
msg_at      db ' at server ', 0
%endif

%ifdef TOOL_USERLIST
    mov dl, USERLIST
    xor cx, cx
    call ask
    mov ax, cx
    mov cl, 4
    shr ax, cl
    mov cx, ax
.next:
    jcxz .done
    push cx
    push di
    call print_name
    call new_line
    pop di
    pop cx
    add di, NAME_SIZE
    dec cx
    jmp .next
.done:
    mov ax, 4C00h
    int 21h
%endif

%ifdef TOOL_SLIST
    mov ax, NVX_ID << 8 | 2
    int 2Fh
    cld
    mov dx, msg_none
    jcxz .fail
.next:
    push cx
    push di
    add di, 6
    call print_name
    call new_line
    pop di
    pop cx
    add di, FOUND_SIZE
    loop .next
    mov ax, 4C00h
    int 21h
.fail:
    jmp fail
msg_none    db 'No server answers. Is it switched on, and are both ends of the cable closed?', 13, 10, '$'
%endif

%ifdef TOOL_SETPASS
    mov dl, WHO                     ; the name belongs to the secret
    xor cx, cx
    call ask
    mov dx, msg_no_login
    cmp byte [es:di], 0
    jne .in
    jmp fail
.in:
    push ds
    push es
    pop ds
    push cs
    pop es
    mov si, di
    mov di, name
    mov cx, NAME_SIZE / 2
    rep movsw
    pop ds
    mov dl, RIDDLE
    xor cx, cx
    call ask
    push ds
    push es
    pop ds
    push cs
    pop es
    mov si, di
    mov di, riddle
    mov cx, 4
    rep movsw
    pop ds
    mov si, msg_old
    call print
    mov di, password
    call read_password
    call make_secret
    make_key secret
    mov si, key
    mov di, old_key
    mov cx, 8
    rep movsw
    mov si, riddle
    mov di, answer
    mov cx, 4
    rep movsw
    mov bp, answer
    call encode
    mov si, msg_new
    call print
    mov di, password
    call read_password
    mov si, password
    mov di, first
    mov cx, NAME_SIZE / 2
    rep movsw
    mov si, msg_again
    call print
    mov di, password
    call read_password
    mov si, password
    mov di, first
.compare:
    lodsb
    scasb
    mov dx, msg_differ
    jne .fail
    test al, al
    jnz .compare
    call make_secret
    mov si, old_key
    mov di, key
    mov cx, 8
    rep movsw
    mov bp, secret
    call encode
    mov si, secret
    mov di, answer + 8
    mov cx, 4
    rep movsw
    mov si, answer
    mov cx, 16
    mov ax, NVX_ID << 8 | 1
    mov dl, PASSWORD
    int 2Fh
    mov dx, msg_wrong
    jc .fail
    mov dx, msg_set
    mov ah, 9
    int 21h
    mov ax, 4C00h
    int 21h
.fail:
    jmp fail
msg_old     db 'Old password: ', 0
msg_new     db 'New password: ', 0
msg_again   db 'Once more: ', 0
msg_differ  db 'These were not the same', 13, 10, '$'
msg_wrong   db 'The old password was wrong', 13, 10, '$'
msg_set     db 'Your password is changed', 13, 10, '$'
%endif

name        times NAME_SIZE db 0
password    times NAME_SIZE db 0
    section .bss
rounds      resb 1
key         resb 16
old_key     resb 16
secret      resb 8
block       resb 8
riddle      resb 8
answer      resb 16
request     resb NAME_SIZE + 9
first       resb NAME_SIZE
home        resd 1
path        resb 68
