; WORKGRP: Vikna for Workgroups. Shows the other computers of the network that run it, talks with them and copies
; files from their directory C:\SHARE. Whoever has C:\SHARE lets the others read what is in it, nothing else.
; The network has to run: it uses the packet driver that NET starts. Build with emulator/tools/build_dos.sh.
;
; What it sends are UDP packets to and from port 1988, so GATE carries them over the radio, too. Behind the UDP header:
;     'VW1', kind, name of the sender (16, zeros behind it), number of the packet (2), and then for the kind
;     H   "I am here", to everybody every four seconds
;     B   goodbye, to everybody
;     M   text up to a zero. To one computer it is answered with A
;     L   number of the first file wanted (2). Answer E: how many follow (2), for each name (13) and size (4)
;     R   file name (13), offset (4). Answer F: 0 or 1 when that failed, length (2), up to BLOCK bytes.
;         Fewer bytes are the end of the file.
; Answers have the number of the question. Questions without an answer are repeated.

cpu 8086
org 100h
%define WINDOW
%include "vikna.inc"
%include "pane.inc"

UDP_PORT    equ 1988
MAC         equ 6
IP          equ 14
UDP         equ 34
WORD_       equ 42          ; 'VW1'
KIND        equ 45
NAME        equ 46
NUMBER_     equ 62
DATA        equ 64
NAME_SIZE   equ 16
BLOCK       equ 512
LONGEST     equ DATA+3+BLOCK+4
SLOTS       equ 8           ; a power of two
SLOT_SIZE   equ LONGEST+4
GROUP       equ 12          ; computers at once
FILES       equ 48
PER_PACKET  equ 24
ENTRY       equ 17          ; of a file: name and size
TRIES       equ 6
ICON_GROUP  equ 21
FIELD_ROW   equ 12
CLICK_ONE   equ 401h        ; and the next ones: a computer
CLICK_FILE  equ 501h

struc PEER_
.mac        resb MAC
.heard      resw 1
.name       resb NAME_SIZE
.last       resw 1          ; number of its last message
.used       resb 1
            resb 5
endstruc                    ; 32 bytes

%macro packet_driver 0
    pushf
    cli
    call far [driver]
    push cs                 ; drivers do not keep these
    pop ds
    push cs
    pop es
%endmacro

start:
    mov di, bss_start
    mov cx, bss_end
    sub cx, di
    xor al, al
    rep stosb
    mov al, FIELD_ROW+1
    call pane_open
    mov byte [chosen], 0FFh
    call find_driver
    mov dx, msg_no_driver
    jc .fail
    mov dx, disk_error      ; DOS must not stop everything to ask about a disk
    mov ax, 2524h
    int 21h
    mov dx, dta
    mov ah, 1Ah
    int 21h
    call own_number
    call clock
    mov [sequence], ax
    mov si, config_name
    mov di, config_path
    call find_settings
    call load_name
    mov dx, text_share      ; it may be there already
    mov ah, 39h
    int 21h

    mov ax, 0201h           ; receive IP
    mov bx, 0FFFFh
    xor dl, dl
    mov cx, 2
    mov si, type_ip
    mov di, receiver
    packet_driver
    mov dx, msg_busy
    jnc .open
.fail:
    jmp pane_fail
.open:
    mov [handle], ax
    mov bx, ax
    mov ah, 6               ; the address of the card
    mov cx, MAC
    mov di, own_mac
    packet_driver
    mov si, msg_hello
    call pane_say
    call hello

main:
    call poll
    LOOK
    jz main
    mov byte [pane_new], 1
    mov ax, [pane_key]
    cmp ah, CLICK_ONE/256
    jne .key
    test al, al
    jz .key
    dec ax
    mov [chosen], al
    cmp byte [pane_times], 2
    jb main
    call files
    jmp main
.key:
    test al, al
    jz .special
    mov di, [length]
    cmp al, 13
    je .enter
    cmp al, 27
    je .escape
    cmp al, 8
    je .back
    cmp al, ' '
    jb main
    cmp di, 58
    jae main
    mov [line+di], al
    inc word [length]
    jmp main
.back:
    test di, di
    jz main
    dec word [length]
    jmp main
.escape:
    test di, di
    jz .quit
    mov word [length], 0
    jmp main
.quit:
    jmp quit
.enter:
    test di, di
    jnz .send
    cmp byte [chosen], 0FFh
    je .main
    call files
.main:
    jmp main
.send:
    mov byte [line+di], 0
    mov word [length], 0
    call say
    jmp main
.special:
    cmp ah, 3Bh
    je .help
    cmp ah, 3Ch
    je .files
    cmp ah, 3Dh
    je .all
    cmp ah, 3Eh
    je .name
    mov dl, 1
    cmp ah, 4Dh
    je .move
    mov dl, -1
    cmp ah, 4Bh
    je .move
    mov dl, 6
    cmp ah, 50h
    je .move
    mov dl, -6
    cmp ah, 48h
    jne .main
.move:
    call move
    jmp main
.help:
    mov si, msg_help
    call pane_say
    jmp main
.all:
    mov byte [chosen], 0FFh
    jmp main
.files:
    cmp byte [chosen], 0FFh
    jne .show
    mov si, msg_choose
    call vk_message
    jmp main
.show:
    call files
    jmp main
.name:
    call new_name
    jmp main

quit:
    mov al, 'B'
    call begin
    call everybody
    call post
    mov bx, [handle]
    mov ah, 3
    packet_driver
    mov ax, 4C00h
    int 21h

move:                       ; DL places on, to the next computer that is there
    mov al, [chosen]
    cmp al, 0FFh
    jne .from
    xor al, al
    jmp .test
.from:
    add al, dl
.test:
    cmp al, GROUP
    jae .no
    call peer
    cmp byte [bx+PEER_.used], 0
    jne .there
    mov dh, 1               ; then one by one
    test dl, dl
    jns .step
    mov dh, -1
.step:
    add al, dh
    mov dl, dh
    cmp al, GROUP
    jae .no
    call peer
    cmp byte [bx+PEER_.used], 0
    je .step
.there:
    mov [chosen], al
.no:
    ret

peer:                       ; BX = computer AL
    push ax
    push cx
    xor ah, ah
    mov cl, 5
    shl ax, cl
    add ax, peers
    mov bx, ax
    pop cx
    pop ax
    ret

; ---- The window ----

draw:
    mov di, words
    mov si, text_title
    call vk_add
    mov si, name
    call vk_add
    mov si, words
    call pane_frame
    mov di, buttons
    mov dx, 1*256+2
    call pane_buttons
    xor al, al
    mov cx, GROUP
    mov dx, 3*256+2
.computer:
    call peer
    cmp byte [bx+PEER_.used], 0
    je .next
    push ax
    push cx
    push dx
    push ax
    xor cl, cl
    cmp al, [chosen]
    jne .plain
    inc cl
.plain:
    push cx
    push dx
    add dl, 3
    mov al, ICON_GROUP
    call vk_icon
    pop dx
    add dh, 3
    pop cx
    mov al, cl              ; paper or ink
    lea si, [bx+PEER_.name]
    mov di, words
    mov cx, 12
.letter:
    lodsb
    stosb
    test al, al
    loopnz .letter
    mov byte [di], 0
    mov al, [chosen]
    pop cx                  ; its number
    cmp al, cl
    mov al, VK_PAPER
    jne .print
    mov al, VK_INK
.print:
    mov si, words
    push cx
    call vk_print
    pop cx
    pop dx
    push dx
    xor ch, ch
    add cx, CLICK_ONE
    mov bx, 4*256+12
    call vk_zone
    pop dx
    pop cx
    pop ax
.next:
    inc ax
    add dl, 13
    cmp dl, 79
    jb .same_row
    mov dl, 2
    add dh, 4
.same_row:
    loop .computer
    cmp byte [count], 0
    jne .field
    mov dx, 5*256+4
    mov si, text_nobody
    mov al, VK_PAPER
    call vk_print
.field:
    mov dx, FIELD_ROW*256+2
    mov si, text_to
    mov al, VK_PAPER
    call vk_print
    mov si, text_all
    cmp byte [chosen], 0FFh
    je .to
    mov al, [chosen]
    call peer
    lea si, [bx+PEER_.name]
    mov al, VK_PAPER
.to:
    call vk_print
    mov si, text_colon
    call vk_print
    mov bl, 78
    sub bl, dl
    mov bh, 1
    push bx
    mov cx, VK_INK*256+' '
    call vk_fill
    pop bx
    xor bh, bh              ; the end of a long line
    dec bx
    mov di, [length]
    mov word [line+di], 0DBh
    mov si, line
    sub di, bx
    jbe .fits
    add si, di
.fits:
    mov al, VK_INK
    call vk_print
    jmp pane_draw

pane_say:                   ; SI
    push ax
    push si
.next:
    lodsb
    test al, al
    jz .done
    cmp al, 10
    jne .put
    mov al, 13
    call pane_put
    mov al, 10
.put:
    call pane_put
    jmp .next
.done:
    pop si
    pop ax
    ret

say_name:                   ; the name of the computer BX
    push si
    lea si, [bx+PEER_.name]
    call pane_say
    pop si
    ret

; ---- Packets that we send ----

begin:                      ; AL = kind. DI = where its data go, with the next number
    inc word [sequence]
    mov bx, [sequence]
begin_answer:               ; BX = number
    push ax
    mov di, output+MAC
    mov si, own_mac
    mov cx, 3
    rep movsw
    mov si, header
    mov cx, DATA-12-2-NAME_SIZE-1
    rep movsb
    pop ax
    stosb
    mov si, name
    mov cx, NAME_SIZE/2
    rep movsw
    mov ax, bx
    stosw
    mov ax, [own_ip]
    mov [output+IP+14], ax
    ret

everybody:                  ; is to get this packet
    push di
    mov di, output
    mov ax, 0FFFFh
    stosw
    stosw
    stosw
    pop di
    ret

to_peer:                    ; BX
    push si
    push di
    mov di, output
    lea si, [bx+PEER_.mac]
    movsw
    movsw
    movsw
    pop di
    pop si
    ret

post:                       ; the packet in `output` up to DI
    mov ax, di
    sub ax, output+IP
    xchg al, ah
    mov [output+IP+2], ax
    xchg al, ah
    sub ax, UDP-IP
    xchg al, ah
    mov [output+UDP+4], ax
    mov word [output+IP+10], 0
    mov si, output+IP
    mov cx, 10
    xor bx, bx
.sum:
    lodsw
    add bx, ax
    adc bx, 0
    loop .sum
    not bx
    mov [output+IP+10], bx
    mov cx, di
    mov si, output
    sub cx, si
    mov [sent_size], cx
send_again:                 ; what is in `output`
    mov cx, [sent_size]
    mov si, output
    mov ah, 4
    packet_driver
    cld
    ret

hello:
    call clock
    mov [hello_at], ax
    mov al, 'H'
    call begin
    call everybody
    jmp post

ask_peer:                   ; sends the question in `output` up to DI until its answer is there: SI = data, CX = size.
    call post               ; Carry when there is none. Meanwhile we go on answering the others.
    mov cx, [sent_size]
    mov [question_size], cx
    mov si, output
    mov di, question
    rep movsb
    mov ax, [question+NUMBER_]
    mov [waiting], ax
    mov byte [answered], 0
    mov byte [tries], TRIES
.again:
    call clock
    mov [asked_at], ax
.wait:
    call poll
    cmp byte [answered], 0
    jne .there
    call clock
    sub ax, [asked_at]
    cmp ax, 27
    jae .late
    hlt
    jmp .wait
.late:
    dec byte [tries]
    jz .none
    mov cx, [question_size]
    mov [sent_size], cx
    mov si, question
    mov di, output
    rep movsb
    call send_again
    jmp .again
.there:
    mov byte [answered], 0
    mov si, answer
    mov cx, [answer_size]
    clc
    ret
.none:
    mov word [waiting], 0
    stc
    ret

; ---- Packets that we get ----

receiver:                   ; called by the packet driver, also inside an interrupt
    test ax, ax
    jnz .stored
    cmp cx, LONGEST
    ja .refuse
    push ax
    push bx
    push dx
    mov bl, [cs:ring_in]
    mov al, bl
    inc al
    and al, SLOTS-1
    cmp al, [cs:ring_out]
    je .full
    xor bh, bh
    mov ax, SLOT_SIZE
    mul bx
    add ax, ring
    mov di, ax
    mov [cs:di], cx
    inc di
    inc di
    push cs
    pop es
    pop dx
    pop bx
    pop ax
    retf
.full:
    pop dx
    pop bx
    pop ax
.refuse:
    xor di, di
    mov es, di
    retf
.stored:
    push ax
    mov al, [cs:ring_in]
    inc al
    and al, SLOTS-1
    mov [cs:ring_in], al
    pop ax
    retf

poll:                       ; answers what has come, and does what is due
    mov bl, [ring_out]
    cmp bl, [ring_in]
    je .empty
    xor bh, bh
    mov ax, SLOT_SIZE
    mul bx
    add ax, ring
    mov si, ax
    lodsw
    mov [size], ax
    mov [packet], si
    call handle_packet
    mov al, [ring_out]
    inc al
    and al, SLOTS-1
    mov [ring_out], al
    jmp poll
.empty:
    call clock
    sub ax, [hello_at]
    cmp ax, 73              ; four seconds
    jb .done
    call hello
    mov cx, GROUP           ; and who has been silent for a while?
    xor al, al
.computer:
    call peer
    cmp byte [bx+PEER_.used], 0
    je .next
    push ax
    call clock
    sub ax, [bx+PEER_.heard]
    cmp ax, 18*40
    pop ax
    jb .next
    push ax
    call remove
    pop ax
.next:
    inc ax
    loop .computer
.done:
    ret

handle_packet:                   ; the frame at SI
    cmp word [size], DATA
    jb .no
    cmp word [si+12], 0008h ; IP
    jne .no
    cmp byte [si+IP], 45h
    jne .no
    cmp byte [si+IP+9], 17
    jne .no
    cmp word [si+UDP+2], ((UDP_PORT & 255) << 8) | (UDP_PORT >> 8)
    jne .no
    cmp word [si+WORD_], 'VW'
    jne .no
    cmp byte [si+WORD_+2], '1'
    jne .no
    mov ax, [si+UDP+4]      ; a short frame has something behind it
    xchg al, ah
    add ax, UDP
    cmp ax, [size]
    ja .no
    cmp ax, DATA
    jb .no
    mov [size], ax
    call known
    jc .no                  ; more than there is room for
    mov si, [packet]
    mov al, [si+KIND]
    cmp al, 'B'
    je remove
    cmp al, 'M'
    je got_text
    cmp al, 'L'
    je got_list
    cmp al, 'R'
    je got_read
    cmp al, 'A'
    je .answer
    cmp al, 'E'
    je .answer
    cmp al, 'F'
    je .answer
.no:
    ret
.answer:
    mov ax, [si+NUMBER_]
    cmp ax, [waiting]
    jne .no
    mov word [waiting], 0
    mov cx, [size]
    sub cx, DATA
    mov [answer_size], cx
    add si, DATA
    mov di, answer
    rep movsb
    mov byte [answered], 1
    ret

known:                      ; BX = the computer that sent the packet at SI. A new one is greeted. Carry without room
    xor dx, dx              ; a free place
    mov bx, peers
    mov cx, GROUP
.next:
    cmp byte [bx+PEER_.used], 0
    jne .compare
    test dx, dx
    jnz .other
    mov dx, bx
    jmp .other
.compare:
    mov ax, [si+MAC]
    cmp ax, [bx+PEER_.mac]
    jne .other
    mov ax, [si+MAC+2]
    cmp ax, [bx+PEER_.mac+2]
    jne .other
    mov ax, [si+MAC+4]
    cmp ax, [bx+PEER_.mac+4]
    je .found
.other:
    add bx, PEER__size
    loop .next
    cmp byte [si+KIND], 'B'
    stc
    je .done
    test dx, dx
    stc
    jz .done
    mov bx, dx
    mov byte [bx+PEER_.used], 1
    mov word [bx+PEER_.last], 0
    lea di, [bx+PEER_.mac]
    push si
    add si, MAC
    movsw
    movsw
    movsw
    pop si
    call .name
    inc byte [count]
    call say_name
    push si
    mov si, msg_came
    call pane_say
    pop si
    push bx                 ; so that it sees us soon, too
    call hello
    pop bx
    ret
.found:
    call .name
.done:
    ret
.name:
    push si
    call clock
    mov [bx+PEER_.heard], ax
    add si, NAME
    lea di, [bx+PEER_.name]
    mov cx, NAME_SIZE-1
.letter:
    lodsb
    test al, al
    jz .store
    cmp al, ' '
    jae .store
    mov al, '?'
.store:
    cmp al, [di]
    je .same
    mov [di], al
    mov byte [pane_new], 1
.same:
    inc di
    test al, al
    loopnz .letter
    mov byte [di], 0
    pop si
    clc
    ret

remove:                     ; the computer BX
    cmp byte [bx+PEER_.used], 0
    je .done
    mov byte [bx+PEER_.used], 0
    dec byte [count]
    call say_name
    mov si, msg_left
    call pane_say
    push bx
    mov al, [chosen]
    cmp al, 0FFh
    je .not_chosen
    mov dx, bx
    call peer
    cmp bx, dx
    jne .not_chosen
    mov byte [chosen], 0FFh
.not_chosen:
    pop bx
.done:
    ret

got_text:                   ; from the computer BX, at SI
    mov di, [size]
    add di, si
    mov byte [di], 0        ; there is room behind it
    mov ax, [si+NUMBER_]
    cmp ax, [bx+PEER_.last]
    je .again               ; our answer was lost
    mov [bx+PEER_.last], ax
    call say_name
    push si
    mov si, msg_to_all
    mov di, [packet]
    test byte [di], 1
    jnz .everybody
    mov si, text_colon
.everybody:
    call pane_say
    pop si
    push si
    add si, DATA
.letter:
    lodsb
    test al, al
    jz .end
    cmp al, ' '
    jb .letter
    call pane_put
    jmp .letter
.end:
    mov si, msg_line
    call pane_say
    pop si
    push bx
    mov ax, 0E07h           ; a beep
    xor bx, bx
    int 10h
    pop bx
.again:
    test byte [si], 1
    jnz .done
    mov al, 'A'
    call answer_begin
    jmp post
.done:
    ret

answer_begin:               ; AL = kind, BX = computer, SI = its packet
    push si
    push bx
    mov bx, [si+NUMBER_]
    call begin_answer
    pop bx
    call to_peer
    pop si
    ret

got_list:                   ; names and sizes of the files in C:\SHARE
    cmp word [size], DATA+2
    jb .done
    mov ax, [si+DATA]
    mov [skip], ax
    mov al, 'E'
    call answer_begin
    mov word [di], 0
    add di, 2
    mov dx, text_share_all
    mov cx, 1               ; no hidden ones and no directories
    mov ah, 4Eh
    int 21h
.next:
    jc .end
    cmp word [skip], 0
    je .take
    dec word [skip]
    jmp .more
.take:
    mov si, dta+1Eh
    mov cx, 13
    rep movsb
    mov si, dta+1Ah
    movsw
    movsw
    inc word [output+DATA]
    cmp word [output+DATA], PER_PACKET
    jae .end
.more:
    mov ah, 4Fh
    int 21h
    jmp .next
.end:
    jmp post
.done:
    ret

got_read:                   ; a piece of a file
    cmp word [size], DATA+17
    jb .done
    mov al, 'F'
    call answer_begin
    mov byte [di], 1
    mov word [di+1], 0
    add di, 3
    push di
    call share_file         ; only names without a path
    jc .send
    mov dx, words
    mov ax, 3D00h
    int 21h
    jc .send
    mov bx, ax
    mov dx, [si+DATA+13]
    mov cx, [si+DATA+15]
    mov ax, 4200h
    int 21h
    jc .close
    pop dx
    push dx
    mov cx, BLOCK
    mov ah, 3Fh
    int 21h
    jc .close
    mov byte [output+DATA], 0
    mov [output+DATA+1], ax
    pop di
    add di, ax
    push di
.close:
    mov ah, 3Eh
    int 21h
.send:
    pop di
    jmp post
.done:
    ret

share_file:                 ; `words` = path of the file whose name is in the packet SI. Carry when that is none
    push si
    push di
    mov di, words
    push si
    mov si, text_share
    call vk_add
    pop si
    mov al, '\'
    stosb
    add si, DATA
    call file_name
    pop di
    pop si
    ret

file_name:                  ; copies the name SI with its zero to DI. Carry when it has more in it than a name
    mov cx, 13
.letter:
    lodsb
    stosb
    test al, al
    jz .end
    cmp al, ' '
    jbe .bad
    cmp al, '\'
    je .bad
    cmp al, '/'
    je .bad
    cmp al, ':'
    je .bad
    loop .letter
.bad:
    stc
    ret
.end:
    cmp cx, 13
    je .bad                 ; empty
    clc
    ret

; ---- Talking ----

say:                        ; `line` to the chosen computer or to everybody
    mov si, name
    call pane_say
    mov si, text_colon
    cmp byte [chosen], 0FFh
    jne .one
    mov si, msg_to_all
.one:
    call pane_say
    mov si, line
    call pane_say
    mov si, msg_line
    call pane_say
    mov al, 'M'
    call begin
    mov si, line
    call vk_add
    inc di
    cmp byte [chosen], 0FFh
    jne .answered
    call everybody
    jmp post
.answered:
    mov al, [chosen]
    call peer
    call to_peer
    call pane_all           ; shows it already
    call ask_peer
    jnc .done
    mov si, msg_silent
    call pane_say
.done:
    ret

; ---- Files of another computer ----

files:                      ; of the chosen one
    mov word [file_count], 0
    mov word [top], 0
    mov byte [status], 0
.list:
    mov al, 'L'
    call begin
    mov ax, [file_count]
    stosw
    call chosen_peer
    jc .gone
    call ask_peer
    jc .silent
    lodsw
    cmp ax, PER_PACKET
    ja .listed
    test ax, ax
    jz .listed
    push ax
    mov bx, [file_count]
    add [file_count], ax
    mov dx, ENTRY
    mul dx
    mov cx, ax
    mov ax, bx
    mul dx
    mov di, ax
    add di, entries
    rep movsb
    pop ax
    cmp ax, PER_PACKET
    jb .listed
    cmp word [file_count], FILES
    jb .list
.listed:
    cmp word [file_count], 0
    jne .show
    mov si, msg_empty
    jmp .message
.silent:
    mov si, msg_no_answer
.message:
    call vk_message
.gone:
    mov byte [pane_new], 1
    ret
.show:
    call draw_files
    call poll
    mov cx, 1
    call vk_event
    jc .show
    mov byte [status], 0
    mov cx, [top]
    cmp ax, 27
    je .gone
    cmp ax, 13
    je .copy
    cmp ax, 148h
    je .up
    cmp ax, 150h
    je .down
    cmp ax, 14Bh
    je .left
    cmp ax, 14Dh
    je .right
    cmp ah, CLICK_FILE/256
    jne .show
    dec ax
    xor ah, ah
    mov [top], ax
    cmp bh, 2
    jb .show
.copy:
    call copy_file
    jmp .show
.up:
    dec cx
    jmp .move
.down:
    inc cx
    jmp .move
.left:
    sub cx, FILES/3
    jmp .move
.right:
    add cx, FILES/3
.move:
    cmp cx, [file_count]
    jae .show
    mov [top], cx
    jmp .show

chosen_peer:                ; is to get the packet. Carry when it has left
    mov al, [chosen]
    cmp al, GROUP
    cmc
    jc .done
    call peer
    jmp to_peer             ; which leaves the carry alone
.done:
    ret

file_entry:                 ; SI = entry CX
    push ax
    push dx
    mov ax, ENTRY
    mul cx
    add ax, entries
    mov si, ax
    pop dx
    pop ax
    ret

draw_files:
    call vk_desk
    mov di, words
    mov si, text_files_of
    call vk_add
    mov al, [chosen]
    cmp al, GROUP
    jae .no_name
    call peer
    lea si, [bx+PEER_.name]
    call vk_add
.no_name:
    mov si, words
    mov dx, 1*256+3
    mov bx, 22*256+75
    call vk_window
    mov dx, 3*256+5
    xor cx, cx
.file:
    call file_entry
    mov byte [si+12], 0     ; whatever the other one sent
    push dx
    push si
    mov al, VK_PAPER
    cmp cx, [top]
    jne .plain
    mov al, VK_INK
.plain:
    call vk_print
    pop si
    push cx
    mov cx, ax
    mov ax, [si+13]
    mov dx, [si+15]
    mov di, number
    call vk_number
    mov ax, cx
    pop cx
    pop dx
    push dx
    add dl, 13
    mov si, number
    mov al, VK_PAPER
    call vk_print
    pop dx
    push cx
    add cx, CLICK_FILE
    mov bx, 1*256+22
    call vk_zone
    pop cx
    inc dh
    cmp dh, 3+FILES/3
    jb .same_column
    mov dh, 3
    add dl, 24
.same_column:
    inc cx
    cmp cx, [file_count]
    jb .file
    mov dx, 19*256+5
    mov si, status
    mov al, VK_BLUE
    call vk_print
    mov dx, 21*256+5
    mov di, buttons_files
    jmp pane_buttons

copy_file:                  ; the entry [top] to a place of ours
    mov cx, [top]
    call file_entry
    mov [entry], si
    mov di, wanted
    call file_name
    jc .bad_name
    cmp byte [place], 0
    jne .offered
    mov ah, 19h             ; at first the current directory
    int 21h
    add al, 'A'
    mov [place], al
    mov word [place+1], ':\'
    mov si, words
    xor dl, dl
    mov ah, 47h
    int 21h
    mov di, place+3
    mov cx, 48
.current:
    lodsb
    stosb
    test al, al
    loopnz .current
    mov byte [di], 0
.offered:
    mov si, question_place
    mov di, place
    call vk_ask
    jc .done
    mov di, target
    mov si, place
    call vk_add
    cmp di, target
    je .folder
    mov al, [di-1]
    cmp al, '\'
    je .folder
    cmp al, ':'
    je .folder
    mov dx, target
    mov ax, 4300h
    int 21h
    jc .path                ; a new name
    test cl, 10h
    jz .path
    mov al, '\'
    stosb
.folder:
    mov si, wanted
    call vk_add
.path:
    mov dx, target
    mov ax, 4300h
    int 21h
    jc .new
    mov si, question_there
    call vk_confirm
    cmp al, 'Y'
    jne .done
.new:
    mov dx, target
    xor cx, cx
    mov ah, 3Ch
    int 21h
    jc .failed
    mov [file], ax
    xor ax, ax
    mov [offset], ax
    mov [offset+2], ax
.piece:
    mov di, status          ; how far?
    mov si, text_copying
    call vk_add
    mov si, wanted
    call vk_add
    mov si, text_space
    call vk_add
    mov ax, [offset]
    mov dx, [offset+2]
    call vk_number
    mov si, text_of
    call vk_add
    mov si, [entry]
    mov ax, [si+13]
    mov dx, [si+15]
    call vk_number
    call draw_files
    xor cx, cx
    call vk_event
    jc .go_on
    cmp ax, 27
    je .stopped
.go_on:
    mov al, 'R'
    call begin
    mov si, wanted
    mov cx, 13
    rep movsb
    mov ax, [offset]
    stosw
    mov ax, [offset+2]
    stosw
    call chosen_peer
    jc .lost
    call ask_peer
    jc .lost
    lodsb
    test al, al
    jnz .lost
    lodsw
    cmp ax, BLOCK
    ja .lost
    mov cx, ax
    mov dx, si
    mov bx, [file]
    mov ah, 40h
    jcxz .written           ; that would cut the file
    int 21h
    jc .full
    cmp ax, cx
    jne .full
.written:
    add [offset], cx
    adc word [offset+2], 0
    cmp cx, BLOCK
    je .piece
    mov bx, [file]
    mov ah, 3Eh
    int 21h
    jc .failed
    mov di, status
    mov si, text_copied
    call vk_add
    mov si, target
    jmp vk_add
.full:
    mov si, msg_full
    jmp .remove
.stopped:
    mov si, msg_stopped
    jmp .remove
.lost:
    mov si, msg_no_answer
.remove:                    ; half a file is no use
    push si
    mov bx, [file]
    mov ah, 3Eh
    int 21h
    mov dx, target
    mov ah, 41h
    int 21h
    pop si
    mov byte [status], 0
    jmp vk_message
.failed:
    mov si, msg_failed
    jmp vk_message
.bad_name:
    mov si, msg_bad_name
    jmp vk_message
.done:
    ret

; ---- Our name and number ----

load_name:
    mov dx, config_path
    mov ax, 3D00h
    int 21h
    jc .none
    mov bx, ax
    mov dx, name
    mov cx, NAME_SIZE-1
    mov ah, 3Fh
    int 21h
    mov ah, 3Eh
    int 21h
    call clean_name
    cmp byte [name], 0
    jne .done
.none:                      ; "Computer 5" until somebody changes it
    mov di, name
    mov si, text_computer
    call vk_add
    mov al, [own_ip+1]
    xor ah, ah
    xor dx, dx
    call vk_number
.done:
    ret

clean_name:                 ; zeros from the first strange character on
    mov si, name
    mov cx, NAME_SIZE
.next:
    cmp byte [si], ' '
    jae .good
    mov byte [si], 0
    mov byte [si+1], 0
.good:
    inc si
    loop .next
    mov byte [name+NAME_SIZE-1], 0
    ret

new_name:
    mov si, name
    mov di, words
    call vk_add
    mov si, question_name
    mov di, words
    call vk_ask
    jc .done
    cmp byte [words], ' '
    jbe .done
    mov byte [words+NAME_SIZE-1], 0
    mov si, words
    mov di, name
    mov cx, NAME_SIZE/2
    rep movsw
    call clean_name
    mov dx, config_path
    xor cx, cx
    mov ah, 3Ch
    int 21h
    jc .failed
    mov bx, ax
    mov di, name
    mov cx, NAME_SIZE
    xor al, al
    repne scasb
    lea cx, [di-1]
    mov dx, name
    sub cx, dx
    mov ah, 40h
    int 21h
    mov ah, 3Eh
    int 21h
    jmp hello
.failed:
    call hello
    mov si, msg_not_saved
    jmp vk_message
.done:
    ret

own_number:                 ; from IPADDR in the settings of the network, whose name is in MTCPCFG
    mov ax, 0A8C0h          ; 192.168.1.0 without them
    mov [own_ip-2], ax
    mov word [own_ip], 1
    push ds
    mov ds, [2Ch]
    xor si, si
.variable:
    cmp byte [si], 0
    je .no
    push si
    mov di, text_mtcp
    mov cx, 8
    repe cmpsb
    pop dx
    je .found
.skip:
    lodsb
    test al, al
    jnz .skip
    jmp .variable
.no:
    pop ds
    ret
.found:
    mov dx, si
    mov ax, 3D00h
    int 21h
    pop ds
    jc .done
    mov bx, ax
    mov dx, ring            ; nothing else is there yet
    mov cx, 1000
    mov ah, 3Fh
    int 21h
    mov cx, ax
    pushf
    mov ah, 3Eh
    int 21h
    popf
    jc .done
    mov si, ring
    add cx, si
    mov di, cx
    mov byte [di], 0
.line:
    cmp byte [si], 0
    je .done
    push si
    mov di, text_ipaddr
    mov cx, 7
    repe cmpsb
    pop dx
    je .address
.rest:
    lodsb
    test al, al
    jz .done
    cmp al, 10
    jne .rest
    jmp .line
.address:                   ; its four numbers, of which the header has the last two in own_ip
    mov di, own_ip-2
    mov cx, 4
.part:
    xor bl, bl
.digit:
    lodsb
    sub al, '0'
    cmp al, 9
    ja .end
    xchg al, bl
    mov ah, 10
    mul ah
    add bl, al
    jmp .digit
.end:
    mov al, bl
    stosb
    loop .part
.done:
    mov ax, [own_ip-2]
    mov [header+IP-12+12], ax
    ret

find_driver:                ; looks for the signature behind the interrupts 60h to 7Fh
    mov al, 60h
.next:
    push ax
    mov ah, 35h
    int 21h
    lea di, [bx+3]
    mov si, signature
    mov cx, 8
    repe cmpsb
    pop ax
    je .found
    inc al
    cmp al, 80h
    jb .next
    push cs
    pop es
    stc
    ret
.found:
    mov [driver], bx
    mov [driver+2], es
    push cs
    pop es
    clc
    ret

clock:                      ; AX = clock ticks
    push ds
    mov ax, 40h
    mov ds, ax
    mov ax, [6Ch]
    pop ds
    ret

disk_error:                 ; DOS puts the old handler back when we end
    mov al, 3               ; fail
    iret

%include "settings.inc"

signature   db 'PKT DRVR'
type_ip     db 8, 0
; What a frame has from its type on up to 'VW1'
header      db 8, 0
            db 45h, 0, 0, 0, 0, 0, 0, 0, 32, 17, 0, 0, 192, 168, 0, 0, 255, 255, 255, 255
            db UDP_PORT >> 8, UDP_PORT & 255, UDP_PORT >> 8, UDP_PORT & 255, 0, 0, 0, 0
            db 'VW1'
text_mtcp   db 'MTCPCFG='
text_ipaddr db 'IPADDR '
config_name db 'WORKGRP.CFG', 0
text_share  db 'C:\SHARE', 0
text_share_all db 'C:\SHARE\*.*', 0
text_computer db 'Computer ', 0
text_title  db 'Vikna for Workgroups - ', 0
text_nobody db 'Nobody else is here yet. The other computers need the network and Workgroups, too.', 0
text_to     db 'To ', 0
text_all    db 'everybody', 0
text_colon  db ': ', 0
text_files_of db 'Files of ', 0
text_copying db 'Copying ', 0
text_space  db '  ', 0
text_of     db ' of ', 0
text_copied db 'Copied to ', 0
msg_hello   db 'Type a message and press Enter. Others can copy what is in C:\SHARE.', 10, 0
msg_help    db 'Click a computer or use the arrows, then type: only it gets the message.', 10
            db 'F2, Enter or two clicks show its files, that is what it has in C:\SHARE.', 10
            db 'F3 talks to everybody again, F4 changes the name of this computer.', 10
            db 'Computers with DOS have SHARE and CHAT instead: see the Network menu of Vikna.', 10, 0
msg_came    db ' is here.', 10, 0
msg_left    db ' has left.', 10, 0
msg_to_all  db ' to all: ', 0
msg_line    db 10, 0
msg_silent  db '   (does not answer)', 10, 0
msg_choose  db 'Click a computer first.', 0
msg_no_answer db 'The other computer does not answer.', 0
msg_empty   db 'It has no files in C:\SHARE.', 0
msg_bad_name db 'This file has a strange name.', 0
msg_full    db 'The disk is full.', 0
msg_failed  db 'No file can be written there.', 0
msg_stopped db 'Stopped.', 0
msg_not_saved db 'The name could not be saved.', 10, 'Is the disk protected?', 0
msg_no_driver db 'The network is not running.', 10, 'Choose Start network in the Network menu.$'
msg_busy    db 'Another program is using the network card.$'
question_name db 'Name of this computer, up to 15 letters:', 0
question_place db 'Copy it where? A folder, or a new name.', 0
question_there db 'It is there already. Replace it?', 0
buttons     dw 13Ch
            db ' Files F2 ', 0
            dw 13Dh
            db ' To everybody F3 ', 0
            dw 13Eh
            db ' My name F4 ', 0
            dw 13Bh
            db ' Help F1 ', 0
            dw 27
            db ' Exit ', 0
            dw 0
buttons_files dw 13
            db ' Copy (Enter) ', 0
            dw 27
            db ' Back (Esc) ', 0
            dw 0

section .bss
bss_start:
driver      resw 2
handle      resw 1
            resb 2          ; the first half of the address
own_ip      resb 2          ; and the second one
own_mac     resb MAC
sequence    resw 1
hello_at    resw 1
asked_at    resw 1
waiting     resw 1          ; number of the question, or 0
answered    resb 1
tries       resb 1
ring_in     resb 1
ring_out    resb 1
size        resw 1          ; of the packet that is being read
packet      resw 1
sent_size   resw 1
question_size resw 1
answer_size resw 1
skip        resw 1
count       resb 1          ; other computers
chosen      resb 1
length      resw 1
line        resb 64
name        resb NAME_SIZE+2
number      resb 12
words       resb 100
file_count  resw 1
top         resw 1          ; the chosen file
entry       resw 1
file        resw 1
offset      resw 2
wanted      resb 14
place       resb 54
target      resb 80
status      resb 120
config_path resb 96
dta         resb 44
peers       resb GROUP*PEER__size
entries     resb FILES*ENTRY
question    resb 140
output      resb LONGEST
answer      resb LONGEST
ring        resb SLOTS*SLOT_SIZE
            resb 2
bss_end:
