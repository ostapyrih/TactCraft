; NVX.COM: makes the directories of a Novak NetWork server a drive of DOS. Usage: NVX [drive letter], normally F.
; DOS asks a network drive for whole files over INT 2Fh, AH = 11h; NVX asks the server over the packet driver.
; What goes over the cable is described in src/main/novak/service.c.
; Build with emulator/tools/build_dos.sh.
    cpu 8086
    org 100h
%include "nvx.inc"

PART        equ 1024
MOST_PARTS  equ 4
HEADER      equ 26
LARGEST     equ 1514
WAIT_TICKS  equ 9
TRIES       equ 14
ENTRY       equ 22                  ; of a directory, in answers

; In the data area of DOS
SDA_DTA     equ 0Ch
SDA_NAME    equ 9Eh
SDA_NAME_2  equ 11Eh
SDA_SEARCH  equ 19Eh
SDA_FOUND   equ 1B3h
SDA_ATTRIBUTES equ 24Dh
SDA_ACTION  equ 2DDh
SDA_NEW_ATTRIBUTES equ 2DFh
SDA_MODE    equ 2E1h

; In the table entry of an open file
F_COUNT     equ 0
F_MODE      equ 2
F_ATTRIBUTES equ 4
F_FLAGS     equ 5
F_HANDLE    equ 0Bh
F_TIME      equ 0Dh
F_DATE      equ 0Fh
F_SIZE      equ 11h
F_AT        equ 15h
F_NAME      equ 20h

    jmp install

info:
drive_letter    db 'F'
server          times 6 db 0
server_name     times NAME_SIZE db 0
capture         db 0
own_lpt1        dw 0

PRINT_ROOM      equ 256
old_17          dd 0
old_16          dd 0
print_count     dw 0                ; characters that wait here
print_open      db 0                ; the server has a part of this job
print_time      dw 0                ; of the last one

old_2f          dd 0
sda             dd 0
our_cds         dd 0
packet_handle   dw 0
busy            db 0
r_ax            dw 0
r_bx            dw 0
r_cx            dw 0
r_dx            dw 0
r_si            dw 0
r_di            dw 0
r_bp            dw 0
r_ds            dw 0
r_es            dw 0
r_ss            dw 0
r_sp            dw 0
r_word          dw 0                ; what DOS pushed before the call
drive_number    db 5
session         dw 0

waiting         db 0                ; 0 for nothing, 1 for an answer, 2 for servers
got             db 0
reading         db 0
mask_got        dw 0
wanted          dw 0                ; most bytes of a read
received        dw 0                ; what there is in all
user            dd 0                ; where they go
sender          dw send_one
size            dw 0
patience        dw WAIT_TICKS       ; ticks until it asks again. More when the network is a COM port
most_tries      db TRIES
most_parts      dw MOST_PARTS
burst           dw MOST_PARTS       ; parts that go at once. Fewer after a loss, and more again when all is well
calm            db 0

write_from      dd 0                ; of a burst of writes
write_total     dw 0
write_at        dd 0
write_handle    dw 0

; One part of a file: what was read ahead, or small writes that wait for more
buffer_handle   dw 0                ; 0 for nothing
buffer_dirty    db 0
buffer_at       dd 0
buffer_size     dw 0
buffer_time     dw 0

; Entries of a directory that came together
list_id         dw 0
list_from       dw 0
list_count      db 0
list_end        db 0

handlers:
    dw 0
    dw remove_directory, 0, make_directory, 0, change_directory, close, commit, read        ; 1-8
    dw write, 0, 0, space, 0, set_attributes, get_attributes, 0                             ; 9-10h
    dw rename, 0, delete, 0, 0, open, create, create                                        ; 11h-18h
    dw 0, 0, find_first, find_next, 0, 0, 0, 0                                              ; 19h-20h
    dw seek_end, 0, 0, 0, 0, 0, 0, 0                                                        ; 21h-28h
    dw 0, 0, 0, 0, 0, extended_open                                                         ; 29h-2Eh
LAST_HANDLER equ 2Eh
; How to see whose request it is: 1 by an open file, 2 by a name, 3 by the table entry of the drive, 4 by a search
kinds       db 0, 2, 0, 2, 0, 2, 1, 1, 1, 1, 0, 0, 3, 0, 2, 2, 0, 2, 0, 2, 0, 0, 2, 2, 2, 0, 0, 2, 4, 0, 0, 0, 0
            db 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 2

; ---- Printing ----

; Characters for LPT1 are collected. They go to the server when the buffer is full, when the program waits for a key
; and when it ends. The server closes a job that gets nothing for some seconds.
int_17:
    cmp byte [cs:capture], 0
    je .chain
    test dx, dx
    jnz .chain
    cmp byte [cs:busy], 0
    jne .chain
    test ah, ah
    jz .character
    mov ah, 90h                     ; ready
    iret
.chain:
    jmp far [cs:old_17]
.character:
    push bx
    push ds
    push cs
    pop ds
    mov bx, [print_count]
    mov [print_buffer + bx], al
    inc word [print_count]
    push ax
    push es
    mov ax, 40h
    mov es, ax
    mov ax, [es:6Ch]
    mov [print_time], ax
    pop es
    pop ax
    cmp bx, PRINT_ROOM - 1
    pop ds
    pop bx
    jae .full
    mov ah, 90h
    iret
.full:
    call enter
    call send_print
    mov byte [r_ax + 1], 90h
    jnc .sent
    mov byte [r_ax + 1], 9          ; an error
.sent:
    mov byte [busy], 0
    call restore
    iret

int_16:
    cmp word [cs:print_count], 0
    je .chain
    cmp byte [cs:busy], 0
    jne .chain
    test ah, 0EEh
    jnz .chain
    test ah, 1
    jz .now
    push ax
    push ds
    mov ax, 40h
    mov ds, ax
    mov ax, [6Ch]
    sub ax, [cs:print_time]
    cmp ax, 9
    pop ds
    pop ax
    jb .chain
.now:
    call enter
    call send_print
    mov byte [busy], 0
    call restore
.chain:
    jmp far [cs:old_16]

send_print:                         ; carry when it did not work
    mov cx, [print_count]
    jcxz .done
    mov word [print_count], 0
    mov si, print_buffer
    mov di, out_data
    push cx
    rep movsb
    pop cx
    mov al, PRINT
    call request
    jc .return
    mov byte [print_open], 1
.done:
    clc
.return:
    ret

end_print:
    call send_print
    cmp byte [print_open], 0
    je .done
    mov byte [print_open], 0
    xor cx, cx
    mov al, PRINT_END
    call request
.done:
    ret

; ---- INT 2Fh ----

int_2f:
    cmp ah, 11h
    je .redirector
    cmp ah, NVX_ID
    je .own
.chain:
    jmp far [cs:old_2f]
.redirector:
    test al, al
    je .there
    cmp al, LAST_HANDLER
    ja .chain
    cmp byte [cs:busy], 0
    jne .chain
    push bx
    push ds
    push cs
    pop ds
    cmp al, 1Dh                     ; a program ends, or all files are to be written
    je .write_out
    cmp al, 20h
    je .write_out
    cmp al, 22h
    je .write_out
    call is_ours
.checked:
    pop ds
    pop bx
    jne .chain
    call enter
    mov al, [r_ax]
    cbw
    mov bx, ax
    shl bx, 1
    call [handlers + bx]
    jmp leave
.write_out:
    cmp byte [buffer_dirty], 0
    jne .dirty
    cmp word [print_count], 0
    jne .dirty
    cmp byte [print_open], 0
    je .not_dirty
.dirty:
    pop ds
    pop bx
    call enter
    call flush
    call end_print
    mov byte [busy], 0
    call restore
    jmp .chain
.not_dirty:
    pop ds
    pop bx
    jmp .chain
.there:
    mov al, 0FFh
    iret
.own:
    test al, al
    jne .service
    mov ax, 0FFh
    mov bx, 'NV'
    push cs
    pop es
    mov di, info
    iret
.service:
    call enter
    mov al, [r_ax]
    call own_service
    jmp leave

; Saves the registers and takes a stack of our own. Only near calls right after the interrupt may use it.
enter:
    mov [cs:r_ds], ds
    push cs
    pop ds
    mov [r_ax], ax
    mov [r_bx], bx
    mov [r_cx], cx
    mov [r_dx], dx
    mov [r_si], si
    mov [r_di], di
    mov [r_bp], bp
    mov [r_es], es
    mov byte [busy], 1
    pop bx                          ; where to go on
    mov bp, sp
    mov ax, [bp + 6]
    mov [r_word], ax
    mov [r_ss], ss
    mov [r_sp], sp
    mov ax, cs
    cli
    mov ss, ax
    mov sp, stack_end
    sti
    cld
    mov es, ax
    jmp bx

restore:                            ; the registers and the stack
    pop bx
    cli
    mov ss, [r_ss]
    mov sp, [r_sp]
    sti
    push bx
    mov ax, [r_ax]
    mov bx, [r_bx]
    mov cx, [r_cx]
    mov dx, [r_dx]
    mov si, [r_si]
    mov di, [r_di]
    mov bp, [r_bp]
    mov es, [r_es]
    mov ds, [r_ds]
    ret

leave:                              ; carry: AX is an error, else the answer is in r_...
    jnc .good
    mov [cs:r_ax], ax
    mov byte [cs:busy], 0
    call restore
    push bp
    mov bp, sp
    or byte [bp + 6], 1
    pop bp
    iret
.good:
    mov byte [cs:busy], 0
    call restore
    push bp
    mov bp, sp
    and byte [bp + 6], 0FEh
    pop bp
    iret

is_ours:                            ; AL = function, ES:DI from DOS, DS = CS. Returns zero when it is. Keeps all but BX
    push ax
    mov bl, al
    xor bh, bh
    mov al, [kinds + bx]
    dec al
    js .no
    je .file
    dec al
    je .name
    dec al
    je .drive
    push es
    les bx, [sda]
    mov al, [es:bx + SDA_SEARCH]
    pop es
    mov ah, [drive_number]
    or ah, 0C0h
    cmp al, ah
    jmp short .done
.file:
    mov ax, [es:di + F_FLAGS]
    test ah, 80h
    jz .no
    and al, 3Fh
    cmp al, [drive_number]
    jmp short .done
.name:
    push es
    les bx, [sda]
    mov ax, [es:bx + SDA_NAME]
    pop es
    cmp ah, ':'
    jne .done
    cmp al, [drive_letter]
    jmp short .done
.drive:
    cmp di, [our_cds]
    jne .done
    mov ax, es
    cmp ax, [our_cds + 2]
    jmp short .done
.no:
    or al, 1
.done:
    pop ax
    ret

own_service:                        ; AL = 1 to 4
    dec al
    je .request
    dec al
    je .find
    dec al
    je .choose
    call end_print
    mov al, [r_dx]
    mov [capture], al
    clc
    ret
.choose:
    mov word [print_count], 0
    mov byte [print_open], 0
    mov ds, [r_ds]
    mov di, server
    mov cx, 3
    rep movsw
    push cs
    pop ds
    mov word [session], 0
    mov word [buffer_handle], 0
    mov byte [buffer_dirty], 0
    mov word [list_id], 0
    clc
    ret
.find:
    mov di, found
    mov [r_di], di
    mov [r_es], cs
    mov cx, FOUND_MOST * FOUND_SIZE
    xor al, al
    rep stosb
    mov byte [found_count], 0
    mov ax, 0FFFFh
    mov di, out_frame
    stosw
    stosw
    stosw
    mov byte [out_frame + 17], 1
    mov byte [got], 0
    mov byte [waiting], 2
    mov word [size], 60
    call send
    mov cx, [patience]
    add cx, 3
    call pause
    mov byte [waiting], 0
    mov byte [out_frame + 17], 3
    mov al, [found_count]
    xor ah, ah
    mov [r_cx], ax
    ret
.request:
    call flush
    mov cx, [r_cx]
    mov si, [r_si]
    push cx
    mov ds, [r_ds]
    mov di, out_data
    rep movsb
    push cs
    pop ds
    pop cx
    mov al, [r_dx]
    call request
    jc .error
    cmp byte [r_dx], HELLO
    jne .answer
    mov ax, [in_frame + 18]
    mov [session], ax
    push cx
    mov si, in_data
    mov di, server_name
    mov cx, NAME_SIZE / 2
    rep movsw
    pop cx
.answer:
    mov [r_cx], cx
    mov word [r_di], in_data
    mov [r_es], cs
    clc
.error:
    ret

; ---- Frames ----

pause:                              ; CX = ticks
    push es
    mov ax, 40h
    mov es, ax
    mov bx, [es:6Ch]
.next:
    hlt
    mov ax, [es:6Ch]
    sub ax, bx
    cmp ax, cx
    jb .next
    pop es
    ret

send:                               ; [size] bytes from out_frame
    push es
    push bp
    mov si, out_frame
    mov cx, [size]
    mov ah, 4
packet_1:
    int 60h
    push cs
    pop ds
    sti
    cld
    pop bp
    pop es
    ret

send_one:
    jmp send

; Asks the server. AL = function, CX = bytes at out_data. Returns CX = bytes at in_data, or carry and AX = DOS error.
request:
    mov word [sender], send_one
request_parts:
    mov [out_frame + 21], al
    inc byte [out_frame + 20]
    mov [out_frame + 24], cx
    add cx, HEADER
    cmp cx, 60
    jae .long_enough
    mov cx, 60
.long_enough:
    mov [size], cx
    mov ax, [session]
    mov [out_frame + 18], ax
    mov si, server
    mov di, out_frame
    movsw
    movsw
    movsw
    mov byte [got], 0
    mov byte [waiting], 1
    mov al, [cs:most_tries]
    mov [tries], al
.again:
    call [sender]
    push es
    mov ax, 40h
    mov es, ax
    mov bx, [es:6Ch]
.wait:
    cli
    cmp byte [got], 0
    jne .answered
    sti
    hlt
    mov ax, [es:6Ch]
    sub ax, bx
    cmp ax, [patience]
    jb .wait
    pop es
    cmp word [burst], 1
    je .slow_already
    cmp byte [reading], 0           ; only with much data can the cards be too slow
    jne .slower
    cmp word [sender], send_one
    je .slow_already
.slower:
    shr word [burst], 1
    mov byte [calm], 0
.slow_already:
    dec byte [tries]
    jnz .again
    mov byte [waiting], 0
    mov ax, 54                      ; the network does not answer
    stc
    ret
.answered:
    sti
    pop es
    mov byte [waiting], 0
    mov al, [in_frame + 21]
    xor ah, ah
    mov cx, [in_frame + 24]
    cmp al, NO_LOGIN
    jne .status
    mov al, 5
.status:
    test ax, ax
    jz .good
    stc
    ret
.good:
    inc byte [calm]
    cmp byte [calm], 64
    jb .calm
    mov byte [calm], 0
    push cx
    mov cx, [burst]
    cmp cx, [most_parts]
    pop cx
    jae .calm
    shl word [burst], 1
.calm:
    clc
    ret

; The packet driver calls this twice: with AX = 0 it wants room for CX bytes at ES:DI, with AX = 1 they are there.
receiver:
    test ax, ax
    jnz .arrived
    cmp byte [cs:waiting], 0
    je .no_room
    cmp byte [cs:got], 0
    jne .no_room
    cmp cx, LARGEST
    ja .no_room
    push cs
    pop es
    mov di, in_frame
    retf
.no_room:
    xor di, di
    mov es, di
    retf
.arrived:
    push ax
    push bx
    push cx
    push dx
    push si
    push di
    push ds
    push es
    pushf
    cld
    push cs
    pop ds
    push cs
    pop es
    cmp word [in_frame + 14], 'NV'
    jne .done
    cmp byte [in_frame + 16], 1
    jne .done
    mov al, [in_frame + 17]
    cmp byte [waiting], 2
    je .server
    cmp al, 4
    jne .done
    mov al, [in_frame + 20]
    cmp al, [out_frame + 20]
    jne .done
    mov si, in_frame + 6
    mov di, server
    mov cx, 3
    repe cmpsw
    jne .done
    cmp byte [reading], 0
    je .whole
    cmp byte [in_frame + 21], 0
    jne .whole
    mov dx, [in_data]               ; all there is
    cmp dx, [wanted]
    ja .done
    mov ax, [in_data + 2]           ; where this belongs
    mov cx, [in_frame + 24]
    sub cx, 4
    jb .done
    mov bx, ax
    add bx, cx
    cmp bx, dx
    ja .done
    mov si, in_data + 4
    les di, [user]
    add di, ax
    shr cx, 1
    rep movsw
    adc cx, cx
    rep movsb
    mov [received], dx
    mov cl, ah
    shr cl, 1
    shr cl, 1
    mov ax, 1
    shl ax, cl
    or [mask_got], ax
    add dx, PART - 1                ; all parts: 2 to the power of their number, less 1
    mov cl, 10
    shr dx, cl
    mov cl, dl
    mov ax, 1
    shl ax, cl
    dec ax
    mov bx, [mask_got]
    and bx, ax
    cmp bx, ax
    jne .done
.whole:
    mov byte [got], 1
    jmp short .done
.server:
    cmp al, 2
    jne .done
    mov al, [found_count]
    cmp al, FOUND_MOST
    jae .done
    mov ah, FOUND_SIZE
    mul ah
    mov di, found
    add di, ax
    mov si, in_frame + 6
    mov cx, 3
    rep movsw
    mov si, in_frame + 18
    mov cx, NAME_SIZE / 2
    rep movsw
    inc byte [found_count]
.done:
    popf
    pop es
    pop ds
    pop di
    pop si
    pop dx
    pop cx
    pop bx
    pop ax
    retf

; ---- Reading ----

; Reads CX bytes, at most MOST_PARTS * PART, from DX:AX of file BX to [user]. Returns CX = how many there were.
read_parts:
    mov [out_data], bx
    mov [out_data + 2], ax
    mov [out_data + 4], dx
    mov [out_data + 6], cx
    mov [wanted], cx
    mov word [mask_got], 0
    mov byte [reading], 1
    mov cx, 8
    mov al, READ
    call request
    mov byte [reading], 0
    mov cx, [received]
    ret

get_file:                           ; ES:BX = table entry of the open file
    mov bx, [r_di]
    mov es, [r_es]
    ret

advance:                            ; the position of file ES:BX goes on by AX
    add [es:bx + F_AT], ax
    adc word [es:bx + F_AT + 2], 0
    ret

; Finds the position of file ES:BX in the buffer. Returns SI = place, CX = bytes from there, or carry.
in_buffer:
    mov ax, [es:bx + F_HANDLE]
    cmp ax, [buffer_handle]
    jne .no
    push es
    mov ax, 40h
    mov es, ax
    mov ax, [es:6Ch]
    pop es
    sub ax, [buffer_time]           ; others may have changed the file meanwhile
    cmp ax, 18
    ja .no
    mov ax, [es:bx + F_AT]
    mov dx, [es:bx + F_AT + 2]
    sub ax, [buffer_at]
    sbb dx, [buffer_at + 2]
    jnz .no
    mov cx, [buffer_size]
    sub cx, ax
    jbe .no
    mov si, buffer
    add si, ax
    clc
    ret
.no:
    stc
    ret

read:
    call flush
    jc .return
    mov word [done], 0
.next:
    call get_file
    mov cx, [r_cx]
    sub cx, [done]
    jz .all
    call in_buffer
    jc .not_there
    mov dx, [r_cx]
    sub dx, [done]
    cmp cx, dx
    jbe .copy
    mov cx, dx
.copy:
    call destination
    push cx
    push es
    push bx
    les di, [user]
    rep movsb
    pop bx
    pop es
    pop ax
    call advance
    add [done], ax
    jmp .next
.not_there:
    mov cx, [r_cx]
    sub cx, [done]
    cmp cx, PART
    jb .little
    mov ax, [burst]                 ; much goes straight to its place
    push cx
    mov cl, 10
    shl ax, cl
    pop cx
    cmp cx, ax
    jbe .ask
    mov cx, ax
.ask:
    call destination
    mov [asked], cx
    call read_at_position
    jc .failed
    call get_file
    mov ax, cx
    call advance
    add [done], ax
    cmp ax, [asked]
    je .next
.all:
    mov ax, [done]
    mov [r_cx], ax
    clc
.return:
    ret
.little:
    mov word [user], buffer
    mov [user + 2], cs
    mov word [buffer_handle], 0
    mov cx, PART
    call read_at_position
    jc .failed
    jcxz .all
    mov [buffer_size], cx
    call get_file
    mov ax, [es:bx + F_AT]
    mov [buffer_at], ax
    mov ax, [es:bx + F_AT + 2]
    mov [buffer_at + 2], ax
    mov ax, [es:bx + F_HANDLE]
    mov [buffer_handle], ax
    mov ax, 40h
    mov es, ax
    mov ax, [es:6Ch]
    mov [buffer_time], ax
    jmp .next
.failed:
    cmp word [done], 0
    jne .all
    stc
    ret

destination:                        ; [user] = where the next byte of a read goes, or that of a write comes from
    push es
    push bx
    push ax
    les bx, [sda]
    les ax, [es:bx + SDA_DTA]
    add ax, [done]
    mov [user], ax
    mov [user + 2], es
    pop ax
    pop bx
    pop es
    ret

read_at_position:                   ; CX bytes of file ES:BX
    mov ax, [es:bx + F_AT]
    mov dx, [es:bx + F_AT + 2]
    mov bx, [es:bx + F_HANDLE]
    push cs
    pop es
    jmp read_parts

; ---- Writing ----

; Sends [write_total] bytes from [write_from] in parts. The server answers when it has them all.
send_parts:
    xor dx, dx                      ; where the part is in the whole
.next:
    mov ax, [write_handle]
    mov [out_data], ax
    mov ax, [write_at]
    mov [out_data + 2], ax
    mov ax, [write_at + 2]
    mov [out_data + 4], ax
    mov ax, [write_total]
    mov [out_data + 6], ax
    mov [out_data + 8], dx
    sub ax, dx
    cmp ax, PART
    jbe .last
    mov ax, PART
.last:
    mov cx, ax
    add ax, 10
    mov [out_frame + 24], ax
    add ax, HEADER
    cmp ax, 60
    jae .long_enough
    mov ax, 60
.long_enough:
    mov [size], ax
    mov di, out_data + 10
    push ds
    lds si, [write_from]
    add si, dx
    add dx, cx
    shr cx, 1
    rep movsw
    adc cx, cx
    rep movsb
    pop ds
    push dx
    call send
    pop dx
    cmp dx, [write_total]
    jb .next
    ret

write_parts:                        ; returns AX = bytes written
    mov word [sender], send_parts
    mov cx, 10
    mov al, WRITE
    call request_parts
    jc .error
    mov ax, [in_data]
.error:
    ret

flush:                              ; writes what waits in the buffer
    cmp byte [buffer_dirty], 0
    je .good
    mov byte [buffer_dirty], 0
    mov ax, [buffer_handle]
    mov [write_handle], ax
    mov word [buffer_handle], 0
    mov ax, [buffer_at]
    mov [write_at], ax
    mov ax, [buffer_at + 2]
    mov [write_at + 2], ax
    mov ax, [buffer_size]
    mov [write_total], ax
    mov word [write_from], buffer
    mov [write_from + 2], cs
    call write_parts
    jc .error
    cmp ax, [buffer_size]
    je .good
    mov ax, 39                      ; the disk is full
    stc
    ret
.good:
    clc
.error:
    ret

grown:                              ; file ES:BX is at least as long as its position, and has new data
    and word [es:bx + F_FLAGS], ~4040h
    mov ax, [es:bx + F_AT]
    mov dx, [es:bx + F_AT + 2]
    cmp dx, [es:bx + F_SIZE + 2]
    jb .done
    ja .longer
    cmp ax, [es:bx + F_SIZE]
    jbe .done
.longer:
    mov [es:bx + F_SIZE], ax
    mov [es:bx + F_SIZE + 2], dx
.done:
    ret

write:
    cmp word [r_cx], 0
    je cut
    cmp word [r_cx], PART / 2
    jae .much
    call get_file                   ; little: waits for more
    cmp byte [buffer_dirty], 0
    je .new
    mov ax, [es:bx + F_HANDLE]
    cmp ax, [buffer_handle]
    jne .new
    mov ax, [buffer_at]
    mov dx, [buffer_at + 2]
    add ax, [buffer_size]
    adc dx, 0
    cmp ax, [es:bx + F_AT]
    jne .new
    cmp dx, [es:bx + F_AT + 2]
    jne .new
    mov ax, [buffer_size]
    add ax, [r_cx]
    cmp ax, PART
    jbe .append
.new:
    push cs
    pop es
    call flush
    jc .return
    call get_file
    mov ax, [es:bx + F_HANDLE]
    mov [buffer_handle], ax
    mov ax, [es:bx + F_AT]
    mov [buffer_at], ax
    mov ax, [es:bx + F_AT + 2]
    mov [buffer_at + 2], ax
    mov word [buffer_size], 0
    mov byte [buffer_dirty], 1
.append:
    mov word [done], 0
    call destination
    mov cx, [r_cx]
    mov di, buffer
    add di, [buffer_size]
    add [buffer_size], cx
    push es
    push cs
    pop es
    push ds
    lds si, [user]
    rep movsb
    pop ds
    pop es
    mov ax, [r_cx]
    call advance
    call grown
    clc
.return:
    ret
.much:
    call flush
    jc .return
    mov word [buffer_handle], 0
    mov word [done], 0
.next:
    call get_file
    mov cx, [r_cx]
    sub cx, [done]
    jz .all
    mov ax, [burst]
    push cx
    mov cl, 10
    shl ax, cl
    pop cx
    cmp cx, ax
    jbe .some
    mov cx, ax
.some:
    mov [write_total], cx
    call destination
    mov ax, [user]
    mov [write_from], ax
    mov ax, [user + 2]
    mov [write_from + 2], ax
    mov ax, [es:bx + F_HANDLE]
    mov [write_handle], ax
    mov ax, [es:bx + F_AT]
    mov [write_at], ax
    mov ax, [es:bx + F_AT + 2]
    mov [write_at + 2], ax
    push cs
    pop es
    call write_parts
    jc .failed
    call get_file
    call advance
    add [done], ax
    push ax
    call grown
    pop ax
    cmp ax, [write_total]
    je .next
.all:
    mov ax, [done]
    mov [r_cx], ax
    clc
    ret
.failed:
    cmp word [done], 0
    jne .all
    stc
    ret

cut:                                ; to write nothing means that the file ends here
    call flush
    jc .return
    mov word [buffer_handle], 0
    call get_file
    mov ax, [es:bx + F_HANDLE]
    mov [out_data], ax
    mov ax, [es:bx + F_AT]
    mov [out_data + 2], ax
    mov ax, [es:bx + F_AT + 2]
    mov [out_data + 4], ax
    push cs
    pop es
    mov cx, 6
    mov al, RESIZE
    call request
    jc .return
    call get_file
    and word [es:bx + F_FLAGS], ~4040h
    mov ax, [es:bx + F_AT]
    mov [es:bx + F_SIZE], ax
    mov ax, [es:bx + F_AT + 2]
    mov [es:bx + F_SIZE + 2], ax
    clc
.return:
    ret

; ---- Opening and closing ----

commit:
    call flush
    jc .return
    call get_file
    mov ax, [es:bx + F_HANDLE]
    mov [out_data], ax
    push cs
    pop es
    mov cx, 2
    mov al, SAVE
    call request
.return:
    ret

close:
    call get_file
    cmp word [es:bx + F_COUNT], 0
    je .last
    dec word [es:bx + F_COUNT]
    clc
    jnz .return
.last:
    push cs
    pop es
    call flush
    pushf
    push ax
    call get_file
    mov ax, [es:bx + F_HANDLE]
    mov [out_data], ax
    cmp ax, [buffer_handle]
    jne .keep
    mov word [buffer_handle], 0
.keep:
    mov ax, [es:bx + F_FLAGS]
    mov cl, 6
    shr ah, cl
    and ax, 0100h                   ; a program has set the time
    mov [out_data + 2], ah
    mov ax, [es:bx + F_TIME]
    mov [out_data + 4], ax
    mov ax, [es:bx + F_DATE]
    mov [out_data + 6], ax
    push cs
    pop es
    mov cx, 8
    mov al, CLOSE
    call request
    pop cx
    pop dx
    jc .return
    test dl, 1                      ; the carry of the flush
    jz .return
    mov ax, cx
    stc
.return:
    ret

seek_end:                           ; CX:DX from the end; the answer is DX:AX
    call get_file
    mov ax, [r_dx]
    mov dx, [r_cx]
    add ax, [es:bx + F_SIZE]
    adc dx, [es:bx + F_SIZE + 2]
    mov [r_ax], ax
    mov [r_dx], dx
    clc
    ret

; Puts the name at SDA + SI, without the drive, to DI. Returns DI behind it.
put_name:
    push ds
    lds ax, [sda]
    add si, ax
    add si, 2
.next:
    lodsb
    stosb
    test al, al
    jnz .next
    pop ds
    ret

open:
    mov al, 1
    mov ah, [r_word]
    xor dl, dl
    jmp short open_with
create:
    mov ax, 0212h                   ; replace the old file or make a new one
    cmp byte [r_word + 1], 0
    je .replace
    mov al, 10h
.replace:
    mov dl, [r_word]
    jmp short open_with
extended_open:
    push es
    les bx, [sda]
    mov al, [es:bx + SDA_ACTION]
    mov ah, [es:bx + SDA_MODE]
    mov dl, [es:bx + SDA_NEW_ATTRIBUTES]
    pop es
open_with:                          ; AL = action, AH = mode, DL = attributes
    mov [out_data], ax
    mov [open_mode], ah
    mov [out_data + 2], dl
    call flush_quietly
    mov di, out_data + 4
    mov si, SDA_NAME
    call put_name
    mov cx, di
    sub cx, out_data
    mov al, OPEN
    call request
    jc .return
    call get_file
    mov al, [open_mode]
    mov [es:bx + F_MODE], al
    and byte [es:bx + F_MODE + 1], 80h
    mov ax, [in_data]
    mov [es:bx + F_HANDLE], ax
    mov al, [in_data + 2]
    mov [es:bx + F_ATTRIBUTES], al
    mov al, [drive_number]
    or al, 40h                      ; nothing written yet
    mov ah, 80h
    mov [es:bx + F_FLAGS], ax
    xor ax, ax
    mov [es:bx + 7], ax
    mov [es:bx + 9], ax
    mov [es:bx + F_AT], ax
    mov [es:bx + F_AT + 2], ax
    mov [es:bx + 19h], ax
    mov si, in_data + 4
    lea di, [bx + F_TIME]
    mov cx, 4
    rep movsw                       ; time, date and size
    push cs
    pop es
    mov si, SDA_NAME
    call name_to_pattern
    call get_file
    mov si, pattern
    lea di, [bx + F_NAME]
    mov cx, 11
    rep movsb
    cmp byte [r_ax], 2Eh            ; only this one says what it did
    jne .opened
    mov al, [in_data + 3]
    cbw
    mov [r_cx], ax
.opened:
    clc
.return:
    ret

flush_quietly:                      ; an error of another file is told when that is closed
    cmp byte [buffer_dirty], 0
    je .done
    push word [out_data]
    push word [out_data + 2]
    call flush
    pop word [out_data + 2]
    pop word [out_data]
.done:
    ret

; Makes [pattern], eleven characters, from the last part of the name at SDA + SI
name_to_pattern:
    push ds
    push es
    push cs
    pop es
    mov di, pattern
    mov al, ' '
    mov cx, 11
    rep stosb
    lds ax, [sda]
    add si, ax
    mov bx, si
.next:
    lodsb
    cmp al, '\'
    jne .not_there
    mov bx, si
.not_there:
    test al, al
    jnz .next
    mov si, bx
    mov di, pattern
    mov cx, 8
.character:
    lodsb
    test al, al
    jz .done
    cmp al, '.'
    je .ending
    cmp al, '*'
    je .any
    jcxz .character
    stosb
    dec cx
    jmp .character
.any:
    mov al, '?'
    rep stosb
    jmp .character
.ending:
    mov di, pattern + 8
    mov cx, 3
    jmp .character
.done:
    pop es
    pop ds
    ret

; ---- Names ----

with_name:                          ; asks for function AL with the name of DOS
    push ax
    call flush_quietly
    mov di, out_data
    mov si, SDA_NAME
    call put_name
    mov cx, di
    sub cx, out_data
    pop ax
    jmp request

make_directory:
    mov al, MAKE_DIRECTORY
    jmp with_name
remove_directory:
    mov al, REMOVE_DIRECTORY
    jmp with_name
delete:
    mov al, DELETE
    jmp with_name

change_directory:
    mov al, GET_ATTRIBUTES
    call with_name
    jc .error
    test byte [in_data], 10h
    jnz .return
.error:
    mov ax, 3
    stc
.return:
    ret

get_attributes:
    mov al, GET_ATTRIBUTES
    call with_name
    jc .return
    mov ax, [in_data]
    mov [r_ax], ax
    mov ax, [in_data + 2]
    mov [r_cx], ax
    mov ax, [in_data + 4]
    mov [r_dx], ax
    mov ax, [in_data + 6]
    mov [r_di], ax
    mov ax, [in_data + 8]
    mov [r_bx], ax
    clc
.return:
    ret

set_attributes:
    call flush_quietly
    mov di, out_data
    mov ax, [r_word]
    stosw
    mov si, SDA_NAME
    call put_name
    mov cx, di
    sub cx, out_data
    mov al, SET_ATTRIBUTES
    jmp request

rename:
    call flush_quietly
    mov di, out_data
    mov si, SDA_NAME
    call put_name
    mov si, SDA_NAME_2
    call put_name
    mov cx, di
    sub cx, out_data
    mov al, RENAME
    jmp request

space:                              ; ES:DI -> table entry of the drive, which begins with the directory
    call flush_quietly
    mov si, [r_di]
    add si, 2
    mov di, out_data
    mov ds, [r_es]
.next:
    lodsb
    stosb
    test al, al
    jnz .next
    push cs
    pop ds
    mov cx, di
    sub cx, out_data
    mov al, SPACE
    call request
    jc .return
    mov al, [in_data]
    xor ah, ah                      ; FreeDOS takes a media byte here for part of the number
    mov [r_ax], ax
    mov ax, [in_data + 2]
    mov [r_bx], ax
    mov ax, [in_data + 4]
    mov [r_cx], ax
    mov ax, [in_data + 6]
    mov [r_dx], ax
    clc
.return:
    ret

; ---- Directories ----

find_first:
    call flush_quietly
    push es
    les bx, [sda]
    mov al, [es:bx + SDA_ATTRIBUTES]
    pop es
    xor ah, ah
    mov [out_data], ax
    mov di, out_data + 2
    mov si, SDA_NAME
    call put_name
    mov cx, di
    sub cx, out_data
    mov al, FIND_FIRST
    call request
    jc .return
    xor ax, ax
    call keep_list
    mov si, SDA_NAME
    call name_to_pattern
    les di, [sda]
    mov al, [es:di + SDA_ATTRIBUTES]
    mov bx, di
    add di, SDA_SEARCH
    push ax
    mov al, [drive_number]
    or al, 0C0h
    stosb
    mov si, pattern
    mov cx, 11
    rep movsb
    pop ax
    stosb
    mov word [es:bx + SDA_SEARCH + 0Dh], 0
    mov ax, [list_id]
    mov [es:bx + SDA_SEARCH + 0Fh], ax
    mov si, list
    jmp give_entry
.return:
    ret

keep_list:                          ; AX = where it begins
    mov [list_from], ax
    mov si, in_data
    lodsw
    mov [list_id], ax
    lodsw
    mov [list_count], ax            ; and list_end
    mov cx, [in_frame + 24]
    sub cx, 4
    mov di, list
    rep movsb
    ret

find_next:
    les bx, [sda]
    mov dx, [es:bx + SDA_SEARCH + 0Dh]
    mov ax, [es:bx + SDA_SEARCH + 0Fh]
    cmp ax, [list_id]
    jne .ask
    mov si, list
    mov cl, [list_count]
    xor ch, ch
    mov ax, [list_from]
.look:
    jcxz .behind
    cmp ax, dx
    je give_entry
    mov ax, [si + ENTRY - 2]
    add si, ENTRY
    dec cx
    jmp .look
.behind:
    cmp ax, dx
    jne .ask
    cmp byte [list_end], 0
    je .ask
    mov ax, 18
    stc
    ret
.ask:
    push dx
    mov ax, [es:bx + SDA_SEARCH + 0Fh]
    push cs
    pop es
    push ax
    call flush_quietly
    pop ax
    mov [out_data], ax
    pop dx
    push dx
    mov [out_data + 2], dx
    mov cx, 4
    mov al, FIND_NEXT
    call request
    pop dx
    jc .none
    mov ax, dx
    call keep_list
    mov si, list
    jmp short give_entry
.none:
    cmp ax, 54
    je .error
    mov ax, 18
.error:
    stc
    ret

give_entry:                         ; SI -> the entry
    les bx, [sda]
    mov ax, [si + ENTRY - 2]
    mov [es:bx + SDA_SEARCH + 0Dh], ax
    lea di, [bx + SDA_FOUND]
    mov cx, 6
    rep movsw                       ; name and attributes
    xor ax, ax
    mov cx, 5
    rep stosw
    movsw                           ; time
    movsw                           ; date
    stosw
    movsw                           ; size
    movsw
    clc
    ret

out_frame:
    times 12 db 0
    db 88h, 0B5h, 'NV', 1, 3
    times HEADER - 18 db 0
out_data equ out_frame + HEADER

FOUND_MOST  equ 8
    absolute out_data
            resb PART + 16
tries       resb 1
open_mode   resb 1
done        resw 1
asked       resw 1
found_count resb 1
pattern     resb 11
found       resb FOUND_MOST * FOUND_SIZE
in_frame    resb LARGEST + 2
in_data     equ in_frame + HEADER
buffer      resb PART
list        resb PART
print_buffer resb PRINT_ROOM
            resb 700
stack_end:

    section .text
; ---- Everything from here on is only for the start ----

install:
    mov ax, NVX_ID << 8
    push es
    int 2Fh
    pop es
    mov dx, msg_there
    cmp al, 0FFh
    jne .new
    cmp bx, 'NV'
    je .say
.new:
    mov ah, 30h
    int 21h
    mov dx, msg_dos
    cmp al, 4
    jae .good_dos
.say:
    mov ah, 9
    int 21h
    mov ax, 4C01h
    int 21h
.good_dos:
    mov si, 81h                     ; a letter?
.space:
    lodsb
    cmp al, ' '
    je .space
    cmp al, 13
    je .letter
    and al, 0DFh
    cmp al, 'C'
    jb .letter
    cmp al, 'Z'
    ja .letter
    mov [drive_letter], al
    mov byte [letter_given], 1
    sub al, 'A'
    mov [drive_number], al
.letter:
    mov al, [drive_letter]
    mov [msg_no_letter_1], al
    mov [msg_no_letter_2], al
    mov [msg_used_letter], al
    mov [msg_done_letter], al

    mov ah, 52h                     ; the drives of DOS
    push es
    int 21h
    mov dx, msg_no_letter
    mov al, [drive_number]
    cmp al, [es:bx + 21h]
    jae .say_far
    les bx, [es:bx + 16h]
    mov ah, 58h
    mul ah
    add bx, ax
    mov [our_cds], bx
    mov [our_cds + 2], es
    mov dx, msg_used
    cmp word [es:bx + 43h], 0
    je .free
    cmp byte [letter_given], 0
    jne .say_far
    pop es                          ; DRVLINK has F: on a palmtop. The next one, then
    inc byte [drive_letter]
    inc byte [drive_number]
    jmp .letter
.say_far:
    pop es
    jmp .say
.free:
    pop es

    mov al, 60h                     ; the packet driver
.look:
    push ax
    mov ah, 35h
    int 21h
    lea di, [bx + 3]
    mov si, signature
    mov cx, 8
    repe cmpsb
    pop ax
    je .found
    inc al
    cmp al, 80h
    jbe .look
    push cs
    pop es
    mov dx, msg_no_driver
    jmp .say
.found:
    push ax
    inc di                          ; NETCOM says so, and how long an answer may take
    mov si, name_netcom
    mov cx, 7
    repe cmpsb
    jne .card
    mov ax, [es:di]
    mov [patience], ax
    mov byte [most_tries], 5
    mov word [most_parts], 1
    mov word [burst], 1
.card:
    pop ax
    push cs
    pop es
    mov [packet_1 + 1], al
    mov [packet_2 + 1], al
    mov [packet_3 + 1], al
    mov ax, 0201h                   ; frames of our type
    mov bx, 0FFFFh
    xor dl, dl
    mov si, type
    mov cx, 2
    mov di, receiver
packet_2:
    int 60h
    push cs
    pop ds
    push cs
    pop es
    mov dx, msg_no_driver
    jnc .open
    jmp install.say
.open:
    mov [packet_handle], ax
    mov bx, ax
    mov ah, 6                       ; our address
    mov di, out_frame + 6
    mov cx, 6
packet_3:
    int 60h
    push cs
    pop ds
    push cs
    pop es

    mov ax, 5D06h                   ; the data area of DOS
    push ds
    int 21h
    mov [cs:sda], si
    mov [cs:sda + 2], ds
    pop ds
    mov ax, 352Fh
    int 21h
    mov [old_2f], bx
    mov [old_2f + 2], es
    mov dx, int_2f
    mov ax, 252Fh
    int 21h
    mov ax, 3517h
    int 21h
    mov [old_17], bx
    mov [old_17 + 2], es
    mov dx, int_17
    mov ax, 2517h
    int 21h
    mov ax, 3516h
    int 21h
    mov [old_16], bx
    mov [old_16 + 2], es
    mov dx, int_16
    mov ax, 2516h
    int 21h
    les di, [our_cds]
    push di
    mov al, [drive_letter]
    mov ah, ':'
    stosw
    mov ax, '\'
    stosw
    pop di
    mov word [es:di + 43h], 0C000h  ; a network drive
    xor ax, ax
    mov [es:di + 45h], ax
    mov [es:di + 47h], ax
    dec ax
    mov [es:di + 49h], ax
    mov [es:di + 4Bh], ax
    mov word [es:di + 4Fh], 2
    mov es, [2Ch]                   ; the environment is of no use
    mov ah, 49h
    int 21h
    mov dx, msg_done
    mov ah, 9
    int 21h
    mov dx, (stack_end - $$ + 100h + 15) / 16
    mov ax, 3100h
    int 21h

signature       db 'PKT DRVR'
type            db 88h, 0B5h
letter_given    db 0
name_netcom     db 'NETCOM', 0
msg_there       db 'NVX is running already', 13, 10, '$'
msg_dos         db 'NVX needs DOS 4 or newer', 13, 10, '$'
msg_no_driver   db 'Start the network card first, for example with NET 5', 13, 10, '$'
msg_no_letter   db 'DOS has no letter '
msg_no_letter_1 db 'F: to spare. Add the line LASTDRIVE='
msg_no_letter_2 db 'F to C:\FDCONFIG.SYS and restart', 13, 10, '$'
msg_used        db 'There is a drive '
msg_used_letter db 'F: already. Give NVX another letter, for example NVX G', 13, 10, '$'
msg_done        db 'Novak NetWork, drive '
msg_done_letter db 'F:. Now type LOGIN', 13, 10, '$'
