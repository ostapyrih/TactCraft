; MOZAIKA: shows pages of the web, from WEBSRV, Novak NetWork or a disk. Usage: MOZAIKA [address or file]
;   MOZAIKA 192.168.1.10        MOZAIKA C:\WEB\INDEX.HTM
; Needs the network, see NET, but not for files. With WINDOW defined it becomes VMOZAIKA, which runs in Vikna.
; Build with emulator/tools/build_dos.sh.
;
; `lay_out` turns the page in one segment into lines in another. There a byte below 32 is a code:
;   0 end, 1 end of a line, 2 style, 3 number of a link (0: none), 4 number and width of a field, 5 number of a box to tick
cpu 8086
org 100h
%ifdef WINDOW
%include "vikna.inc"
%endif

WIDTH_      equ 78
ROWS_MOST   equ 27
LINES       equ 1600
LINE_SIZE   equ 6                   ; offset (2), style, link, first column, unused
LINKS       equ 250
ANCHORS     equ 64
FORMS       equ 16
URL_SIZE    equ 200
HISTORY     equ 12
HISTORY_SIZE equ URL_SIZE+2         ; address, first line on the screen
POOL_SIZE   equ 13000
VALUE_MOST  equ 100
BODY_SIZE   equ 1500
ATTRIBUTES  equ 600
LISTS       equ 8

S_HEADING   equ 1
S_BOLD      equ 2

L_LINK      equ 1
L_TEXT      equ 2
L_SECRET    equ 3
L_BOX       equ 4
L_SEND      equ 5
L_HIDDEN    equ 6

struc LINK_
.kind       resb 1
.form       resb 1
.name       resw 1                  ; or the address
.value      resw 1
.line       resw 1                  ; 0FFFFh when it is not to be seen
.offset     resw 1
.ticked     resb 1
            resb 1
endstruc                            ; 12 bytes

K_BACK      equ 8
K_TAB       equ 9
K_ENTER     equ 13
K_ESC       equ 27
SCAN_F1     equ 3Bh
SCAN_F2     equ 3Ch
SCAN_F3     equ 3Dh
SCAN_F4     equ 3Eh
SCAN_F5     equ 3Fh
CLICK_PAGE  equ 401h

start:
    cld
    mov sp, stack_top
    mov di, bss_start               ; DOS leaves garbage there
    mov cx, stack_top-256
    sub cx, di
    xor al, al
    rep stosb
    mov bx, stack_top+15
    mov cl, 4
    shr bx, cl
    mov ah, 4Ah
    int 21h
    mov bx, 0FF0h
    mov word [page_most], 65000
    mov ah, 48h
    int 21h
    jnc .page
    mov bx, 7F0h
    mov word [page_most], 32000
    mov ah, 48h
    int 21h
    jc .no_memory
.page:
    mov [page_seg], ax
    mov bx, 0FF0h
    mov word [text_most], 65000
    mov ah, 48h
    int 21h
    jnc .text
    mov bx, 7F0h
    mov word [text_most], 32000
    mov ah, 48h
    int 21h
    jnc .text
.no_memory:
    mov dx, msg_memory
%ifdef WINDOW
    call to_text
    call vk_desk
    call vk_message
%else
    mov ah, 9
    int 21h
%endif
    mov ax, 4C01h
    int 21h
.text:
    mov [text_seg], ax
    mov dx, disk_error              ; DOS must not stop everything to ask about a disk
    mov ax, 2524h
    int 21h
    mov dx, on_break
    mov ax, 2523h
    int 21h
    call tcp_start
    mov byte [network], 1
    jnc .screen
    mov byte [network], 0
.screen:
    call screen_start
    mov word [current], -1
    mov si, text_about
    mov di, target
    call copy_text
    call go_first
    mov si, 81h                     ; the address in the command
.blank:
    lodsb
    cmp al, 13
    je main
    cmp al, ' '
    jbe .blank
    dec si
    mov di, typed
.letter:
    lodsb
    cmp al, ' '
    jbe .typed
    stosb
    jmp .letter
.typed:
    mov byte [di], 0
    call go_typed

main:
    call paint
    call key
    mov bx, [current]               ; letters go into a field
    call link_at
    jc .plain
    cmp byte [bx+LINK_.kind], L_TEXT
    je .field
    cmp byte [bx+LINK_.kind], L_SECRET
    jne .plain
.field:
    cmp al, K_BACK
    je .rub
    cmp al, ' '
    jb .plain
    cmp ah, 4                       ; a click
    jne .letter
    cmp al, 1
    je .plain
.letter:
    mov di, [bx+LINK_.value]
    push ax
    call length_of
    pop ax
    cmp cx, VALUE_MOST
    jae main
    add di, cx
    stosb
    mov byte [di], 0
    jmp main
.rub:
    mov di, [bx+LINK_.value]
    call length_of
    jcxz main
    add di, cx
    mov byte [di-1], 0
    jmp main
.plain:
    mov si, commands
    mov bx, ax
.command:
    lodsw
    test ax, ax
    jz main
    mov cx, ax
    lodsw
    test cl, cl                     ; a character, whatever its scan code
    jnz .character
    cmp cx, bx
    je .this
    jmp .command
.character:
    push bx
    mov ch, bl
    cmp ch, 'a'
    jb .big
    cmp ch, 'z'
    ja .big
    sub ch, 32
.big:
    cmp cl, ch
    pop bx
    jne .command
.this:
    call ax
    jmp main

quit:
    call tcp_abort
    call tcp_stop
%ifndef WINDOW
    mov ax, 3
    cmp byte [mono], 0
    je .mode
    mov al, 7
.mode:
    int 10h
%endif
    mov ax, 4C00h
    int 21h

on_break:
    iret
disk_error:
    mov al, 3
    iret

; ---- Moving about ----

link_at:                            ; BX = number; BX = its place, carry when there is none
    cmp bx, [link_count]
    jae .none
    push ax
    push dx
    mov ax, LINK__size
    mul bx
    add ax, links
    mov bx, ax
    pop dx
    pop ax
    clc
    ret
.none:
    stc
    ret

is_visible:                         ; link BX. Carry when it is not on the screen
    push bx
    call link_at
    jc .no
    mov bx, [bx+LINK_.line]
    cmp bx, [top]
    jb .no
    sub bx, [top]
    cmp bl, [rows]
    jae .no
    test bh, bh
    jnz .no
    pop bx
    clc
    ret
.no:
    pop bx
    stc
    ret

next_link:                          ; the next one on the screen. Carry when there is none
    mov bx, [current]
    call is_visible
    jnc .next
    mov bx, -1
.next:
    inc bx
    cmp bx, [link_count]
    jae .none
    call is_visible
    jc .next
    mov [current], bx
    ret
.none:
    stc
    ret

last_link:
    mov bx, [current]
    call is_visible
    jnc .next
    mov bx, [link_count]
.next:
    dec bx
    js next_link.none
    call is_visible
    jc .next
    mov [current], bx
    ret

line_down:
    call next_link
    jnc move_done
    mov ax, 1
    jmp scroll_down
line_up:
    call last_link
    jnc move_done
    mov ax, 1
    jmp scroll_up
page_down:
    mov word [current], -1
    mov al, [rows]
    cbw
    dec ax
scroll_down:                        ; AX lines
    add ax, [top]
    mov dl, [rows]
    xor dh, dh
    mov bx, [line_count]
    sub bx, dx
    jae .most
    xor bx, bx
.most:
    cmp ax, bx
    jbe .set
    mov ax, bx
.set:
    mov [top], ax
move_done:
    ret
page_up:
    mov word [current], -1
    mov al, [rows]
    cbw
    dec ax
scroll_up:
    sub [top], ax
    jae move_done
    mov word [top], 0
    ret
page_home:
    mov word [current], -1
    mov word [top], 0
    ret
page_end:
    mov word [current], -1
    mov ax, LINES
    jmp scroll_down
tab_next:
    call next_link
    jnc move_done
    mov al, [rows]
    cbw
    dec ax
    call scroll_down
    mov word [current], -1
    jmp next_link
tab_back:
    call last_link
    jnc move_done
    mov al, [rows]
    cbw
    dec ax
    call scroll_up
    mov word [current], -1
    jmp last_link

%ifdef WINDOW
click:                              ; on the page
    mov ax, [click_at]
    sub ah, [first_row]
    mov bl, ah
    xor bh, bh
    dec al
    push ax
    mov al, WIDTH_
    mul bl
    mov bx, ax
    pop ax
    xor ah, ah
    add bx, ax
    mov bl, [cell_links+bx]
    xor bh, bh
    dec bx
    js move_done
    mov [current], bx
    call link_at
    cmp byte [bx+LINK_.kind], L_TEXT
    je move_done
    cmp byte [bx+LINK_.kind], L_SECRET
    je move_done
%endif

open_link:
    mov byte [save_mode], 0
open_this:
    mov bx, [current]
    call link_at
    jc move_done
    mov al, [bx+LINK_.kind]
    cmp al, L_LINK
    je .link
    cmp al, L_SEND
    je submit
    cmp al, L_BOX
    je .box
    jmp tab_next                    ; a field
.box:
    xor byte [bx+LINK_.ticked], 1
    ret
.link:
    mov si, [bx+LINK_.name]
    call resolve
    jnc go
    mov si, msg_strange
    jmp message

download:                           ; what the link leads to
    mov bx, [current]
    call link_at
    mov si, msg_choose
    jc .no
    cmp byte [bx+LINK_.kind], L_LINK
    jne .no
    mov byte [save_mode], 1
    call open_this
    mov byte [save_mode], 0
    ret
.no:
    jmp message

ask_address:
    mov word [current], -1
    mov byte [typed], 0
    mov si, question_address
    mov di, typed
    call ask
    jc move_done
go_typed:                           ; `typed`, maybe without http://
    mov byte [save_mode], 0
    mov si, typed
    cmp byte [si], 0
    je move_done
    cmp byte [si+1], ':'
    je .whole
    mov di, text_http
    mov cx, 7
    call begins
    je .whole
    mov di, target
    mov si, text_http
    call copy_text
    mov si, typed
    call copy_text
    jmp go
.whole:
    mov si, typed
    mov di, target
    call copy_text
    jmp go

reload:
    mov si, address
    mov di, target
    call copy_text
    mov byte [save_mode], 0
    push word [top]
    call go_first
    pop ax
    mov word [top], 0
    jmp scroll_down

go_back:
    cmp word [history_count], 0
    je move_done
    dec word [history_count]
    mov ax, HISTORY_SIZE
    mul word [history_count]
    add ax, history
    mov si, ax
    push word [si+URL_SIZE]
    mov di, target
    call copy_text
    mov byte [save_mode], 0
    call go_first
    pop ax
    jc move_done
    mov word [top], 0
    jmp scroll_down

help:
    mov si, text_about
    mov di, target
    call copy_text
    mov byte [save_mode], 0

; ---- Going to a page ----

go:                                 ; to `target`, and [address] can be reached with "back"
    mov di, fragment                ; the part behind # is a place in the page
    mov byte [di], 0
    mov si, target
.letter:
    lodsb
    test al, al
    jz .whole
    cmp al, '#'
    jne .letter
    mov byte [si-1], 0
    call copy_text
    mov si, target                  ; in this page?
    mov di, address
    call same_text
    jne .whole
    cmp byte [post], 0
    je to_fragment
.whole:
    mov si, address                 ; remember where we were
    mov di, before
    call copy_text
    mov ax, [top]
    mov [before_top], ax
    call go_first
    jc move_done
    cmp byte [before], 0
    je to_fragment
    mov ax, [history_count]
    cmp ax, HISTORY
    jb .room
    mov si, history+HISTORY_SIZE    ; the oldest one goes
    mov di, history
    mov cx, HISTORY_SIZE*(HISTORY-1)
    rep movsb
    dec ax
    mov [history_count], ax
.room:
    inc word [history_count]
    mov cx, HISTORY_SIZE
    mul cx
    add ax, history
    mov di, ax
    mov bx, ax
    mov si, before
    call copy_text
    mov ax, [before_top]
    mov [bx+URL_SIZE], ax
to_fragment:
    cmp byte [fragment], 0
    je .done
    mov cx, [anchor_count]
    jcxz .done
    mov bx, anchors
.next:
    mov si, [bx]
    mov di, fragment
    call same_text
    je .this
    add bx, 4
    loop .next
.done:
    ret
.this:
    mov ax, [bx+2]
    mov word [top], 0
    mov word [current], -1
    jmp scroll_down

go_first:                           ; without a word to the history. Carry when the old page is still there
    mov byte [redirects], 0
.again:
    call load
    jc .no
    cmp byte [redirect], 1
    je .moved
    mov si, target
    mov di, address
    call copy_text
    mov word [top], 0
    mov word [current], -1
    mov si, msg_drawing
    call status
    call lay_out
    call next_link
    mov byte [post], 0
    clc
    ret
.moved:
    inc byte [redirects]
    cmp byte [redirects], 5
    mov si, msg_strange
    jae .complain
    mov byte [post], 0
    mov si, target                  ; what it says may be relative to where it is
    mov di, address
    mov bx, words
    call swap_in
    mov si, location
    call resolve
    pushf
    call swap_back
    popf
    jnc .again
    mov si, msg_strange
.complain:
    call message
.no:
    mov byte [post], 0
    stc
    ret

swap_in:                            ; [address] = target for a moment
    mov si, address
    mov di, words
    call copy_text
    mov si, target
    mov di, address
    jmp copy_text
swap_back:
    mov si, words
    mov di, address
    jmp copy_text

load:                               ; `target`. Carry when nothing came, after a message
    mov byte [redirect], 0
    mov byte [cut], 0
    mov si, target
    mov di, text_about
    call same_text
    je .about
    mov si, target
    mov di, text_http
    mov cx, 7
    call begins
    jne .file
    jmp load_web
.about:
    mov si, page_about
    mov cx, page_about_end-page_about
    mov [page_size], cx
    mov byte [is_html], 1
    xor di, di
    mov es, [page_seg]
    rep movsb
    push cs
    pop es
    clc
    ret
.file:                              ; on a disk
    mov dx, target
    mov ax, 3D00h
    int 21h
    mov si, msg_no_file
    jc .fail
    mov bx, ax
    mov ax, 4400h
    int 21h
    test dl, 80h                    ; CON would wait for keys
    jnz .close
    mov cx, [page_most]
    xor dx, dx
    push ds
    mov ds, [page_seg]
    mov ah, 3Fh
    int 21h
    pop ds
    jc .close
    mov [page_size], ax
    mov ah, 3Eh
    int 21h
    mov si, target                  ; is it called something.HTM?
    mov byte [is_html], 0
.dot:
    lodsb
    test al, al
    jz .good
    cmp al, '.'
    jne .dot
    mov ax, [si]
    and ax, 0DFDFh
    cmp ax, 'HT'
    jne .dot
    mov byte [is_html], 1
.good:
    clc
    ret
.close:
    mov ah, 3Eh
    int 21h
    mov si, msg_no_file
.fail:
    call message
    stc
    ret

load_web:
    cmp byte [network], 1
    mov si, msg_no_network
    jne load.fail
    mov si, target+7
    mov di, remote_ip
    call read_ip
    mov si, msg_not_address
    jc load.fail
    mov word [remote_port], 80
    mov si, target+7
.host:
    lodsb
    cmp al, ':'
    je .port
    cmp al, '/'
    je .path
    test al, al
    jnz .host
    mov word [si-1], '/'            ; so that links have something to begin with
    dec si
    jmp .found
.port:
    xor bx, bx
.digit:
    lodsb
    sub al, '0'
    cmp al, 9
    ja .number
    xor ah, ah
    xchg ax, bx
    mov dx, 10
    mul dx
    add bx, ax
    jmp .digit
.number:
    mov [remote_port], bx
    dec si
    cmp byte [si], 0
    jne .found
    mov word [si], '/'
    jmp .found
.path:
    dec si
.found:
    mov [path], si
    mov si, msg_calling
    call status
    mov byte [save_file], 0
.connect:
    xor ax, ax
    mov [phase], al
    mov [header_size], ax
    mov [header_lines], ax
    mov [received], ax
    mov [received+2], ax
    mov [expected_size], ax
    mov [expected_size+2], ax
    mov [code], ax
    mov byte [is_html], 1
    mov byte [kind_known], 1        ; without a word about it, it is a page
    mov byte [location], 0
    call tcp_open
    jnc .request
    call to_text
    call message
    call close_save
    stc
    ret
.request:
    mov di, send_out
    mov si, text_get
    cmp byte [post], 0
    je .method
    mov si, text_post
.method:
    call copy_text
    mov si, [path]
    call copy_text
    mov si, text_version
    call copy_text
    cmp byte [post], 0
    je .short
    mov si, text_form
    call copy_text
    push di
    mov di, body
    call length_of
    pop di
    mov ax, cx
    call add_number
    mov si, text_end
    call copy_text
    mov si, body
    call copy_text
    jmp .send
.short:
    mov si, text_end
    call copy_text
.send:
    mov si, send_out
    mov cx, di
    sub cx, si
    call tcp_send
    mov word [told], 0FFFFh
.wait:
    call tcp_poll
    cmp byte [phase], 3             ; enough is known
    je .enough
    cmp byte [tcp_ended], 1
    je .complete
    cmp byte [tcp_state], T_OPEN
    jne .complete
    mov ax, [received+1]            ; in units of 256 bytes
    cmp ax, [told]
    je .same
    mov [told], ax
    call status_received
.same:
    call tcp_idle
    jnc .wait
    call tcp_abort
    cmp byte [phase], 0
    mov si, msg_was_stopped
    je .fail
    mov byte [cut], 1
    jmp .complete
.enough:
    call tcp_abort
    mov ax, [code]
    cmp ax, 300
    jb .save
    cmp ax, 400
    jae .save
    cmp byte [location], 0
    je .save
    mov byte [redirect], 1
    clc
    ret
.save:                              ; no page and no text: save it instead, and ask for it again
    cmp byte [save_failed], 1
    mov byte [save_failed], 0
    mov si, msg_not_saved
    je .fail
    call ask_place
    jc .fail_quietly
    mov byte [save_file], 1
    mov si, msg_calling
    call status
    jmp .connect
.complete:
    call tcp_close
    mov cx, 10
.ending:
    cmp byte [tcp_state], T_CLOSED
    je .over
    push cx
    call tcp_poll
    call tcp_idle
    pop cx
    loop .ending
    call tcp_abort
.over:
    cmp byte [phase], 0
    mov si, msg_no_answer
    je .fail
    mov ax, [expected_size]
    mov dx, [expected_size+2]
    or dx, ax
    jz .whole
    mov dx, [expected_size+2]
    cmp ax, [received]
    jne .part
    cmp dx, [received+2]
    je .whole
.part:
    mov byte [cut], 1
.whole:
    cmp byte [phase], 1
    je .page
    call close_save                 ; it went into a file
    cmp byte [cut], 1
    mov si, msg_cut_file
    je .fail
    mov si, msg_saved
.fail:
    call close_save
    call message
    stc
    ret
.fail_quietly:
    stc
    ret
.page:
    cmp byte [cut], 1
    jne .good
    mov si, msg_cut
    call message
.good:
    clc
    ret

close_save:
    cmp byte [save_file], 2
    mov byte [save_file], 0
    jne .done
    mov bx, [save_handle]
    mov ah, 3Eh
    int 21h
.done:
    ret

ask_place:                          ; `place` = where to save. Carry when nowhere
    mov si, target                  ; the name in the address
    mov di, place
.name:
    mov bx, si
.letter:
    lodsb
    cmp al, '/'
    je .name
    cmp al, '\'
    je .name
    cmp al, '?'
    je .copy
    test al, al
    jnz .letter
.copy:
    mov si, bx
    mov cx, 12
.next:
    lodsb
    cmp al, ' '
    jbe .end
    cmp al, '?'
    je .end
    stosb
    loop .next
.end:
    mov byte [di], 0
    mov si, question_place
    mov di, place
    call ask
    jc .done
    cmp byte [place], 1
    jc .done
    mov dx, place
    mov ax, 4300h
    int 21h
    jc .good
    mov si, question_there
    call confirm
    cmp al, 'Y'
    je .good
    stc
.done:
    ret
.good:
    clc
    ret

save_page:                          ; as it came
    mov si, address
    mov di, target
    call copy_text
    call ask_place
    jc .done
    mov dx, place
    xor cx, cx
    mov ah, 3Ch
    int 21h
    mov si, msg_not_saved
    jc .tell
    mov bx, ax
    mov cx, [page_size]
    xor dx, dx
    push ds
    mov ds, [page_seg]
    mov ah, 40h
    int 21h
    pop ds
    pushf
    push ax
    mov ah, 3Eh
    int 21h
    pop ax
    popf
    mov si, msg_not_saved
    jc .tell
    cmp ax, [page_size]
    jne .tell
    mov si, msg_saved
.tell:
    call message
.done:
    ret

; ---- What the server says ----

tcp_data:                           ; CX bytes at SI
    cmp byte [phase], 0
    jne .body
.letter:
    lodsb
    dec cx
    cmp al, 13
    je .next
    cmp al, 10
    je .line
    mov bx, [header_size]
    cmp bx, URL_SIZE+20
    jae .next
    mov [header+bx], al
    inc word [header_size]
    jmp .next
.line:
    push si
    push cx
    call header_line
    pop cx
    pop si
    cmp byte [phase], 0
    jne .body
.next:
    jcxz .done
    jmp .letter
.body:
    jcxz .done
    add [received], cx
    adc word [received+2], 0
    cmp byte [phase], 1
    je .page
    cmp byte [phase], 2
    jne .done
    mov dx, si
    mov bx, [save_handle]
    mov ah, 40h
    int 21h
    jc .full
    cmp ax, cx
    je .done
.full:
    mov byte [phase], 3
    mov byte [save_failed], 1
.done:
    ret
.page:
    mov di, [page_size]
    mov ax, [page_most]
    sub ax, di
    cmp cx, ax
    jbe .fits
    mov cx, ax
.fits:
    add [page_size], cx
    mov es, [page_seg]
    rep movsb
    push cs
    pop es
    ret

header_line:
    mov bx, [header_size]
    mov byte [header+bx], 0
    mov word [header_size], 0
    inc word [header_lines]
    cmp word [header_lines], 1
    je .first
    test bx, bx
    jz .end
    mov si, header
    mov di, text_type
    mov cx, 13
    call begins
    je .type
    mov si, header
    mov di, text_length
    mov cx, 15
    call begins
    je .length
    mov si, header
    mov di, text_location
    mov cx, 9
    call begins
    jne .no
    call skip_blanks
    mov di, location
    mov byte [header+9+URL_SIZE-1], 0
    jmp copy_text
.no:
    ret
.first:                             ; HTTP/1.0 200 OK
    mov si, header
    mov di, text_get_version
    mov cx, 5
    call begins
    jne .no
.word:
    lodsb
    test al, al
    jz .no
    cmp al, ' '
    jne .word
    call read_number
    mov [code], ax
    ret
.length:
    call skip_blanks
    call read_number
    mov [expected_size], ax
    mov [expected_size+2], dx
    ret
.type:
    call skip_blanks
    mov byte [is_html], 0
    mov byte [kind_known], 0
    mov di, text_html
    mov cx, 5                       ; text/
    push si
    call begins
    pop si
    jne .no
    mov byte [kind_known], 1
    mov cx, 9
    mov di, text_html
    call begins
    jne .no
    mov byte [is_html], 1
    ret
.end:
    mov al, 3
    cmp byte [location], 0
    je .stays
    cmp word [code], 300
    jb .stays
    cmp word [code], 400
    jb .phase
.stays:
    cmp word [code], 400            ; what went wrong is for reading
    jae .read
    cmp byte [save_file], 1
    je .create
    cmp byte [save_mode], 1
    je .phase
    cmp byte [kind_known], 0
    je .phase
.read:
    mov word [page_size], 0
    mov al, 1
.phase:
    mov [phase], al
    ret
.create:
    mov dx, place
    xor cx, cx
    mov ah, 3Ch
    int 21h
    mov byte [save_failed], 1
    mov byte [phase], 3
    jc .no
    mov byte [save_failed], 0
    mov [save_handle], ax
    mov byte [save_file], 2
    mov byte [phase], 2
    ret

read_number:                        ; DX:AX from the digits at SI
    xor ax, ax
    xor dx, dx
.next:
    mov bl, [si]
    sub bl, '0'
    cmp bl, 9
    ja .done
    inc si
    push bx
    mov cx, ax
    mov ax, dx
    mov bx, 10
    mul bx
    xchg ax, cx
    mul bx
    add dx, cx
    pop bx
    xor bh, bh
    add ax, bx
    adc dx, 0
    jmp .next
.done:
    ret

; ---- Addresses ----

resolve:                            ; `target` = what SI means in the page [address]. Carry when we cannot go there
    mov [wish], si
    mov di, text_http
    mov cx, 7
    call begins
    mov di, target
    mov si, [wish]
    je .copy
    mov bx, si                      ; mailto: and others. One letter is a disk.
.scheme:
    mov al, [bx]
    inc bx
    cmp al, ':'
    je .colon
    cmp al, '/'
    je .relative
    cmp al, '#'
    je .relative
    cmp al, '?'
    je .relative
    test al, al
    jnz .scheme
.relative:
    mov si, address
    mov di, target
    call copy_text
    mov si, [wish]
    cmp byte [si], '#'
    je .fragment
    cmp byte [si], 0
    je .good
    mov bx, target+2                ; DI = where the path begins
    cmp byte [target+1], ':'
    je .rooted
    mov bx, target+7
.host:
    cmp byte [bx], '/'
    je .rooted
    cmp byte [bx], 0
    je .rooted
    inc bx
    jmp .host
.rooted:
    mov [root], bx
    mov di, bx
    cmp byte [si], '/'
    je .copy
.last:                              ; behind the last / of the path
    mov al, [bx]
    inc bx
    cmp al, '/'
    je .slash
    cmp al, '\'
    je .slash
    cmp al, '?'
    je .copy
    test al, al
    jnz .last
.parts:                             ; ./ and ../
    cmp byte [si], '.'
    jne .copy
    cmp byte [si+1], '/'
    jne .up
    inc si
    inc si
    jmp .parts
.slash:
    mov di, bx
    jmp .last
.up:
    cmp word [si], '..'
    jne .copy
    cmp byte [si+2], '/'
    jne .copy
    add si, 3
    dec di
    cmp di, [root]
    jbe .top
.back:
    dec di
    cmp di, [root]
    jbe .top
    cmp byte [di], '/'
    je .top
    cmp byte [di], '\'
    jne .back
.top:
    inc di
    jmp .parts
.colon:
    lea ax, [si+2]
    cmp bx, ax
    jne .strange
    cmp byte [address+1], ':'       ; pages from others do not get at our disks
    je .copy
.strange:
    stc
    ret
.fragment:
    mov di, target
    push si
    push di
    call length_of
    pop di
    pop si
    add di, cx
.copy:
    mov cx, target+URL_SIZE
    sub cx, di
    jbe .strange
.letter:
    lodsb
    stosb
    test al, al
    jz .good
    loop .letter
    jmp .strange
.good:
    clc
    ret

; ---- Forms ----

submit:                             ; BX = the button
    mov [pressed], bx
    mov al, [bx+LINK_.form]
    mov [form], al
    mov di, body
    mov byte [di], 0
    xor bx, bx
.next:
    push bx
    call link_at
    jc .end
    mov al, [form]
    cmp [bx+LINK_.form], al
    jne .other
    mov al, [bx+LINK_.kind]
    cmp al, L_LINK
    je .other
    cmp al, L_SEND
    jne .not_button
    cmp bx, [pressed]
    jne .other
.not_button:
    cmp al, L_BOX
    jne .plain
    cmp byte [bx+LINK_.ticked], 0
    je .other
.plain:
    mov si, [bx+LINK_.name]
    cmp byte [si], 0
    je .other
    cmp di, body
    je .first
    mov al, '&'
    stosb
.first:
    call encode
    mov al, '='
    stosb
    mov si, [bx+LINK_.value]
    call encode
.other:
    pop bx
    inc bx
    jmp .next
.end:
    pop bx
    mov byte [di], 0
    cmp di, body+BODY_SIZE-20
    mov si, msg_too_long
    jae .no
    mov bl, [form]
    xor bh, bh
    dec bx
    js .nothing
    shl bx, 1
    shl bx, 1
    mov si, [forms+bx]
    push bx
    call resolve
    pop bx
    mov si, msg_strange
    jc .no
    mov byte [save_mode], 0
    mov al, [forms+bx+2]
    mov [post], al
    test al, al
    jnz .go
    mov di, target                  ; it goes into the address
.query:
    mov al, [di]
    test al, al
    jz .ask
    cmp al, '?'
    je .ask
    inc di
    jmp .query
.ask:
    mov al, '?'
    stosb
    push di
    mov di, body
    call length_of
    pop di
    add cx, di
    cmp cx, target+URL_SIZE
    mov si, msg_too_long
    jae .no
    mov si, body
    call copy_text
.go:
    jmp go
.no:
    jmp message
.nothing:
    ret

encode:                             ; SI to DI as forms are sent
    lodsb
    test al, al
    jz .done
    cmp di, body+BODY_SIZE-4
    jae .done
    cmp al, ' '
    je .blank
    cmp al, '0'
    jb .strange
    cmp al, '9'
    jbe .plain
    cmp al, 'A'
    jb .strange
    cmp al, 'Z'
    jbe .plain
    cmp al, 'a'
    jb .strange
    cmp al, 'z'
    jbe .plain
.strange:
    mov ah, al
    mov al, '%'
    stosb
    mov al, ah
    push cx
    mov cl, 4
    shr al, cl
    pop cx
    call .digit
    mov al, ah
    and al, 15
    call .digit
    jmp encode
.blank:
    mov al, '+'
.plain:
    stosb
    jmp encode
.digit:
    cmp al, 10
    jb .low
    add al, 7
.low:
    add al, '0'
    stosb
.done:
    ret

; ---- From a page to lines ----

lay_out:
    xor ax, ax
    mov [text_at], ax
    mov [line_count], ax
    mov [link_count], ax
    mov [anchor_count], ax
    mov [form_count], al
    mov [form], al
    mov [style], al
    mov [link], al
    mov [style_written], al
    mov [link_written], al
    mov [pre], al
    mov [pre_begins], al
    mov [in_title], al
    mov [in_meaning], al
    mov [list_depth], ax
    mov [indent], al
    mov [word_size], ax
    mov [blank], al
    mov [title], al
    mov [full], al
    mov [title_size], ax
    mov byte [last_blank], 1
    mov word [pool_at], pool
    call start_line
    xor si, si
    cmp byte [is_html], 1
    je .next
    mov byte [pre], 1
.next:
    call get
    jc .end
    cmp byte [full], 1
    je .end
    cmp byte [is_html], 1
    jne .text
    cmp al, '<'
    je .tag
    cmp al, '&'
    jne .text
    call entity
.text:
    call put_char
    jmp .next
.tag:
    call tag
    jmp .next
.end:
    call break_line
    xor al, al
    mov es, [text_seg]
    mov di, [text_at]
    stosb
    push cs
    pop es
    ret

get:                                ; AL = the byte at SI of the page. Carry at its end
    cmp si, [page_size]
    jae .end
    push es
    mov es, [page_seg]
    mov al, [es:si]
    pop es
    inc si
    clc
    ret
.end:
    stc
    ret

entity:                             ; behind &. AL = the character
    push si
    mov di, words
    xor ax, ax
    stosw
    stosw
    stosw
    mov di, words
    mov cx, 8
.next:
    call get
    jc .none
    cmp al, ';'
    je .end
    stosb
    loop .next
.none:
    pop si
    mov al, '&'
    ret
.end:
    mov byte [di], 0
    push si
    cmp byte [words], '#'
    jne .named
    mov si, words+1
    push bx
    call read_number
    pop bx
    cmp ax, 160
    je .blank
    test ah, ah
    jnz .strange
    cmp al, ' '
    jae .good
.strange:
    mov al, '?'
    jmp .good
.blank:
    mov al, 255                     ; looks like a blank, but lines do not end there
.good:
    pop si
    pop cx
    ret
.named:
    mov di, entities
.known:
    cmp byte [di], 0
    je .unknown
    mov si, words
    mov cx, 5
    push di
    repe cmpsb
    pop di
    mov al, [di+5]
    je .good
    add di, 6
    jmp .known
.unknown:
    pop si
    jmp .none

store:                              ; AL behind the text
    push es
    push di
    mov di, [text_at]
    cmp di, [text_most]
    jae .full
    mov es, [text_seg]
    stosb
    mov [text_at], di
    pop di
    pop es
    ret
.full:
    mov byte [full], 1
    pop di
    pop es
    ret

line_at:                            ; BX = place of line BX
    push ax
    push dx
    mov ax, LINE_SIZE
    mul bx
    add ax, line_table
    mov bx, ax
    pop dx
    pop ax
    ret

start_line:                         ; the line [line_count] begins with what comes next
    push ax
    push bx
    mov bx, [line_count]
    cmp bx, LINES-1
    jb .room
    mov byte [full], 1
    jmp .done
.room:
    call line_at
    mov ax, [text_at]
    mov [bx], ax
    mov al, [style_written]
    mov [bx+2], al
    mov al, [link_written]
    mov [bx+3], al
    mov al, [indent]
    mov [bx+4], al
    mov [column], al
.done:
    mov byte [line_used], 0
    mov byte [blank], 0
    mov word [word_size], 0
    pop bx
    pop ax
    ret

new_line:
    push ax
    mov al, 1
    call store
    inc word [line_count]
    call start_line
    pop ax
    ret

break_line:
    cmp byte [line_used], 0
    je .done
    call new_line
.done:
    ret

blank_line:
    call break_line
    cmp byte [last_blank], 1
    je break_line.done
    mov byte [last_blank], 1
    jmp new_line

put_char:                           ; AL, blanks as they are in pages
    cmp byte [in_title], 1
    je .title
    ja .done                        ; a TEXTAREA
    cmp byte [pre], 1
    je .pre
    cmp al, ' '
    ja put_letter
    cmp byte [line_used], 0
    je .done
    mov byte [blank], 1
    mov word [word_size], 0
.done:
    ret
.pre:
    cmp al, 13
    je .done
    mov ah, [pre_begins]
    mov byte [pre_begins], 0
    cmp al, 10
    jne .no_end
    test ah, ah                     ; the end of the line with <PRE> does not count
    jz new_line
    ret
.no_end:
    cmp al, 9
    je .tab
    cmp al, ' '
    jb .done
    call sync
    mov byte [line_used], 1
    mov byte [last_blank], 0
    cmp byte [column], WIDTH_
    jb .fits
    push ax
    call new_line
    pop ax
.fits:
    mov byte [line_used], 1
    inc byte [column]
    jmp store
.tab:
    mov al, ' '
    call .pre
    test byte [column], 7
    jnz .tab
    ret
.title:
    mov di, [title_size]
    cmp di, 60
    jae .done
    cmp al, ' '
    ja .title_letter
    mov al, ' '
    test di, di
    jz .done
    cmp byte [title+di-1], al
    je .done
.title_letter:
    mov [title+di], al
    mov byte [title+di+1], 0
    inc word [title_size]
    ret

put_letter:                         ; AL is a part of a word
    call begin_word
    call store
    mov cx, 1
word_grows:                         ; by CX columns
    add [column], cl
    add [word_size], cx
    cmp byte [column], WIDTH_
    jbe .done
    mov al, [word_column]           ; the word goes to a new line
    cmp al, [first_column]
    jbe .long
    push si
    push es
    mov es, [text_seg]
    mov bx, [word_at]
    mov byte [es:bx-1], 1           ; instead of the blank before it
    pop es
    push word [word_size]
    push word [text_at]
    mov [text_at], bx
    mov al, [style_written]
    mov ah, [link_written]
    push ax
    mov al, [word_style]
    mov [style_written], al
    mov al, [word_link]
    mov [link_written], al
    inc word [line_count]
    call start_line
    pop ax
    mov [style_written], al
    mov [link_written], ah
    pop word [text_at]
    pop cx
    mov [word_size], cx
    add [column], cl
    mov al, [indent]
    mov [word_column], al
    mov [first_column], al
    mov byte [line_used], 1
    mov cx, [link_count]            ; links in it went along
    jcxz .moved
.link:
    mov bx, cx
    dec bx
    call link_at
    cmp word [bx+LINK_.line], 0FFFFh
    je .hidden
    mov ax, [bx+LINK_.offset]
    cmp ax, [word_at]
    jb .moved
    mov ax, [line_count]
    mov [bx+LINK_.line], ax
.hidden:
    loop .link
.moved:
    pop si
.done:
    ret
.long:                              ; it is longer than a line
    cmp cx, 1
    jne .done
    dec word [text_at]
    push es
    mov es, [text_seg]
    mov bx, [text_at]
    mov al, [es:bx]
    pop es
    push ax
    call new_line
    pop ax
    jmp put_letter

begin_word:                         ; when none has begun: the blank before it, too. Keeps AL
    cmp word [word_size], 0
    jne sync
    push ax
    cmp byte [blank], 0
    je .no_blank
    mov al, [link_written]
    test al, al
    jz .unlinked
    cmp al, [link]
    je .unlinked
    mov al, 3
    call store
    xor al, al
    mov [link_written], al
    call store
.unlinked:
    mov al, ' '
    call store
    inc byte [column]
    mov byte [blank], 0
.no_blank:
    mov al, [column]
    mov [word_column], al
    cmp byte [line_used], 0
    jne .used
    mov [first_column], al
.used:
    mov byte [line_used], 1
    mov byte [last_blank], 0
    mov ax, [text_at]
    mov [word_at], ax
    mov al, [style_written]
    mov [word_style], al
    mov al, [link_written]
    mov [word_link], al
    pop ax

sync:                               ; writes the style and the link, when they are others now. Keeps AL
    push ax
    mov al, [style]
    cmp al, [style_written]
    je .link
    mov [style_written], al
    mov al, 2
    call store
    mov al, [style]
    call store
.link:
    mov al, [link]
    cmp al, [link_written]
    je .done
    mov [link_written], al
    push bx
    mov bl, al
    xor bh, bh
    dec bx
    js .written
    call link_at
    cmp word [bx+LINK_.line], 0FFFFh
    jne .written
    mov ax, [line_count]
    mov [bx+LINK_.line], ax
    mov ax, [text_at]
    mov [bx+LINK_.offset], ax
.written:
    pop bx
    mov al, 3
    call store
    mov al, [link]
    call store
.done:
    pop ax
    ret

put_text:                           ; SI, its blanks do not end a line
    lodsb
    test al, al
    jz .done
    cmp al, ' '
    jne .letter
    mov al, 255
.letter:
    push si
    call put_letter
    pop si
    jmp put_text
.done:
    ret

; ---- Tags ----

tag:                                ; behind <
    push si
    call get
    jc .literal
    cmp al, '!'
    je .comment
    cmp al, '/'
    je .name
    mov ah, al
    and ah, 0DFh
    cmp ah, 'A'
    jb .literal
    cmp ah, 'Z'
    ja .literal
.name:
    mov di, tag_name
    mov cx, 11
.letter:
    cmp al, ' '
    jbe .named
    cmp al, '>'
    je .named
    jcxz .skip
    dec cx
    call capital
    stosb
.skip:
    call get
    jnc .letter
.named:
    mov byte [di], 0
    dec si
    pop ax
    call read_attributes
    push si
    mov bx, tags
.known:
    mov si, [bx]
    test si, si
    jz .done
    mov di, tag_name
    call same_text
    je .this
    add bx, 4
    jmp .known
.this:
    call [bx+2]
.done:
    pop si
    ret
.literal:
    pop si
    mov al, '<'
    jmp put_char
.comment:                           ; <!-- up to -->, others up to >
    pop ax
    call get
    jc .ended
    cmp al, '-'
    mov bl, 0
    jne .until
    mov bl, 2
.until:
    xor bh, bh                      ; how many - in a row
.next:
    call get
    jc .ended
    cmp al, '-'
    jne .other
    inc bh
    jmp .next
.other:
    cmp al, '>'
    jne .until
    cmp bh, bl
    jb .until
.ended:
    ret

read_attributes:                    ; names and values with zeros behind them, up to >
    mov di, attributes
.next:
    call get
    jc .end
    cmp al, '>'
    je .end
    cmp al, ' '
    jbe .next
.name:
    cmp al, '='
    je .value
    cmp al, '>'
    je .no_value
    cmp al, ' '
    jbe .blank
    call capital
    call .store
    call get
    jnc .name
.no_value:
    call .zero
    call .zero
    jmp .end
.blank:                             ; NAME = VALUE, or the next name
    call get
    jc .no_value
    cmp al, ' '
    jbe .blank
    cmp al, '='
    je .value
    cmp al, '>'
    je .no_value
    call .zero
    call .zero
    jmp .name
.value:
    call .zero
.before:
    call get
    jc .last
    cmp al, ' '
    jbe .before
    mov ah, '>'                     ; what ends it
    cmp al, '"'
    je .quoted
    cmp al, 27h
    je .quoted
.plain:
    cmp al, '>'
    je .last
    cmp al, ' '
    jbe .ended
    call .character
    call get
    jnc .plain
    jmp .last
.quoted:
    mov ah, al
.inside:
    call get
    jc .last
    cmp al, ah
    je .ended
    call .character
    jmp .inside
.ended:
    call .zero
    jmp .next
.last:
    call .zero
.end:
    mov byte [di], 0
    ret
.character:
    cmp al, '&'
    jne .store
    push ax
    push cx
    push di
    call entity
    pop di
    pop cx
    pop dx
    mov ah, dh
    jmp .store
.zero:
    xor al, al
.store:
    cmp di, attributes+ATTRIBUTES-2
    jae .no
    stosb
.no:
    ret

attribute:                          ; SI = name. SI = its value, carry when it is not there
    mov dx, si
    mov di, attributes
.next:
    cmp byte [di], 0
    je .none
    mov si, dx
    push di
    call same_text
    pop di
    pushf
    call .behind
    popf
    je .found
    call .behind
    jmp .next
.found:
    mov si, di
    clc
    ret
.none:
    stc
    ret
.behind:
    push ax
    push cx
    call length_of
    add di, cx
    inc di
    pop cx
    pop ax
    ret

keep:                               ; AX = a copy of the text SI in the pool
    push di
    mov di, [pool_at]
    push di
.next:
    cmp di, pool+POOL_SIZE-VALUE_MOST-10
    jae .full
    lodsb
    stosb
    test al, al
    jnz .next
.kept:
    mov [pool_at], di
    pop ax
    pop di
    ret
.full:
    mov byte [di], 0
    inc di
    cmp di, pool+POOL_SIZE-VALUE_MOST-4
    jb .kept
    dec di
    jmp .kept

new_link:                           ; AL = kind. BX = its place, AL = its number for the text. Carry without room
    mov bx, [link_count]
    cmp bx, LINKS
    jae .none
    cmp word [pool_at], pool+POOL_SIZE-VALUE_MOST-10
    jae .none
    inc word [link_count]
    push bx
    call link_at
    mov [bx+LINK_.kind], al
    mov al, [form]
    mov [bx+LINK_.form], al
    mov word [bx+LINK_.line], 0FFFFh
    mov word [bx+LINK_.name], text_nothing
    mov word [bx+LINK_.value], text_nothing
    mov byte [bx+LINK_.ticked], 0
    pop ax
    inc ax
    clc
    ret
.none:
    stc
    ret

tag_title:
    mov byte [in_title], 1
    ret
tag_title_end:
    mov byte [in_title], 0
    ret
tag_heading:
    call blank_line
    or byte [style], S_HEADING
    ret
tag_heading_end:
    and byte [style], ~S_HEADING
    jmp blank_line
tag_bold:
    or byte [style], S_BOLD
    ret
tag_bold_end:
    and byte [style], ~S_BOLD
    ret
tag_break:
    mov byte [last_blank], 0
    jmp new_line
tag_rule:
    call break_line
    mov al, WIDTH_
    sub al, [indent]
    xor ah, ah
    mov cx, ax
    call sync
    mov al, 196
.next:
    call store
    loop .next
    mov byte [line_used], 1
    mov byte [last_blank], 0
    jmp new_line
tag_pre:
    call blank_line
    mov byte [pre], 1
    mov byte [pre_begins], 1
    ret
tag_pre_end:
    mov byte [pre], 0
    jmp blank_line

tag_quote:
    call blank_line
    mov al, 4
indent_by:                          ; AL columns, and the line that is still empty, too
    add al, [indent]
    cmp al, 40
    ja .done
    mov [indent], al
    jmp start_line
.done:
    ret
tag_quote_end:
    call blank_line
    mov al, 4
outdent_by:
    sub [indent], al
    jae start_line
    mov byte [indent], 0
    jmp start_line

tag_list:                           ; UL
    mov ax, 0FFFFh
    jmp list_begins
tag_numbers:                        ; OL
    xor ax, ax
list_begins:
    mov bx, [list_depth]
    push ax
    test bx, bx
    jnz .inside
    call blank_line
    jmp .open
.inside:
    call break_line
.open:
    pop ax
    cmp bx, LISTS
    jae indent_by.done
    inc word [list_depth]
    shl bx, 1
    mov [lists+bx], ax
    mov al, 4
    jmp indent_by
tag_list_end:
    call break_line
    cmp word [list_depth], 0
    je indent_by.done
    dec word [list_depth]
    mov al, 4
    call outdent_by
    cmp word [list_depth], 0
    jne indent_by.done
    jmp blank_line
tag_item:
    call break_line
    mov al, [indent]
    sub al, 4
    jae .room
    xor al, al
.room:
    mov cl, [indent]
    sub cl, al                      ; columns for the mark
    mov bx, [line_count]
    call line_at
    mov [bx+4], al
    call sync
    mov ax, 0FFFFh
    mov bx, [list_depth]
    dec bx
    js .mark
    shl bx, 1
    mov ax, [lists+bx]
    cmp ax, 0FFFFh
    je .mark
    inc ax
    mov [lists+bx], ax
.mark:
    mov di, number
    cmp ax, 0FFFFh
    jne .number
    mov ax, '* '
    stosw
    jmp .pad
.number:
    push cx
    call add_number
    pop cx
    mov ax, '. '
    stosw
.pad:
    mov byte [di], 0
    mov si, number
.next:
    lodsb
    test al, al
    jz .rest
    call store
    dec cl
    jnz .next
.rest:
    test cl, cl
    jle .done
    mov al, ' '
    call store
    dec cl
    jmp .rest
.done:
    mov byte [line_used], 1
    mov byte [last_blank], 0
    mov al, [indent]
    mov [column], al
    mov [first_column], al
    ret

tag_term:                           ; DL has DT and DD
    call break_line
    cmp byte [in_meaning], 1
    jne .done
    mov byte [in_meaning], 0
    mov al, 6
    jmp outdent_by
.done:
    ret
tag_meaning:
    call tag_term
    mov byte [in_meaning], 1
    mov al, 6
    jmp indent_by
tag_terms_end:
    call tag_term
    jmp blank_line

tag_link:
    mov si, name_name
    call attribute
    jc .address
    mov bx, [anchor_count]
    cmp bx, ANCHORS
    jae .address
    inc word [anchor_count]
    shl bx, 1
    shl bx, 1
    call keep
    mov [anchors+bx], ax
    mov ax, [line_count]
    mov [anchors+bx+2], ax
.address:
    mov si, name_href
    call attribute
    jc .done
    mov al, L_LINK
    call new_link
    jc .done
    mov [link], al
    mov byte [bx+LINK_.form], 0
    call keep
    mov [bx+LINK_.name], ax
    cmp byte [plain], 0
    je .done
    mov al, '['
    jmp put_letter
.done:
    ret
tag_link_end:
    cmp byte [link], 0
    je .done
    cmp byte [plain], 0
    je .end
    cmp word [word_size], 0         ; not alone behind a blank
    je .end
    mov al, ']'
    call put_letter
.end:
    mov byte [link], 0
.done:
    ret

tag_picture:
    mov si, name_alt
    call attribute
    jnc .text
    mov si, text_picture
.text:
    jmp put_words
put_words:                          ; SI, with blanks where lines may end
    lodsb
    test al, al
    jz .done
    push si
    call put_char
    pop si
    jmp put_words
.done:
    ret

tag_form:
    mov bl, [form_count]
    cmp bl, FORMS
    jae .done
    inc byte [form_count]
    mov al, [form_count]
    mov [form], al
    xor bh, bh
    shl bx, 1
    shl bx, 1
    mov word [forms+bx], text_nothing
    mov byte [forms+bx+2], 0
    mov si, name_action
    call attribute
    jc .method
    call keep
    mov [forms+bx], ax
.method:
    mov si, name_method
    call attribute
    jc .done
    mov al, [si]
    call capital
    cmp al, 'P'
    jne .done
    mov byte [forms+bx+2], 1
.done:
    ret
tag_form_end:
    mov byte [form], 0
    ret

tag_input:
    mov byte [kind], L_TEXT
    mov si, name_type
    call attribute
    jc .kind
    mov al, [si]
    call capital
    mov cl, L_SECRET
    cmp al, 'P'
    je .set
    mov cl, L_BOX
    cmp al, 'C'
    je .set
    mov cl, L_SEND
    cmp al, 'S'
    je .set
    mov cl, L_HIDDEN
    cmp al, 'H'
    je .set
    cmp al, 'R'                     ; RESET and RADIO
    je .done
    jmp .kind
.set:
    mov [kind], cl
.kind:
    mov al, [kind]
    call new_link
    jc .done
    mov [link_new], al
    mov si, name_name
    call attribute
    jc .value
    call keep
    mov [bx+LINK_.name], ax
.value:
    mov cl, [kind]
    mov si, name_value
    call attribute
    jnc .has_value
    mov si, text_on
    cmp cl, L_BOX
    je .has_value
    mov si, text_send
    cmp cl, L_SEND
    je .has_value
    mov si, text_nothing
.has_value:
    cmp cl, L_SECRET
    ja .fixed
    push bx                         ; room to type
    mov di, [pool_at]
    mov [bx+LINK_.value], di
    lea ax, [di+VALUE_MOST+1]
    mov [pool_at], ax
    mov cx, VALUE_MOST
.copy:
    lodsb
    stosb
    test al, al
    jz .copied
    loop .copy
    mov byte [di], 0
.copied:
    pop bx
    mov cx, 20
    mov si, name_size
    call attribute
    jc .field
    push bx
    call read_number
    pop bx
    mov cx, ax
    cmp cx, 1
    jae .least
    mov cx, 20
.least:
    cmp cx, 60
    jbe .field
    mov cx, 60
.field:
    mov ah, 4
    jmp put_field
.done:
    ret
.fixed:
    call keep
    mov [bx+LINK_.value], ax
    cmp cl, L_HIDDEN
    je .done
    cmp cl, L_BOX
    je .box
    push word [style]
    mov cl, [link_new]              ; a button
    mov [link], cl
    push ax
    mov al, '['
    call put_letter
    mov al, 255
    call put_letter
    pop si
    call put_text
    mov al, 255
    call put_letter
    mov al, ']'
    call put_letter
    mov byte [link], 0
    pop ax
    ret
.box:
    mov si, name_checked
    call attribute
    jc .unticked
    mov byte [bx+LINK_.ticked], 1
.unticked:
    mov cx, 3
    mov ah, 5

put_field:                          ; AH = code, link [link_new] at BX, CX columns
    push cx
    push ax
    push bx
    call begin_word
    pop bx
    mov ax, [line_count]
    mov [bx+LINK_.line], ax
    mov ax, [text_at]
    mov [bx+LINK_.offset], ax
    pop ax
    mov al, ah
    call store
    mov al, [link_new]
    call store
    pop cx
    cmp ah, 5
    je .box
    mov al, cl
    call store
.box:
    jmp word_grows

tag_area:                           ; TEXTAREA: one line here
    mov byte [kind], L_TEXT
    call tag_input.kind
    mov byte [in_title], 2          ; what is in it does not matter
    ret
tag_area_end:
    mov byte [in_title], 0
    ret

; ---- The screen ----

paint:                              ; everything
    call paint_page
    mov byte [status_text], 0
paint_frame:
%ifdef WINDOW
    call vk_desk
    call title_text
    xor dx, dx
    mov bh, [vk_last_row]
    inc bh
    mov bl, 80
    call vk_window
    mov di, buttons
    mov dx, 1*256+2
.button:
    mov cx, [di]
    jcxz .buttons
    lea si, [di+2]
    call vk_button
    mov di, si
.end:
    cmp byte [di], 0
    lea di, [di+1]
    jne .end
    jmp .button
.buttons:
    call line_text
    mov dx, 2*256+1
    mov al, VK_GREY
    push si
    push dx
    mov bx, 1*256+WIDTH_
    mov cx, VK_GREY*256+' '
    call vk_fill
    pop dx
    pop si
    call vk_print
    mov si, cells
    mov dh, [first_row]
    mov dl, 1
    mov bh, [rows]
    mov bl, WIDTH_
    call vk_cells
    mov cx, CLICK_PAGE
    jmp vk_zone
%else
    call title_text
    xor dh, dh
    call bar
    call line_text
    mov dh, 24
    call bar
    mov es, [video]
    mov si, cells
    mov di, 160
    mov dl, 23
.row:
    mov al, ' '
    mov ah, [colours]
    stosw
    mov cx, WIDTH_
    rep movsw
    mov al, ' '
    stosw
    dec dl
    jnz .row
    push cs
    pop es
    ret

bar:                                ; the text SI in row DH
    mov es, [video]
    mov al, 160
    mul dh
    mov di, ax
    mov ah, 70h
    mov al, ' '
    stosw
    mov cx, 79
.next:
    mov al, [si]
    test al, al
    jz .blank
    inc si
    jmp .put
.blank:
    mov al, ' '
.put:
    stosw
    loop .next
    push cs
    pop es
    ret
%endif

title_text:                         ; SI = 'Mozaika - ' and the title of the page
    mov di, words
    mov si, text_name
    call copy_text
    mov si, title
    cmp byte [si], 0
    jne .copy
    mov si, address
.copy:
    call copy_cut
    mov si, words
    ret

line_text:                          ; SI = what to say: how loading goes on, where the link leads, or the keys
    mov si, status_text
    cmp byte [si], 0
    jne .done
    mov bx, [current]
    call link_at
    mov si, text_keys
    jc .done
    mov al, [bx+LINK_.kind]
    mov si, text_type_here
    cmp al, L_SECRET
    jbe .maybe
    mov si, text_press
    ret
.maybe:
    cmp al, L_LINK
    jne .done
    mov di, words
    mov si, text_to
    call copy_text
    mov si, [bx+LINK_.name]
    call copy_cut
    mov si, words
.done:
    ret

copy_cut:                           ; SI to DI, not longer than a row
    lodsb
    stosb
    test al, al
    jz .done
    cmp di, words+76
    jb copy_cut
    mov byte [di], 0
.done:
    ret

status:                             ; shows the text SI
    mov di, status_text
    call copy_text
    jmp paint_frame

status_received:
    mov di, status_text
    mov si, msg_received
    call copy_text
    mov ax, [received]
    mov dx, [received+2]
    call add_kib
    mov ax, [expected_size]
    mov dx, [expected_size+2]
    mov cx, ax
    or cx, dx
    jz .end
    mov si, text_of
    call copy_text
    mov ax, [expected_size]
    mov dx, [expected_size+2]
    call add_kib
.end:
    mov si, text_kib
    call copy_text
    jmp paint_frame

add_kib:                            ; DX:AX bytes
    mov cx, 10
.shift:
    shr dx, 1
    rcr ax, 1
    loop .shift

add_number:                         ; AX to DI
    push bx
    push cx
    push dx
    mov bx, 10
    xor cx, cx
.digit:
    xor dx, dx
    div bx
    push dx
    inc cx
    test ax, ax
    jnz .digit
.show:
    pop ax
    add al, '0'
    stosb
    loop .show
    mov byte [di], 0
    pop dx
    pop cx
    pop bx
    ret

paint_page:                         ; into `cells`
    mov di, cells
    mov cx, WIDTH_*ROWS_MOST
    mov ah, [colours]
    mov al, ' '
    rep stosw
    mov di, cell_links
    mov cx, WIDTH_*ROWS_MOST
    xor al, al
    rep stosb
    xor cx, cx
.row:
    cmp cl, [rows]
    jae .done
    mov bx, [top]
    add bx, cx
    cmp bx, [line_count]
    jae .done
    push cx
    call paint_line
    pop cx
    inc cx
    jmp .row
.done:
    ret

paint_line:                         ; line BX in row CL
    mov al, WIDTH_
    mul cl
    mov di, ax                      ; number of the cell
    add ax, WIDTH_
    mov [row_end], ax
    call line_at
    mov si, [bx]
    mov al, [bx+2]
    mov [paint_style], al
    mov al, [bx+3]
    mov [paint_link], al
    mov al, [bx+4]
    xor ah, ah
    add di, ax
    call colour
.next:
    push es
    mov es, [text_seg]
    mov al, [es:si]
    mov dx, [es:si+1]
    pop es
    inc si
    cmp al, 32
    jae .letter
    cmp al, 2
    jb .done
    inc si
    cmp al, 3
    jb .style
    je .link
    cmp al, 5
    je .box
    inc si
    mov cl, dh                      ; a field: the end of what is in it
    xor ch, ch
    mov [paint_link], dl
    call colour_field
    push si
    push di
    mov bl, dl
    xor bh, bh
    dec bx
    call link_at
    mov al, [bx+LINK_.kind]
    mov [kind], al
    mov di, [bx+LINK_.value]
    push cx
    call length_of
    mov ax, cx
    pop cx
    mov si, di
    pop di
    inc ax                          ; and the place of the next letter
    sub ax, cx
    jbe .short
    add si, ax
.short:
    lodsb
    test al, al
    jnz .shown
    dec si
    mov al, '_'
    jmp .put
.shown:
    cmp byte [kind], L_SECRET
    jne .put
    mov al, '*'
.put:
    call .cell
    loop .short
    pop si
    mov byte [paint_link], 0
    call colour
    jmp .next
.box:
    mov [paint_link], dl
    call colour_field
    mov bl, dl
    xor bh, bh
    dec bx
    call link_at
    mov al, '['
    call .cell
    mov al, ' '
    cmp byte [bx+LINK_.ticked], 0
    je .unticked
    mov al, 'X'
.unticked:
    call .cell
    mov al, ']'
    call .cell
    mov byte [paint_link], 0
    call colour
    jmp .next
.style:
    mov [paint_style], dl
    call colour
    jmp .next
.link:
    mov [paint_link], dl
    call colour
    jmp .next
.letter:
    cmp al, 255
    jne .visible
    mov al, ' '
.visible:
    call .cell
    jmp .next
.done:
    ret
.cell:                              ; AL
    cmp di, [row_end]
    jae .done
    push bx
    mov bx, di
    mov ah, [paint_link]
    mov [cell_links+bx], ah
    shl bx, 1
    mov ah, [paint_colour]
    mov [cells+bx], ax
    pop bx
    inc di
    ret

colour_field:
    push bx
    mov bx, colours+5
    jmp colour.look
colour:                             ; [paint_colour] for the style and the link
    push bx
    mov bx, colours+3
    cmp byte [paint_link], 0
    jne .look
    mov bx, colours
    test byte [paint_style], S_BOLD
    jz .heading
    mov bx, colours+2
.heading:
    test byte [paint_style], S_HEADING
    jz .set
    mov bx, colours+1
    jmp .set
.look:                              ; is it the one that Enter opens?
    push ax
    mov al, [paint_link]
    xor ah, ah
    dec ax
    cmp ax, [current]
    pop ax
    jne .set
    mov bx, colours+4
.set:
    mov bl, [bx]
    mov [paint_colour], bl
    pop bx
    ret

%ifdef WINDOW

screen_start:
    mov byte [first_row], 3
    mov al, [vk_last_row]
    sub al, 3
    mov [rows], al
    cmp byte [vk_kind], 2           ; without colours links need brackets
    jae .done
    mov byte [plain], 1
.done:
    ret

key:                                ; AL = character and AH = 0, or AL = 0 and AH = scan code
    mov cx, 1
    call vk_event
    jnc .there
    call tcp_poll
    jmp key
.there:
    mov [click_at], dx
    cmp ah, 1
    jne .done
    mov ah, al
    xor al, al
.done:
    ret

tcp_idle:                           ; carry when Esc was pressed
    mov cx, 1
    call vk_event
    jc .none
    cmp ax, K_ESC
    jne .none
    stc
    ret
.none:
    clc
    ret

ask:                                ; SI = question, DI = answer. Carry when there is none
    jmp vk_ask
message:                            ; SI
    mov di, said
    call copy_text
    call paint_page
    call paint_frame
    mov si, said
    jmp vk_message
confirm:
    jmp vk_confirm

colours     db VK_PAPER, VK_RED, VK_PAPER, VK_BLUE, VK_INK, VK_STATUS
buttons     dw K_ENTER
            db ' Open ', 0
            dw 100h+4Bh
            db ' Back ', 0
            dw 100h+SCAN_F2
            db ' Address F2 ', 0
            dw 100h+SCAN_F5
            db ' Again F5 ', 0
            dw 100h+SCAN_F3
            db ' Save F3 ', 0
            dw 100h+SCAN_F4
            db ' Load link F4 ', 0
            dw 100h+SCAN_F1
            db ' Help F1 ', 0
            dw 0

%else

screen_start:
    mov byte [rows], 23
    mov byte [first_row], 1
    mov word [video], 0B800h
    mov ah, 0Fh
    int 10h
    cmp al, 7
    je .mono
    mov ax, 3
    int 10h
    jmp .cursor
.mono:
    mov byte [mono], 1
    mov word [video], 0B000h
    mov ax, 7
    int 10h
    mov si, colours_mono
    mov di, colours
    mov cx, 6
    rep movsb
.cursor:
    mov ah, 1                       ; none
    mov cx, 2000h
    int 10h
    ret

key:
    mov ah, 1
    int 16h
    jnz .there
    call tcp_poll
    hlt
    jmp key
.there:
    xor ah, ah
    int 16h
    cmp ah, 4                       ; that looks like a click
    jne .done
    xor ah, ah
.done:
    ret

tcp_idle:
    mov ah, 1
    int 16h
    jz .none
    xor ah, ah
    int 16h
    cmp al, K_ESC
    jne tcp_idle
    stc
    ret
.none:
    hlt
    clc
    ret

message:                            ; SI, and waits for a key
    mov di, status_text
    call copy_text
    mov si, text_any_key
    call copy_text
    call paint_page
    call paint_frame
    call key
    mov byte [status_text], 0
    ret

confirm:                            ; AL = 'Y' or something else
    mov di, status_text
    call copy_text
    mov si, text_yes
    call copy_text
    call paint_frame
    call key
    call capital
    mov byte [status_text], 0
    ret

ask:                                ; SI = question, DI = answer, up to 60 letters
    mov [answer], di
    mov [question], si
.again:
    mov di, status_text
    mov si, [question]
    call copy_text
    mov si, [answer]
    call copy_text
    mov ax, '_'
    stosw
    call paint_frame
    call key
    mov di, [answer]
    call length_of
    add di, cx
    cmp al, K_ESC
    je .no
    cmp al, K_ENTER
    je .yes
    cmp al, K_BACK
    je .rub
    cmp al, ' '
    jb .again
    cmp cx, 60
    jae .again
    stosb
    mov byte [di], 0
    jmp .again
.rub:
    jcxz .again
    mov byte [di-1], 0
    jmp .again
.no:
    mov byte [status_text], 0
    stc
    ret
.yes:
    mov byte [status_text], 0
    clc
    ret

colours     db 07h, 0Eh, 0Fh, 0Bh, 70h, 1Fh
colours_mono db 07h, 0Fh, 0Fh, 01h, 70h, 0Fh
text_any_key db '  Press a key.', 0
text_yes    db '  Y or N', 0

%endif

; ---- Texts ----

copy_text:                          ; SI to DI, which is at the zero then
    lodsb
    stosb
    test al, al
    jnz copy_text
    dec di
    ret

length_of:                          ; CX = letters at DI. Keeps the others
    push ax
    push di
    mov cx, 0FFFFh
    xor al, al
    repne scasb
    not cx
    dec cx
    pop di
    pop ax
    ret

same_text:                          ; SI and DI: zero flag. Changes AL, SI and DI
    lodsb
    scasb
    jne .done
    test al, al
    jnz same_text
.done:
    ret

begins:                             ; does SI begin with the CX letters at DI? Zero flag, without regard to case
    lodsb
    call capital
    mov ah, al
    mov al, [di]
    inc di
    call capital
    cmp al, ah
    jne .done
    loop begins
    xor al, al
.done:
    ret

skip_blanks:
    lodsb
    cmp al, ' '
    je skip_blanks
    dec si
    ret

capital:
    cmp al, 'a'
    jb .done
    cmp al, 'z'
    ja .done
    sub al, 32
.done:
    ret

to_text:                            ; DX = text up to $. SI = the same up to a zero
    mov si, dx
    mov di, words
.next:
    lodsb
    cmp al, 13
    je .end
    cmp al, '$'
    je .end
    stosb
    jmp .next
.end:
    mov byte [di], 0
    mov si, words
    ret

%include "tcp.inc"
%ifdef SHOW
    dw stack_top
%endif

; key, routine. Without a character the high byte is the scan code
commands    dw K_ESC, quit, K_ENTER, open_link, K_TAB, tab_next, 0F00h, tab_back, K_BACK, go_back, 4B00h, go_back
            dw 4D00h, open_link, 5000h, line_down, 4800h, line_up, 5100h, page_down, 4900h, page_up, ' ', page_down
            dw 4700h, page_home, 4F00h, page_end, SCAN_F1 << 8, help, SCAN_F2 << 8, ask_address, 'G', ask_address
            dw SCAN_F3 << 8, save_page, 'S', save_page, SCAN_F4 << 8, download, 'L', download
            dw SCAN_F5 << 8, reload, 'R', reload
%ifdef WINDOW
            dw CLICK_PAGE, click
%endif
            dw 0

tags        dw .title, tag_title, .title+7, tag_title_end
            dw .h1, tag_heading, .h2, tag_heading, .h3, tag_heading, .h4, tag_heading, .h5, tag_heading, .h6, tag_heading
            dw .h1e, tag_heading_end, .h2e, tag_heading_end, .h3e, tag_heading_end, .h4e, tag_heading_end
            dw .h5e, tag_heading_end, .h6e, tag_heading_end
            dw .p, blank_line, .br, tag_break, .hr, tag_rule, .pre, tag_pre, .pre_e, tag_pre_end
            dw .b, tag_bold, .be, tag_bold_end, .strong, tag_bold, .strong_e, tag_bold_end
            dw .em, tag_bold, .em_e, tag_bold_end, .i, tag_bold, .ie, tag_bold_end
            dw .a, tag_link, .ae, tag_link_end, .ul, tag_list, .ul_e, tag_list_end, .ol, tag_numbers, .ol_e, tag_list_end
            dw .menu, tag_list, .menu_e, tag_list_end, .dir, tag_list, .dir_e, tag_list_end, .li, tag_item
            dw .dl, blank_line, .dl_e, tag_terms_end, .dt, tag_term, .dd, tag_meaning
            dw .quote, tag_quote, .quote_e, tag_quote_end, .img, tag_picture
            dw .form, tag_form, .form_e, tag_form_end, .input, tag_input, .area, tag_area, .area_e, tag_area_end
            dw .address, blank_line, .address_e, blank_line, .center, break_line, .center_e, break_line
            dw 0
.title      db 'TITLE', 0
            db 0
            db '/TITLE', 0
.h1         db 'H1', 0
.h2         db 'H2', 0
.h3         db 'H3', 0
.h4         db 'H4', 0
.h5         db 'H5', 0
.h6         db 'H6', 0
.h1e        db '/H1', 0
.h2e        db '/H2', 0
.h3e        db '/H3', 0
.h4e        db '/H4', 0
.h5e        db '/H5', 0
.h6e        db '/H6', 0
.p          db 'P', 0
.br         db 'BR', 0
.hr         db 'HR', 0
.pre        db 'PRE', 0
.pre_e      db '/PRE', 0
.b          db 'B', 0
.be         db '/B', 0
.strong     db 'STRONG', 0
.strong_e   db '/STRONG', 0
.em         db 'EM', 0
.em_e       db '/EM', 0
.i          db 'I', 0
.ie         db '/I', 0
.a          db 'A', 0
.ae         db '/A', 0
.ul         db 'UL', 0
.ul_e       db '/UL', 0
.ol         db 'OL', 0
.ol_e       db '/OL', 0
.menu       db 'MENU', 0
.menu_e     db '/MENU', 0
.dir        db 'DIR', 0
.dir_e      db '/DIR', 0
.li         db 'LI', 0
.dl         db 'DL', 0
.dl_e       db '/DL', 0
.dt         db 'DT', 0
.dd         db 'DD', 0
.quote      db 'BLOCKQUOTE', 0
.quote_e    db '/BLOCKQUOTE', 0
.img        db 'IMG', 0
.form       db 'FORM', 0
.form_e     db '/FORM', 0
.input      db 'INPUT', 0
.area       db 'TEXTAREA', 0
.area_e     db '/TEXTAREA', 0
.address    db 'ADDRESS', 0
.address_e  db '/ADDRESS', 0
.center     db 'CENTER', 0
.center_e   db '/CENTER', 0

entities    db 'lt', 0, 0, 0, '<', 'gt', 0, 0, 0, '>', 'amp', 0, 0, '&', 'quot', 0, '"', 'nbsp', 0, 255, 0
name_name   db 'NAME', 0
name_href   db 'HREF', 0
name_alt    db 'ALT', 0
name_action db 'ACTION', 0
name_method db 'METHOD', 0
name_type   db 'TYPE', 0
name_value  db 'VALUE', 0
name_size   db 'SIZE', 0
name_checked db 'CHECKED', 0
text_nothing db 0
text_on     db 'on', 0
text_send   db 'Send', 0
text_picture db '[picture]', 0
text_about  db 'about:', 0
text_http   db 'http://', 0
text_get    db 'GET ', 0
text_post   db 'POST ', 0
text_version db ' '
text_get_version db 'HTTP/1.0', 13, 10, 'User-Agent: Mozaika/1.0', 0
text_form   db 13, 10, 'Content-Type: application/x-www-form-urlencoded', 13, 10, 'Content-Length: ', 0
text_end    db 13, 10, 13, 10, 0
text_type   db 'Content-Type:'
text_length db 'Content-Length:'
text_location db 'Location:'
text_html   db 'text/html'
text_name   db 'Mozaika - ', 0
text_keys   db 'Enter open  Backspace back  F2 address  F3 save  F5 again  F1 help  Esc exit', 0
text_type_here db 'Type here. Tab goes on.', 0
text_press  db 'Press Enter', 0
text_to     db 'To ', 0
text_of     db ' of ', 0
text_kib    db ' KB. Esc stops', 0
msg_memory  db 'There is not enough memory for Mozaika.', 13, 10, '$'
msg_calling db 'Calling the other computer. Esc stops', 0
msg_received db 'Loading: ', 0
msg_drawing db 'Drawing the page', 0
msg_strange db 'Mozaika cannot go there.', 0
msg_choose  db 'Choose a link first.', 0
msg_no_file db 'There is no such file.', 0
msg_no_network db 'The network is not running. Start it first, for example: NET 5', 0
msg_not_address db 'An address has four numbers, for example 192.168.1.10', 0
msg_was_stopped db 'Stopped.', 0
msg_no_answer db 'The other computer ended without an answer.', 0
msg_cut     db 'Not everything of this page arrived.', 0
msg_cut_file db 'Not everything arrived. The file is not complete.', 0
msg_saved   db 'Saved.', 0
msg_not_saved db 'It could not be saved. Is the disk full or protected?', 0
msg_too_long db 'That is too long for this form.', 0
question_address db 'Address: ', 0
question_place db 'Save as: ', 0
question_there db 'It is there already. Replace it?', 0

page_about  db '<TITLE>Welcome</TITLE><H1>Mozaika</H1>'
            db 'This program shows pages of the web: texts with links to other pages, on any computer of the network.'
            db '<P>Press <B>F2</B> and type the address of a computer that has a web server, for example <B>192.168.1.10</B>. '
            db 'A page on your own disk works, too: <B>C:\WEB\INDEX.HTM</B>.'
            db '<H2>Keys</H2><DL>'
            db '<DT>Down, Up, Tab<DD>the next link, or the one before'
            db '<DT>Enter<DD>opens it, or presses a button'
            db '<DT>Backspace, Left<DD>back to the page before'
            db '<DT>PgDn, PgUp, Home, End<DD>through a long page'
            db '<DT>F2 or G<DD>another address'
            db '<DT>F3 or S<DD>saves this page as it came'
            db '<DT>F4 or L<DD>saves what the link leads to'
            db '<DT>F5 or R<DD>loads the page again'
            db '<DT>Esc<DD>ends</DL>'
            db '<H2>Your own pages</H2>'
            db 'Write them with EDIT into the directory C:\WEB, the first one is INDEX.HTM. '
            db 'WEBSRV shows them to the others. The Network floppy brings an example.'
page_about_end:

section .bss
bss_start:
page_seg    resw 1
page_most   resw 1
page_size   resw 1
text_seg    resw 1
text_most   resw 1
text_at     resw 1
network     resb 1
is_html     resb 1
rows        resb 1
first_row   resb 1
plain       resb 1                  ; links have brackets
mono        resb 1
video       resw 1
click_at    resw 1
question    resw 1
answer      resw 1
current     resw 1                  ; link, or -1
top         resw 1                  ; first line on the screen
before_top  resw 1
history_count resw 1
save_mode   resb 1                  ; 1: save what the link leads to
save_file   resb 1                  ; 1: into `place`, 2: it is open
save_failed resb 1
save_handle resw 1
redirect    resb 1
redirects   resb 1
post        resb 1
cut         resb 1
path        resw 1
root        resw 1
wish        resw 1
phase       resb 1                  ; 0 headers, 1 a page, 2 a file, 3 nothing more
kind_known  resb 1
header_size resw 1
header_lines resw 1
code        resw 1
received    resd 1
told        resw 1
expected_size resd 1
pressed     resw 1
form        resb 1                  ; from 1 on, 0 is none
form_count  resb 1
kind        resb 1
link_new    resb 1
link_count  resw 1
line_count  resw 1
anchor_count resw 1
pool_at     resw 1
title_size  resw 1
style       resw 1
link        resb 1
style_written resb 1
link_written resb 1
pre         resb 1
pre_begins  resb 1
in_title    resb 1                  ; 2: what comes is not shown
in_meaning  resb 1
indent      resb 1
column      resb 1
first_column resb 1
line_used   resb 1
last_blank  resb 1
blank       resb 1                  ; one is due before the next word
full        resb 1
word_size   resw 1
word_at     resw 1
word_column resb 1
word_style  resb 1
word_link   resb 1
list_depth  resw 1
lists       resw LISTS
row_end     resw 1
paint_style resb 1
paint_link  resb 1
paint_colour resb 1
number      resb 10
tag_name    resb 14
title       resb 64
place       resb 80
status_text resb 160
said        resb 160
typed       resb URL_SIZE
words       resb URL_SIZE+60
target      resb URL_SIZE+4
address     resb URL_SIZE+4
before      resb URL_SIZE+4
fragment    resb URL_SIZE+4
location    resb URL_SIZE+4
header      resb URL_SIZE+24
forms       resd FORMS
anchors     resd ANCHORS
links       resb LINKS*LINK__size
history     resb HISTORY*HISTORY_SIZE
attributes  resb ATTRIBUTES
body        resb BODY_SIZE
send_out    resb BODY_SIZE+URL_SIZE+200
cells       resw WIDTH_*ROWS_MOST
cell_links  resb WIDTH_*ROWS_MOST
line_table  resb LINES*LINE_SIZE
pool        resb POOL_SIZE
            resb 700
stack_top:
