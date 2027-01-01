; DATEBOOK for Vikna: what has to be done, and when. Vikna itself beeps when it is time. By MidSoft, 1991.
; DATEBOOK.TXT next to this program has one line for each entry, in the order of time: "1993-05-14 12:30 Bread".
; Entries without a time have --:-- there and stay quiet.
; Build with: nasm -f bin datebook.asm -o DATEBOOK.COM

cpu 8086
org 100h
%include "vikna.inc"

DAY         equ 400h        ; what clicks mean: days, then lines at the right
LINE        equ 440h
DATE        equ 10          ; letters in a date
FULL        equ 16          ; and in a date with a time
ROWS        equ 15          ; entries that are shown
TEXT_SIZE   equ 8192
ENTRY_SIZE  equ 80

start:
    mov ah, 2Ah
    int 21h
    mov [year], cx
    mov [month], dh
    mov [day], dl
    mov si, file_name
    mov di, path
    call find_settings
    call load
main:
    call draw
.next:
    call vk_wait
    mov cx, ax
    cmp cx, LINE
    jae .line
    cmp cx, DAY
    jae .day
    cmp cx, 200h
    jae main
    cmp cx, 'a'
    jb .search
    cmp cx, 'z'
    ja .search
    sub cx, 32
.search:
    mov di, keys
.key:
    cmp word [di], 0
    je main
    cmp cx, [di]
    je .do
    add di, 4
    jmp .key
.do:
    call [di+2]
    jmp main
.day:
    sub cx, DAY
    mov [day], cl
    mov byte [chosen], 0
    jmp main
.line:
    sub cx, LINE
    mov [chosen], cl
    jmp main

keys        dw 27, quit, 14Bh, day_before, 14Dh, day_after, 148h, week_before, 150h, week_after
            dw 149h, month_before, 151h, month_after, 9, next_entry, 'N', new, 13, new, 'E', change
            dw 'D', delete, 153h, delete, 'T', today
            dw 0

quit:
    mov ax, 4C00h
    int 21h

; ---- Days ----

today:
    mov ah, 2Ah
    int 21h
    mov [year], cx
    mov [month], dh
    mov [day], dl
    jmp first_entry
day_before:
    mov al, -1
    jmp move_day
day_after:
    mov al, 1
    jmp move_day
week_before:
    mov al, -7
    jmp move_day
week_after:
    mov al, 7
move_day:
    add al, [day]
    cmp al, 1
    jge .not_before
    push ax
    call month_before
    call month_days
    pop ax
    add al, cl
    jmp .set
.not_before:
    call month_days
    cmp al, cl
    jle .set
    sub al, cl
    push ax
    call month_after
    pop ax
.set:
    mov [day], al
first_entry:
    mov byte [chosen], 0
    ret

month_before:
    dec byte [month]
    jnz fit_day
    mov byte [month], 12
    dec word [year]
    cmp word [year], 1980
    jae fit_day
    mov word [year], 1980
    mov byte [month], 1
    jmp fit_day
month_after:
    inc byte [month]
    cmp byte [month], 12
    jbe fit_day
    mov byte [month], 1
    inc word [year]
fit_day:                    ; there is no 31st of June
    call month_days
    cmp [day], cl
    jbe first_entry
    mov [day], cl
    jmp first_entry

month_days:                 ; CL = days of the month. Keeps the rest.
    push bx
    mov bl, [month]
    xor bh, bh
    mov cl, [lengths-1+bx]
    cmp bl, 2
    jne .done
    test byte [year], 3     ; right from 1901 to 2099
    jnz .done
    inc cx
.done:
    pop bx
    ret
lengths     db 31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31

weekday:                    ; AX = day of the week of the first of the month, 0 = Monday
    mov ax, [year]
    sub ax, 1980            ; the first of January 1980 was a Tuesday
    mov bx, ax
    add bx, 3
    shr bx, 1
    shr bx, 1
    add ax, bx              ; one more for each leap year that is over
    inc ax
    mov dl, [month]
    push word [month]
.month:
    dec dl
    jz .done
    mov [month], dl
    call month_days
    xor ch, ch
    add ax, cx
    jmp .month
.done:
    pop word [month]
    xor dx, dx
    mov bx, 7
    div bx
    mov ax, dx
    ret

; ---- The file ----

load:
    mov byte [text], 0
    mov word [text_end], text
    mov dx, path
    mov ax, 3D00h
    int 21h
    jc .done
    mov bx, ax
    mov dx, text
    mov cx, TEXT_SIZE-ENTRY_SIZE-4
    mov ah, 3Fh
    int 21h
    jnc .read
    xor ax, ax
.read:
    mov si, ax
    add si, text
    mov ah, 3Eh
    int 21h
    cmp si, text
    je .end
    cmp byte [si-1], 10     ; written with EDIT, without an end of the last line
    je .end
    mov word [si], 0A0Dh
    inc si
    inc si
.end:
    mov byte [si], 0
    mov [text_end], si
.done:
    ret

save:
    mov dx, path
    xor cx, cx
    mov ah, 3Ch
    int 21h
    jc .failed
    mov bx, ax
    mov dx, text
    mov cx, [text_end]
    sub cx, dx
    mov ah, 40h
    int 21h
    pushf
    push ax
    mov ah, 3Eh
    int 21h
    pop ax
    popf
    jc .failed
    cmp ax, cx
    jae .done
.failed:
    mov si, text_failed
    call vk_message
.done:
    ret

make_date:                  ; the chosen day as it is in the file, to DI, which goes on behind it
    mov ax, [year]
    xor dx, dx
    mov cx, 100
    div cx
    push dx
    call vk_two
    pop ax
    call vk_two
    mov al, '-'
    stosb
    mov al, [month]
    call vk_two
    mov al, '-'
    stosb
    mov al, [day]
    jmp vk_two

next_of_day:                ; SI = a line: the next one of the day in `date`, or carry. Keeps the rest.
    push cx
    push di
.line:
    cmp byte [si], 0
    je .none
    mov di, date
    mov cx, DATE
    push si
    repe cmpsb
    pop si
    je .done                ; without carry
    call skip_line
    jmp .line
.none:
    stc
.done:
    pop di
    pop cx
    ret

count_days:                 ; `used` = 1 for each day of the month that has an entry. Keeps all.
    push ax
    push bx
    push cx
    push si
    push di
    mov di, used
    mov cx, 16
    xor ax, ax
    rep stosw
    mov si, text
.line:
    cmp byte [si], 0
    je .done
    push si
    mov di, date
    mov cx, DATE-2
    repe cmpsb
    jne .other
    lodsw                   ; the two digits
    sub ax, 3030h
    xchg al, ah
    aad
    cmp al, 32
    jae .other
    mov bl, al
    xor bh, bh
    mov byte [used+bx], 1
.other:
    pop si
    call skip_line
    jmp .line
.done:
    pop di
    pop si
    pop cx
    pop bx
    pop ax
    ret

skip_line:                  ; SI = the next line
    push ax
.letter:
    lodsb
    test al, al
    jz .end
    cmp al, 10
    jne .letter
    jmp .done
.end:
    dec si
.done:
    pop ax
    ret

find_chosen:                ; SI = the chosen entry, or carry
    mov di, date
    call make_date
    mov si, text
    mov cl, [chosen]
.next:
    call next_of_day
    jc .done
    test cl, cl
    jz .done
    dec cl
    call skip_line
    jmp .next
.done:
    ret

next_entry:
    inc byte [chosen]
    call find_chosen
    jnc .done
    mov byte [chosen], 0
.done:
    ret

new:
    mov byte [answer], 0
    mov si, ask_entry
    mov di, answer
    call vk_ask
    jc .done
    cmp byte [answer], 0
    je .done
    call insert
    call save
.done:
    ret

change:
    call find_chosen
    jc new.done
    push si
    add si, DATE+1
    cmp word [si], '--'
    jne .timed
    add si, FULL-DATE
.timed:
    mov di, answer
.letter:
    lodsb
    cmp al, 13
    jbe .there
    stosb
    cmp di, answer+50
    jb .letter
.there:
    mov byte [di], 0
    mov si, ask_entry
    mov di, answer
    call vk_ask
    pop si
    jc new.done
    call remove
    cmp byte [answer], 0
    je .save
    call insert
.save:
    jmp save

delete:
    call find_chosen
    jc new.done
    push si
    mov si, ask_delete
    call vk_confirm
    pop si
    cmp al, 'Y'
    jne new.done
    call remove
    mov byte [chosen], 0
    jmp save

remove:                     ; the line at SI
    mov di, si
    call skip_line
    mov cx, [text_end]
    sub cx, si
    inc cx
    rep movsb
    dec di
    mov [text_end], di
    ret

insert:                     ; `answer` as an entry of the chosen day, in its place
    mov ax, [text_end]
    cmp ax, text+TEXT_SIZE-ENTRY_SIZE-4
    mov si, text_full
    jb .room
    jmp vk_message
.room:
    mov di, entry
    call make_date
    mov al, ' '
    stosb
    mov si, answer
    call read_time
    jc .no_time
    mov al, ch
    call vk_two
    mov al, ':'
    stosb
    mov al, cl
    call vk_two
    jmp .text
.no_time:
    mov ax, '--'
    stosw
    mov al, ':'
    stosb
    mov ax, '--'
    stosw
    mov si, answer
.text:
    mov al, ' '
    stosb
.spaces:
    lodsb
    cmp al, ' '
    je .spaces
    dec si
    call vk_add
    mov ax, 0A0Dh
    stosw
    mov cx, di
    sub cx, entry
    mov si, text            ; before the first that is later
.find:
    cmp byte [si], 0
    je .here
    push cx
    push si
    mov di, entry
    mov cx, FULL
    repe cmpsb
    pop si
    pop cx
    ja .here
    call skip_line
    jmp .find
.here:
    mov dx, si
    mov si, [text_end]      ; the rest moves down
    mov di, si
    add di, cx
    mov [text_end], di
    push cx
    mov cx, si
    sub cx, dx
    inc cx
    std
    rep movsb
    cld
    pop cx
    mov di, dx
    mov si, entry
    rep movsb
    ret

read_time:                  ; SI = text: CH = hour, CL = minute, SI behind them. Carry when there is no time.
    xor ax, ax
    xor cx, cx
    lodsb
    call .digit
    jc .none
    mov ch, al
    lodsb
    cmp al, ':'
    je .minutes
    call .digit
    jc .none
    xchg al, ch
    mov ah, 10
    mul ah
    add ch, al
    lodsb
    cmp al, ':'
    jne .none
.minutes:
    cmp ch, 24
    jae .none
    lodsb
    call .digit
    jc .none
    mov ah, 10
    mul ah
    mov cl, al
    lodsb
    call .digit
    jc .none
    add cl, al
    cmp cl, 60
    jae .none
    clc
    ret
.none:
    stc
    ret
.digit:                     ; AL. Carry when it is none.
    sub al, '0'
    cmp al, 10
    cmc
    ret

; ---- The window ----

draw:
    mov di, date
    call make_date
    call vk_desk
    mov si, title
    mov al, [vk_last_row]
    sub al, 22
    shr al, 1
    mov dh, al
    mov dl, 2
    mov [corner], dx
    mov bx, 22*256+76
    call vk_window
    mov bl, [month]         ; the month
    xor bh, bh
    mov al, 9
    dec bx
    mul bl
    mov si, months
    add si, ax
    mov di, line
    call vk_add
    mov al, ' '
    stosb
    mov ax, [year]
    xor dx, dx
    call vk_number
    mov dx, [corner]
    add dx, 2*256+3
    mov si, text_before
    mov cx, 149h
    call vk_button
    add dl, 2
    mov si, line
    mov al, VK_PAPER
    call vk_print
    mov dl, [corner]
    add dl, 25
    mov si, text_after
    mov cx, 151h
    call vk_button
    mov dl, [corner]
    add dl, 3
    add dh, 2
    mov si, week
    push dx
    call vk_print
    pop dx
    inc dh
    push dx
    call weekday
    pop dx
    mov bl, al              ; the column
    call count_days
    call month_days
    mov ch, cl
    mov cl, 1
.day:
    push bx
    push cx
    push dx
    mov al, bl              ; four columns for a day
    shl al, 1
    shl al, 1
    add dl, al
    mov byte [line], ' '
    mov di, line+1
    mov al, cl
    call vk_two
    cmp byte [line+1], '0'
    jne .tens
    mov byte [line+1], ' '
.tens:
    mov ax, ' '             ; and a zero
    stosw
    mov al, cl              ; a dot when there is something
    push bx
    mov bx, used
    xlat
    pop bx
    test al, al
    jz .free
    mov byte [line+3], 0FAh
.free:
    mov al, VK_PAPER
    cmp cl, [day]
    jne .style
    mov al, VK_INK
.style:
    mov si, line
    push dx
    call vk_print
    pop dx
    xor ch, ch
    add cx, DAY
    mov bx, 1*256+4
    call vk_zone
    pop dx
    pop cx
    pop bx
    inc bx
    cmp bl, 7
    jb .same_week
    xor bl, bl
    add dh, 2
.same_week:
    inc cx
    dec ch
    jnz .day
    mov di, date            ; the entries
    call make_date
    mov byte [di], 0
    mov dx, [corner]
    add dx, 2*256+36
    mov si, date
    mov al, VK_PAPER
    call vk_print
    mov dl, [corner]
    add dl, 36
    add dh, 2
    mov si, text
    xor cl, cl
.entry:
    call next_of_day
    jc .entries_done
    cmp cl, ROWS
    jae .entries_done
    push si
    add si, DATE+1
    mov di, line
.letter:
    lodsb
    cmp al, 13
    jbe .letters_done
    stosb
    cmp di, line+38
    jb .letter
.letters_done:
    mov byte [di], 0
    cmp word [line], '--'
    jne .timed
    mov word [line], '  '
    mov byte [line+2], ' '
    mov word [line+3], '  '
.timed:
    mov si, line
    mov al, VK_PAPER
    cmp cl, [chosen]
    jne .entry_style
    mov al, VK_INK
.entry_style:
    push dx
    call vk_print
    pop dx
    push cx
    xor ch, ch
    add cx, LINE
    mov bx, 1*256+38
    call vk_zone
    pop cx
    pop si
    call skip_line
    inc dh
    inc cx
    jmp .entry
.entries_done:
    test cl, cl
    jnz .some
    mov si, text_nothing
    mov al, VK_PAPER
    call vk_print
.some:
    mov dx, [corner]
    add dx, 20*256+3
    mov di, buttons
.button:
    mov cx, [di]
    jcxz .done
    lea si, [di+2]
    call vk_button
    inc dx
    inc dx
    mov di, si
.end:
    inc di
    cmp byte [di-1], 0
    jne .end
    jmp .button
.done:
    ret

%include "settings.inc"

file_name   db 'DATEBOOK.TXT', 0
title       db 'Date book', 0
text_before db ' ', 11h, ' ', 0
text_after  db ' ', 10h, ' ', 0
week        db ' Mo  Tu  We  Th  Fr  Sa  Su', 0
months      db 'January', 0, 0, 'February', 0, 'March', 0, 0, 0, 0, 'April', 0, 0, 0, 0, 'May', 0, 0, 0, 0, 0, 0
            db 'June', 0, 0, 0, 0, 0, 'July', 0, 0, 0, 0, 0, 'August', 0, 0, 0, 'September', 'October', 0, 0
            db 'November', 0, 'December', 0
buttons     dw 'N'
            db ' New ', 0
            dw 'E'
            db ' Edit ', 0
            dw 'D'
            db ' Delete ', 0
            dw 'T'
            db ' Today ', 0
            dw 0
ask_entry   db 'The time and what to do. At that time Vikna beeps.', 10, 'For example: 12:30 Feed the cow', 0
ask_delete  db 'Delete this entry?', 0
text_nothing db 'Nothing to do. N writes something.', 0
text_failed db 'The date book cannot be written. Is the disk full or', 10, 'protected?', 0
text_full   db 'The date book is full. Delete what is over.', 0
chosen      db 0
text_end    dw text

section .bss
year        resw 1
month       resb 1
spare       resb 1
day         resb 1
corner      resw 1
date        resb FULL
used        resb 32
answer      resb 52
entry       resb ENTRY_SIZE
line        resb 60
path        resb 96
text        resb TEXT_SIZE
