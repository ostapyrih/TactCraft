; What PBX and MSC have in common: a line where commands are typed while messages appear above it, words,
; a log file. The program needs a routine "command" that does what is in SI, and variables as at the end of
; PBX.ASM and MSC.ASM. Include it between code and data.

%ifdef WINDOW
%include "cmdwin.inc"
%else
typed:                      ; AL = character
    mov di, [length]
    cmp al, 8
    je .back
    cmp al, 13
    je .enter
    cmp al, ' '
    jb .done
    cmp di, 40
    jae .done
    mov [line+di], al
    inc word [length]
    jmp put
.back:
    test di, di
    jz .done
    dec word [length]
    call put
    mov al, ' '
    call put
    mov al, 8
    jmp put
.enter:
    mov byte [line+di], 0
    mov word [length], 0
    call newline
    mov si, line
    mov byte [talks], 1
    call command
    mov byte [talks], 0
    jmp prompt
.done:
    ret
%endif

say:                        ; prints SI, except while settings are read
    cmp byte [talks], 0
    jne print
    ret
print:
    lodsb
    test al, al
    jz .done
    call put
    jmp print
.done:
    ret

; ---- Words ----

word_:                      ; the next word at SI, in capitals, in token. Carry if there is none
    push ax
    push cx
    push di
.space:
    lodsb
    cmp al, ' '
    je .space
    cmp al, 9
    je .space
    mov di, token
    mov cx, 11
.letter:
    cmp al, ' '
    jbe .end
    cmp al, 'a'
    jb .capital
    cmp al, 'z'
    ja .capital
    sub al, 32
.capital:
    jcxz .skip
    stosb
    dec cx
.skip:
    lodsb
    jmp .letter
.end:
    dec si                  ; the zero at the end stays
    mov byte [di], 0
    cmp byte [token], 0
    pop di
    pop cx
    pop ax
    jne .some
    stc
    ret
.some:
    clc
    ret

same:                       ; ZF if token is the string at DI
    push ax
    push si
    mov si, token
.compare:
    lodsb
    cmp al, [di]
    jne .done
    inc di
    test al, al
    jnz .compare
.done:
    pop si
    pop ax
    ret

; ---- Files ----

m_write:                    ; the message as a line of the file
    push si
    MSG {13, 10}
    pop si
    call m_close
    push bx
    push cx
    push dx
    mov dx, message
    mov cx, [m_end]
    sub cx, dx
    mov bx, [file]
    mov ah, 40h
    int 21h
    jc .bad
    cmp ax, cx
    je .good
.bad:
    mov byte [failed], 1
.good:
    pop dx
    pop cx
    pop bx
    mov word [m_end], message
    ret

log:                        ; adds the message to the log and keeps it
    push ax
    push bx
    push cx
    push dx
    mov ax, 3D01h
    mov dx, log_path
    int 21h
    jnc .open
    mov ah, 3Ch
    xor cx, cx
    mov dx, log_path
    int 21h
    jnc .open
    cmp byte [no_log], 0    ; say it once
    jne .done
    mov byte [no_log], 1
    call m_show
    mov si, msg_no_log
    call m_string
    jmp .done
.open:
    mov bx, ax
    mov [file], ax
    mov ax, 4202h           ; to the end
    xor cx, cx
    xor dx, dx
    int 21h
    mov dx, [m_end]
    call m_write
    mov [m_end], dx
    mov ah, 3Eh
    int 21h
.done:
    pop dx
    pop cx
    pop bx
    pop ax
    ret

; ---- A message is put together first and shown as a whole ----

m_string:                   ; adds SI
    push ax
    push si
    push di
    mov di, [m_end]
.char:
    lodsb
    test al, al
    jz .done
    stosb
    jmp .char
.done:
    mov [m_end], di
    pop di
    pop si
    pop ax
    ret

m_two:                      ; adds AL as two digits
    push ax
    push di
    aam
    add ax, '00'
    xchg al, ah
    mov di, [m_end]
    stosw
    mov [m_end], di
    pop di
    pop ax
    ret

m_time:                     ; adds month, day and time
    push ax
    push cx
    push dx
    mov ah, 2Ah
    int 21h
    mov al, dh
    call m_two
    MSG '-'
    mov al, dl
    call m_two
    MSG ' '
    mov ah, 2Ch
    int 21h
    mov al, ch
    call m_two
    MSG ':'
    mov al, cl
    call m_two
    MSG '  '
    pop dx
    pop cx
    pop ax
    ret

m_char:                     ; adds AL
    push di
    mov di, [m_end]
    stosb
    mov [m_end], di
    pop di
    ret

m_duration:                 ; adds the time that went by after BX, a double word of the BIOS clock, and clears it
    push ax
    push bx
    push cx
    push dx
    xor ah, ah
    int 1Ah
    sub dx, [bx]
    sbb cx, [bx+2]
    jnc .same_day
    add dx, 00B0h           ; 1800B0h ticks in a day
    adc cx, 0018h
.same_day:
    mov word [bx], 0
    mov word [bx+2], 0
    mov ax, dx
    mov dx, cx
    mov bx, 1092            ; ticks in a minute
    div bx
    push dx
    MSG '  '
    cmp ax, 99
    jbe .minutes
    mov ax, 99
.minutes:
    call m_two
    MSG ':'
    pop ax
    mov bx, 10
    mul bx
    mov bx, 183
    div bx
    call m_two
    pop dx
    pop cx
    pop bx
    pop ax
    ret

m_close:
    push di
    mov di, [m_end]
    mov byte [di], 0
    pop di
    ret

%ifdef WINDOW
m_show:                     ; prints the message
    push ax
    push si
    call m_close
    mov si, message
    call print
    call newline
    mov word [m_end], message
    pop si
    pop ax
    ret
%else
m_show:                     ; prints the message above the command that is being typed
    push ax
    push cx
    push si
    call m_close
    mov al, 13
    call put
    mov cx, [length]
    add cx, 2
.clear:
    mov al, ' '
    call put
    loop .clear
    mov al, 13
    call put
    mov si, message
    call print
    call newline
    mov word [m_end], message
    call prompt
    pop si
    pop cx
    pop ax
    ret

prompt:
    push ax
    push si
    push di
    mov al, '>'
    call put
    mov al, ' '
    call put
    mov di, [length]
    mov byte [line+di], 0
    mov si, line
    call print
    pop di
    pop si
    pop ax
    ret

%endif

newline:
    mov al, 13
    call put
    mov al, 10
put:                        ; AL = character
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

disk_error:                 ; DOS puts the old handler back when we end
    mov al, 3               ; fail
    iret

ticks:                      ; AX = low word of the BIOS clock
    push cx
    push dx
    xor ah, ah
    int 1Ah
    mov ax, dx
    pop dx
    pop cx
    ret
