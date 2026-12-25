; TactBIOS: the firmware of TactCraft computers. 64 KiB at F000:0000. One image serves the XT, the 286 and
; the 386, so code that every machine runs is for the 8086; [p_at] tells what else there is.
; Build with emulator/tools/build_bios.sh.

cpu 8086
org 0

; ---- Hardware ----
PIC_CMD     equ 20h
PIC_MASK    equ 21h
PIT_CH0     equ 40h
PIT_CH2     equ 42h
PIT_CTRL    equ 43h
KBD_DATA    equ 60h
KBD_CTRL    equ 61h
CMOS_INDEX  equ 70h
CMOS_DATA   equ 71h
; AT only
KBC         equ 64h
SYS_CTRL    equ 92h         ; bit 1 opens address line 20
PIC2_CMD    equ 0A0h
PIC2_MASK   equ 0A1h
CM_SHUTDOWN equ 0Fh         ; why the processor was reset
CM_FLOPPIES equ 10h
CM_EQUIP    equ 14h
CM_BASE     equ 15h
CM_EXTENDED equ 17h
CM_EXT_POST equ 30h
; TactCraft disk controller, see DiskController.java
DSK_DRIVE   equ 2C0h
DSK_STATUS  equ 2C1h
DSK_COMMAND equ 2C2h
DSK_COUNT   equ 2C3h
DSK_LBA     equ 2C4h        ; three bytes
DSK_ADDRESS equ 2C8h        ; three bytes
DSK_CYLS    equ 2CCh        ; two bytes
DSK_HEADS   equ 2CEh
DSK_SECTORS equ 2CFh
DSK_TYPE    equ 2C7h
CMD_READ    equ 1
CMD_WRITE   equ 2
CMD_INFO    equ 3
CMD_VERIFY  equ 4
CMD_FORMAT  equ 5
CMD_CHANGED equ 6
BUSY        equ 0FFh

; ---- BIOS data area, segment 40h ----
b_com       equ 0           ; four serial ports, then four printer ports
b_lpt       equ 8
b_equip     equ 10h
b_memory    equ 13h
b_shift     equ 17h
b_numpad    equ 19h
b_head      equ 1Ah
b_tail      equ 1Ch
b_buffer    equ 1Eh
b_fstatus   equ 41h
b_mode      equ 49h
b_cols      equ 4Ah
b_pagesize  equ 4Ch
b_pagestart equ 4Eh
b_cursor    equ 50h
b_shape     equ 60h
b_page      equ 62h
b_crtc      equ 63h
b_modereg   equ 65h
b_ticks     equ 6Ch
b_midnight  equ 70h
b_break     equ 71h
b_reset     equ 72h
b_hstatus   equ 74h
b_hdds      equ 75h
b_rows      equ 84h         ; less one
b_height    equ 85h         ; of a character
b_return    equ 67h         ; where to go on after a reset
b_bufstart  equ 80h
b_bufend    equ 82h
b_kbflags   equ 96h         ; bit 1: the last byte was E0h, bit 4: a keyboard with more than 84 keys
; private to this BIOS
p_polls     equ 0B0h        ; empty keyboard polls during the current tick
p_floppies  equ 0B1h
p_item      equ 0B2h
p_only      equ 0B3h        ; boot only from this device, 0FEh = follow the boot order
p_video     equ 0BCh        ; segment of video memory: B800 with a CGA, B000 with an MDA
p_fields    equ 0B4h        ; setup values: year month day hour minute boot1 boot2 boot3

p_card      equ 0BFh        ; 0 = MDA or CGA, 1 = EGA, 2 = VGA
p_at        equ 0BEh        ; 0 = XT, 2 = 80286, 3 = 80386
p_mouse     equ 0C0h        ; far pointer to the program that wants to hear about the mouse
p_mousedata equ 0C4h        ; the bytes of a packet
p_mousecnt  equ 0C8h
p_next      equ 0C9h        ; place in the boot order of the device that is starting

IDLE_POLLS  equ 12
TYPE_CARD   equ 5           ; of the disk controller: a memory card in the place of a floppy
DEV_NONE    equ 0FFh
DEV_ANY     equ 0FEh
CM_BOOT     equ 40h         ; three devices and a checksum

; ---- Stack frame of a service call ----
f_es equ 0
f_ds equ 2
f_di equ 4
f_si equ 6
f_bp equ 8
f_bx equ 10
f_dx equ 12
f_cx equ 14
f_ax equ 16
f_fl equ 22

%macro ENTER_SERVICE 0
    push ax
    push cx
    push dx
    push bx
    push bp
    push si
    push di
    push ds
    push es
    mov bp, sp
    mov ax, 40h
    mov ds, ax
    mov ax, [bp+f_ax]
    cld
    sti
%endmacro

leave_ok:
    and byte [bp+f_fl], 0FEh
    jmp leave_service
leave_error:                ; AH = status
    mov [bp+f_ax+1], ah
    or byte [bp+f_fl], 1
leave_service:
    pop es
    pop ds
    pop di
    pop si
    pop bp
    pop bx
    pop dx
    pop cx
    pop ax
    iret

%macro lss_return 0         ; DS = 40h
    mov ss, [b_return+2]
    mov sp, [b_return]
%endmacro

; ==================================================================
; Power-on
; ==================================================================
start:
    cli
    cld
    mov al, CM_SHUTDOWN     ; a program may have reset the processor only to leave protected mode
    out CMOS_INDEX, al
    in al, CMOS_DATA
    mov ah, al
    mov al, CM_SHUTDOWN
    out CMOS_INDEX, al
    xor al, al
    out CMOS_DATA, al
    mov bx, 40h
    mov ds, bx
    cmp ah, 9
    je .moved
    cmp ah, 0Ah
    je .resume
    cmp ah, 5
    jne .cold
    mov al, 20h
    out PIC2_CMD, al
    out PIC_CMD, al
.resume:
    jmp far [b_return]
.moved:
    lss_return
    jmp block_moved
.cold:
    xor ax, ax
    mov ss, ax
    mov sp, 7C00h
    mov ds, ax
    mov es, ax
    mov bx, [472h]          ; 1234h after Ctrl+Alt+Del
    xor di, di
    mov cx, 100h            ; all 256 vectors
.vector:
    mov ax, int_unused
    stosw
    mov ax, cs
    stosw
    loop .vector
    mov cx, 80h             ; BIOS data area
    xor ax, ax
    rep stosw
    mov si, vectors
.install:
    cs lodsw
    cmp ax, 0FFFFh
    je .installed
    mov di, ax
    cs lodsw
    stosw
    jmp .install
.installed:
    xor ax, ax              ; tables that must read as absent
    mov [41h*4], ax
    mov [41h*4+2], ax
    mov [46h*4], ax
    mov [46h*4+2], ax
    mov ax, 40h
    mov ds, ax
    mov [b_reset], bx
    mov word [b_bufstart], b_buffer
    mov word [b_bufend], b_buffer+32
    mov word [b_head], b_buffer
    mov word [b_tail], b_buffer
    mov byte [p_only], DEV_ANY

    call find_processor
    cmp byte [p_at], 0
    je .one_controller
    call init_at
    jmp .controllers_ready
.one_controller:
    mov al, 13h             ; interrupt controller: edge, single, vectors from 8
    out PIC_CMD, al
    mov al, 8
    out PIC_MASK, al
    mov al, 9
    out PIC_MASK, al
    mov al, 0BCh            ; timer, keyboard and disk
    out PIC_MASK, al
.controllers_ready:
    mov al, 36h             ; timer channel 0: 18.2 Hz
    out PIT_CTRL, al
    xor al, al
    out PIT_CH0, al
    out PIT_CH0, al
    mov al, 0B6h            ; channel 2: 1 kHz beep
    out PIT_CTRL, al
    mov al, 0A9h
    out PIT_CH2, al
    mov al, 4
    out PIT_CH2, al
    in al, KBD_CTRL         ; speaker off; acknowledge a key whose interrupt the
    and al, 7Ch             ; controller forgot just now, or no other would come
    or al, 80h
    out KBD_CTRL, al
    and al, 7Fh
    out KBD_CTRL, al

    call find_video
    mov ax, 3
    int 10h
    call clock_to_ticks
    call probe_drives
    call probe_ports
    sti

    mov si, msg_banner
    call puts
    mov bl, [p_at]
    xor bh, bh
    shl bx, 1
    mov si, [cs:cpu_names+bx]
    call puts
    mov si, msg_cpu
    call puts
    call memory_test
    call list_drives
    call list_ports
    mov al, 1
    call beep
    mov si, msg_keys
    call puts

    mov bx, [b_ticks]       ; give the user two seconds
.wait:
    mov ah, 1
    int 16h
    jz .no_key
    xor ah, ah
    int 16h
    cmp ah, 53h             ; Del
    je .setup
    cmp ah, 42h             ; F8
    je .menu
    cmp al, 27
    je .boot
.no_key:
    hlt
    mov ax, [b_ticks]
    sub ax, bx
    cmp ax, 36
    jb .wait
.boot:
    call newline
    int 19h
.menu:
    call boot_menu
    int 19h
.setup:
    call setup
    jmp 0FFFFh:0

find_processor:             ; DS = 40h
    xor ah, ah
    in al, KBC
    cmp al, 0FFh
    je .done
    mov ah, 2
    pushf
    mov bx, 7000h           ; the 286 does not keep these flags in real mode
    push bx
    popf
    pushf
    pop bx
    popf
    test bh, 70h
    jz .done
    inc ah
.done:
    mov [p_at], ah
    ret

init_at:                    ; DS = 40h
    mov al, 11h             ; two interrupt controllers, the second on line 2 of the first
    out PIC_CMD, al
    out PIC2_CMD, al
    mov al, 8
    out PIC_MASK, al
    mov al, 70h
    out PIC2_MASK, al
    mov al, 4
    out PIC_MASK, al
    mov al, 2
    out PIC2_MASK, al
    mov al, 1
    out PIC_MASK, al
    out PIC2_MASK, al
    mov al, 0B8h            ; timer, keyboard, second controller and disk
    out PIC_MASK, al
    mov al, 0EFh            ; mouse
    out PIC2_MASK, al
    in al, KBD_DATA         ; keyboard controller: forget the past
    mov al, 60h
    out KBC, al
    mov al, 65h             ; keys interrupt, the mouse sleeps
    out KBD_DATA, al
    mov byte [b_kbflags], 10h
    ret

cpu_names dw name_8086, name_8086, name_286, name_386
name_8086 db '8086', 0
name_286  db '80286', 0
name_386  db '80386', 0
msg_cpu   db ' CPU', 13, 10, 10, 0

find_video:                 ; DS = 40h
    call find_planes
    jz .plain
    mov word [p_video], 0B800h
    mov word [b_crtc], 3D4h
    mov word [87h], 0F960h
    mov byte [89h], 0
    mov byte [8Ah], 8
    cmp byte [p_card], 2
    jne .planes
    mov byte [89h], 11h
    mov byte [8Ah], 0Bh
.planes:
    ret
.plain:
    push es
    mov bx, 0B800h
    mov dx, 3D4h
    mov es, bx
    mov word [es:0], 0A55Ah
    cmp word [es:0], 0A55Ah
    je .found
    mov bx, 0B000h
    mov dx, 3B4h
.found:
    mov [p_video], bx
    mov [b_crtc], dx
    pop es
    ret

; CF set with a monochrome card. DS = 40h
is_mono:
    cmp byte [b_crtc], 0D4h
    ret

clock_to_ticks:             ; DS = 40h
    mov al, 4
    call cmos_binary
    push ax
    mov al, 2
    call cmos_binary
    push ax
    xor al, al
    call cmos_binary        ; seconds * 18.2
    mov bl, 91
    mul bl
    xor dx, dx
    mov bx, 5
    div bx
    mov cx, ax
    pop ax                  ; minutes * 1092.4
    push ax
    mov bx, 1092
    mul bx
    add cx, ax
    mov bx, 0
    adc bx, 0
    pop ax
    shl ax, 1
    xor dx, dx
    mov si, 5
    div si
    add cx, ax
    adc bx, 0
    pop ax                  ; hours * 65543
    add bx, ax
    mov dx, 7
    mul dx
    add cx, ax
    adc bx, 0
    mov [b_ticks], cx
    mov [b_ticks+2], bx
    ret

memory_test:
    push ds
    xor bx, bx              ; segment
    xor cx, cx              ; KiB found
.block:
    mov ds, bx
    mov si, 3FFEh           ; last word of the 16 KiB block
    mov ax, [si]
    mov word [si], 0A55Ah
    cmp word [si], 0A55Ah
    jne .done
    mov [si], ax
    add cx, 16
    mov ax, cx
    push bx
    push cx
    mov si, msg_memory
    call puts
    call put_number
    mov si, msg_kb
    call puts
    pop cx
    pop bx
    add bx, 400h
    cmp bx, 0A000h
    jb .block
.done:
    pop ds
    mov [b_memory], cx
    cmp byte [p_at], 0
    je .ok
    call extended_test
    call store_settings
.ok:
    mov si, msg_ok
    jmp puts

; Counts extended memory, 64 KiB at a time. It is read before it is written: at power-on it is empty.
extended_test:              ; DS = 40h
    xor cx, cx              ; KiB
    mov dl, 10h             ; 64 KiB bank
.bank:
    mov al, 0
    call bank_word
    cmp word [es:MOVE_WORD], -1
    jne .there
    mov word [es:MOVE_WORD], 0
    mov al, 1
    call bank_word
    mov word [es:MOVE_WORD], 5555h
    mov al, 0
    call bank_word
    cmp word [es:MOVE_WORD], 0
    jne .end
    dec word [es:MOVE_WORD] ; put back what was there
    mov al, 1
    call bank_word
.there:
    add cx, 64
    push cx
    push dx
    mov si, msg_memory
    call puts
    mov ax, [b_memory]
    call put_number
    mov si, msg_extended
    call puts
    mov ax, cx
    call put_number
    mov si, msg_kb
    call puts
    pop dx
    pop cx
    inc dl
    jnz .bank
.end:
    mov al, CM_EXTENDED
    mov ah, cl
    call cmos_set
    mov al, CM_EXTENDED+1
    mov ah, ch
    call cmos_set
    mov al, CM_EXT_POST
    mov ah, cl
    call cmos_set
    mov al, CM_EXT_POST+1
    mov ah, ch
    jmp cmos_set

MOVE_TABLE equ 600h         ; in segment 0, free during the start
MOVE_WORD  equ 640h
; DL = bank, AL = 0 to read its first word to 0:MOVE_WORD, 1 to write it. Returns ES = 0.
bank_word:
    push cx
    push dx
    xor cx, cx
    mov es, cx
    mov di, MOVE_TABLE
    mov cl, 24
    push ax
    xor ax, ax
    rep stosw
    pop ax
    mov si, MOVE_TABLE+10h  ; read: the bank is the source
    mov di, MOVE_TABLE+18h
    test al, al
    jz .direction
    xchg si, di
.direction:
    mov ax, 0FFFFh
    mov [es:si], ax
    mov [es:di], ax
    mov word [es:di+2], MOVE_WORD
    mov [es:si+4], dl
    mov byte [es:si+5], 93h
    mov byte [es:di+5], 93h
    mov si, MOVE_TABLE
    mov cx, 1
    mov ah, 87h
    int 15h
    pop dx
    pop cx
    ret

; What other programs look for in the battery-backed memory.
store_settings:             ; DS = 40h
    mov al, CM_BASE
    mov ah, [b_memory]
    call cmos_set
    mov al, CM_BASE+1
    mov ah, [b_memory+1]
    call cmos_set
    mov al, CM_EQUIP
    mov ah, [b_equip]
    call cmos_set
    xor dl, dl
    call disk_info
    in al, dx
    mov cl, 4
    shl al, cl
    push ax
    mov dl, 1
    call disk_info
    in al, dx
    pop bx
    or al, bl
    mov ah, al
    mov al, CM_FLOPPIES
    jmp cmos_set

probe_drives:               ; DS = 40h
    mov word [b_equip], 0020h   ; 80x25 colour
    call is_mono
    jnc .colour
    mov byte [b_equip], 30h
.colour:
    xor dl, dl
    xor cl, cl
.floppy:
    call disk_info
    in al, dx
    test al, al
    jz .floppies_done
    inc cl
    mov dl, cl
    cmp cl, 2
    jb .floppy
.floppies_done:
    mov [p_floppies], cl
    test cl, cl
    jz .hard
    mov al, cl
    dec al
    mov cl, 6
    shl al, cl
    or al, 1
    or [b_equip], al
.hard:
    mov cl, 80h
.disk:
    mov dl, cl
    call disk_info
    in al, dx
    test al, al
    jz .disks_done
    inc cl
    cmp cl, 82h
    jb .disk
.disks_done:
    and cl, 7Fh
    mov [b_hdds], cl
    ret

; Fills in the port addresses. An empty address reads 0FFh.
probe_ports:                ; DS = 40h
    push ds
    pop es
    mov si, serial_ports
    mov di, b_com
    xor bx, bx              ; BL = serial ports, BH = printer ports
.serial:
    cs lodsw
    mov dx, ax
    inc dx
    inc dx
    in al, dx               ; the upper bits of the interrupt register are always 0
    test al, 0F8h
    jnz .no_serial
    sub dx, 2
    mov ax, dx
    stosw
    inc bl
.no_serial:
    cmp si, serial_ports + 8
    jb .serial
    xor ax, ax
.no_more_serial:
    cmp di, b_lpt
    jae .printer
    stosw
    jmp .no_more_serial
.printer:
    cs lodsw
    mov dx, ax
    mov al, 0AAh            ; the data register can be read back
    out dx, al
    in al, dx
    cmp al, 0AAh
    jne .no_printer
    mov ax, dx
    stosw
    inc bh
    add dx, 2
    mov al, 0Ch             ; selected, no reset, no strobe
    out dx, al
.no_printer:
    cmp si, printer_ports + 6
    jb .printer
    xor ax, ax
.no_more_printers:
    cmp di, b_equip
    jae .count
    stosw
    jmp .no_more_printers
.count:
    mov al, bl
    shl al, 1
    mov cl, 6
    shl bh, cl
    or al, bh
    or [b_equip+1], al
    ret

list_ports:
    mov si, msg_serial
    mov bx, b_com
    call .list
    mov si, msg_printer
    mov bx, b_lpt
.list:                      ; SI = name, BX = first of four addresses
    mov cx, 4
    cmp word [bx], 0
    je .end
    push si
    mov si, msg_indent
    call puts
    pop si
.next:
    cmp word [bx], 0
    je .line
    push cx
    push bx
    push si
    call puts
    shr bx, 1
    and bx, 3
    mov ax, bx
    inc ax
    call print_digit
    mov al, ' ' - '0'
    call print_digit
    pop si
    pop bx
    pop cx
    inc bx
    inc bx
    loop .next
.line:
    call newline
.end:
    ret

print_digit:                ; AL = 0 to 9
    add al, '0'
    mov ah, 0Eh
    xor bx, bx
    int 10h
    ret

serial_ports    dw 3F8h, 2F8h, 3E8h, 2E8h
printer_ports   dw 3BCh, 378h, 278h

; DL = drive. Returns DX = DSK_TYPE port; the geometry ports are loaded.
disk_info:
    mov al, dl
    mov dx, DSK_DRIVE
    out dx, al
    mov al, CMD_INFO
    mov dx, DSK_COMMAND
    out dx, al
    mov dx, DSK_TYPE
    ret

list_drives:
    mov si, msg_drives
    call puts
    xor dl, dl
.next:
    call device_present
    jnc .skip
    push dx
    mov si, msg_indent
    call puts
    call device_name
    call puts
    call device_size
    call newline
    pop dx
.skip:
    inc dl
    cmp dl, 2
    jne .more
    mov dl, 80h
.more:
    cmp dl, 82h
    jb .next
    ret

; DL = device. CF set when fitted. Preserves DX.
device_present:
    push ax
    mov al, dl
    test al, 80h
    jnz .hard
    cmp al, [p_floppies]
    pop ax
    ret
.hard:
    and al, 7Fh
    cmp al, [b_hdds]
    pop ax
    ret

; DL = device. SI = name. Preserves DX.
device_name:
    cmp dl, 0
    jne .not_first
    push ax
    push dx
    call disk_info
    in al, dx
    cmp al, TYPE_CARD
    pop dx
    pop ax
    mov si, name_a
    jne .done
    mov si, name_card
    ret
.not_first:
    mov si, name_b
    cmp dl, 1
    je .done
    mov si, name_c
    cmp dl, 80h
    je .done
    mov si, name_d
    cmp dl, 81h
    je .done
    mov si, name_none
.done:
    ret

; Prints the capacity of the medium in DL.
device_size:
    call disk_info
    mov dx, DSK_SECTORS
    in al, dx
    test al, al
    jz .empty
    xor ah, ah
    mov bx, ax
    mov dx, DSK_HEADS
    in al, dx
    mul bl
    mov bx, ax
    mov dx, DSK_CYLS
    in ax, dx
    mul bx
    shr dx, 1               ; sectors to KiB
    rcr ax, 1
    cmp dx, 0
    jne .megabytes
    cmp ax, 10000
    jae .megabytes
    call put_number
    mov si, msg_kb
    jmp puts
.megabytes:
    mov bx, 1024
    div bx
    call put_number
    mov si, msg_mb
    jmp puts
.empty:
    mov si, msg_empty
    jmp puts

; AL = length in ticks
beep:
    push ax
    push cx
    mov cl, al
    in al, KBD_CTRL
    or al, 3
    out KBD_CTRL, al
.wait:
    mov ch, [b_ticks]
.tick:
    sti
    hlt
    cmp ch, [b_ticks]
    je .tick
    dec cl
    jnz .wait
    in al, KBD_CTRL
    and al, 0FCh
    out KBD_CTRL, al
    pop cx
    pop ax
    ret

; ==================================================================
; Text helpers
; ==================================================================
puts:                       ; CS:SI, zero-terminated
    push ax
    push bx
    mov bx, 7
.next:
    cs lodsb
    test al, al
    jz .done
    mov ah, 0Eh
    int 10h
    jmp .next
.done:
    pop bx
    pop ax
    ret

newline:
    push si
    mov si, msg_newline
    call puts
    pop si
    ret

put_number:                 ; AX, decimal
    push ax
    push bx
    push cx
    push dx
    xor cx, cx
    mov bx, 10
.divide:
    xor dx, dx
    div bx
    push dx
    inc cx
    test ax, ax
    jnz .divide
.print:
    pop ax
    add al, '0'
    mov ah, 0Eh
    mov bx, 7
    int 10h
    loop .print
    pop dx
    pop cx
    pop bx
    pop ax
    ret

put_two:                    ; AL, two decimal digits
    push ax
    push bx
    aam
    push ax
    mov al, ah
    add al, '0'
    mov ah, 0Eh
    mov bx, 7
    int 10h
    pop ax
    add al, '0'
    mov ah, 0Eh
    int 10h
    pop bx
    pop ax
    ret

goto_xy:                         ; DH = row, DL = column
    push ax
    push bx
    mov ah, 2
    xor bh, bh
    int 10h
    pop bx
    pop ax
    ret

; Clears the screen to attribute BH, title in SI.
paint:
    push si
    call is_mono
    jnc .colour
    mov bh, 07h
.colour:
    mov ax, 0600h
    xor cx, cx
    mov dx, 184Fh
    int 10h
    push bx
    mov ax, 0600h
    mov bh, 70h
    xor cx, cx
    mov dx, 004Fh
    int 10h
    pop bx
    mov dx, 0002h
    call goto_xy
    pop si
    jmp puts

; Fills row DH, columns 4-60, with attribute BL while keeping the text.
highlight:
    push es
    push ax
    push cx
    push di
    mov es, [p_video]
    call is_mono
    jnc .colour
    cmp bl, 70h             ; blue screens become black, light bars stay light
    mov bl, 70h
    jae .colour
    mov bl, 07h
.colour:
    mov al, 160
    mul dh
    add ax, 9
    mov di, ax
    mov cx, 57
    mov al, bl
.next:
    stosb
    inc di
    loop .next
    pop di
    pop cx
    pop ax
    pop es
    ret

hide_cursor:
    mov ah, 1
    mov cx, 2000h
    int 10h
    ret

; ==================================================================
; CMOS
; ==================================================================
cmos_get:                   ; AL = index, returns AL
    out CMOS_INDEX, al
    in al, CMOS_DATA
    ret

cmos_set:                   ; AL = index, AH = value
    out CMOS_INDEX, al
    xchg al, ah
    out CMOS_DATA, al
    ret

cmos_binary:                ; BCD register to AX
    call cmos_get
bcd_to_binary:
    push cx
    mov ah, al
    and al, 0Fh
    mov cl, 4
    shr ah, cl
    aad
    pop cx
    ret

binary_to_bcd:              ; AL
    push cx
    aam
    mov cl, 4
    shl ah, cl
    or al, ah
    pop cx
    ret

; Loads the boot order to p_fields+5, repairing it if the battery was removed.
load_boot_order:            ; DS = 40h
    push ax
    push bx
    push cx
    mov cx, 3
    mov bx, 0
    mov ch, 5Ah
.read:
    mov al, CM_BOOT
    add al, bl
    call cmos_get
    mov [p_fields+5+bx], al
    add ch, al
    inc bx
    dec cl
    jnz .read
    mov al, CM_BOOT+3
    call cmos_get
    cmp al, ch
    je .done
    mov byte [p_fields+5], 0
    mov byte [p_fields+6], 80h
    mov byte [p_fields+7], 1
    call save_boot_order
.done:
    pop cx
    pop bx
    pop ax
    ret

save_boot_order:
    push ax
    push bx
    push cx
    mov cx, 3
    xor bx, bx
    mov ch, 5Ah
.write:
    mov ah, [p_fields+5+bx]
    add ch, ah
    mov al, CM_BOOT
    add al, bl
    call cmos_set
    inc bx
    dec cl
    jnz .write
    mov al, CM_BOOT+3
    mov ah, ch
    call cmos_set
    pop cx
    pop bx
    pop ax
    ret

; ==================================================================
; Boot menu. Leaves the choice in p_only.
; ==================================================================
boot_menu:
    mov ax, 40h
    mov ds, ax
    mov ax, 3
    int 10h
    call hide_cursor
    mov bh, 07h
    mov si, msg_menu_title
    call paint
    mov dx, 1602h
    call goto_xy
    mov si, msg_menu_help
    call puts
    xor bx, bx
.draw:
    mov dl, [cs:menu_devices+bx]
    push bx
    push dx
    mov dh, bl
    add dh, 3
    mov dl, 6
    call goto_xy
    mov al, bl
    inc al
    xor ah, ah
    call put_number
    mov si, msg_dot
    call puts
    pop dx
    push dx
    call device_name
    call puts
    pop dx
    call device_present
    jc .fitted
    mov si, msg_absent
    call puts
    jmp .drawn
.fitted:
    call device_size
.drawn:
    pop bx
    inc bx
    cmp bx, 4
    jb .draw
    mov byte [p_item], 0
.select:
    mov bl, 70h
    call .mark
    xor ah, ah
    int 16h
    mov bl, 07h
    call .mark
    cmp ah, 48h
    je .up
    cmp ah, 50h
    je .down
    cmp al, 13
    je .chosen
    cmp al, 27
    je .cancel
    sub al, '1'
    cmp al, 4
    jae .select
    mov [p_item], al
    jmp .chosen
.up:
    dec byte [p_item]
    and byte [p_item], 3
    jmp .select
.down:
    inc byte [p_item]
    and byte [p_item], 3
    jmp .select
.chosen:
    mov bl, [p_item]
    xor bh, bh
    mov dl, [cs:menu_devices+bx]
    call device_present
    jnc .select
    mov [p_only], dl
    jmp .leave
.cancel:
    mov byte [p_only], DEV_ANY
.leave:
    mov ax, 3
    int 10h
    ret
.mark:
    mov dh, [p_item]
    add dh, 3
    jmp highlight

menu_devices db 0, 1, 80h, 81h

; ==================================================================
; Setup
; ==================================================================
setup:
    mov ax, 40h
    mov ds, ax
    mov ax, 3
    int 10h
    call hide_cursor
    mov bh, 17h
    mov si, msg_setup_title
    call paint
    mov dx, 1602h
    call goto_xy
    mov si, msg_setup_help
    call puts
    mov dx, 0E06h
    call goto_xy
    call list_drives
    xor bx, bx              ; clock registers to fields
.clock:
    mov al, [cs:clock_registers+bx]
    call cmos_binary
    mov [p_fields+bx], al
    inc bx
    cmp bx, 5
    jb .clock
    call load_boot_order
    mov byte [p_item], 0
.redraw:
    xor bx, bx
.draw:
    push bx
    mov dh, bl
    add dh, 3
    mov dl, 6
    call goto_xy
    shl bx, 1
    mov si, [cs:setup_labels+bx]
    call puts
    shr bx, 1
    mov al, [p_fields+bx]
    cmp bl, 5
    jae .device
    cmp bl, 0
    jne .two
    mov si, msg_19
    cmp al, 80
    jae .century
    mov si, msg_20
.century:
    call puts
.two:
    call put_two
    jmp .drawn
.device:
    mov dl, al
    call device_name
    call puts
.drawn:
    pop bx
    inc bx
    cmp bx, 8
    jb .draw
    mov bl, 71h
    call .mark
    xor ah, ah
    int 16h
    mov bl, 17h
    call .mark
    cmp ah, 48h
    je .up
    cmp ah, 50h
    je .down
    cmp ah, 4Bh
    je .less
    cmp ah, 4Dh
    je .more
    cmp al, '-'
    je .less
    cmp al, '+'
    je .more
    cmp ah, 44h             ; F10
    je .save
    cmp al, 27
    je .leave
    jmp .redraw
.up:
    dec byte [p_item]
    and byte [p_item], 7
    jmp .redraw
.down:
    inc byte [p_item]
    and byte [p_item], 7
    jmp .redraw
.less:
    mov cl, -1
    jmp .change
.more:
    mov cl, 1
.change:
    mov bl, [p_item]
    xor bh, bh
    cmp bl, 5
    jae .change_device
    mov al, [p_fields+bx]
    add al, cl
    cmp al, [cs:field_max+bx]
    jg .to_min
    cmp al, [cs:field_min+bx]
    jge .store
    mov al, [cs:field_max+bx]
    jmp .store
.to_min:
    mov al, [cs:field_min+bx]
.store:
    mov [p_fields+bx], al
    jmp .redraw
.change_device:
    xor si, si              ; find the current device in the cycle
    mov al, [p_fields+bx]
.find:
    cmp al, [cs:device_cycle+si]
    je .found
    inc si
    cmp si, 4
    jb .find
.found:
    mov al, cl
    cbw
    add si, ax
    cmp si, 5
    jb .in_range
    test ax, ax
    mov si, 4
    js .in_range
    xor si, si
.in_range:
    mov al, [cs:device_cycle+si]
    jmp .store
.save:
    call save_boot_order
    xor bx, bx
.save_clock:
    mov al, [p_fields+bx]
    call binary_to_bcd
    mov ah, al
    mov al, [cs:clock_registers+bx]
    call cmos_set
    inc bx
    cmp bx, 5
    jb .save_clock
.leave:
    ret
.mark:
    mov dh, [p_item]
    add dh, 3
    jmp highlight

clock_registers db 9, 8, 7, 4, 2
field_min       db 0, 1, 1, 0, 0
field_max       db 99, 12, 31, 23, 59
device_cycle    db 0, 1, 80h, 81h, DEV_NONE
setup_labels    dw lbl_year, lbl_month, lbl_day, lbl_hour, lbl_minute, lbl_boot1, lbl_boot2, lbl_boot3

; ==================================================================
; INT 19h: boot
; ==================================================================
int19:
    sti
    cld
    mov ax, 40h
    mov ds, ax
    xor ax, ax
    mov ss, ax
    mov sp, 7C00h
    mov al, [p_only]
    cmp al, DEV_ANY
    je .ordered
    mov byte [p_only], DEV_ANY
    mov byte [p_next], 3    ; nothing comes after it
    mov dl, al
    call try_boot
    jmp .failed
.ordered:
    call load_boot_order
    mov bx, 0
.next:
    mov dl, [p_fields+5+bx]
    cmp dl, DEV_NONE
    je .skip
    mov [p_next], bl
    push bx
    call try_boot
    pop bx
.skip:
    inc bx
    cmp bx, 3
    jb .next
.failed:
    mov si, msg_no_system
    call puts
    call floppies_ready
    mov bl, al
.wait:                      ; for a key or a floppy
    mov ah, 1
    int 16h
    jnz .key
    hlt
    test byte [b_ticks], 7  ; look twice a second
    jnz .wait
    call floppies_ready
    mov bh, bl
    mov bl, al
    not bh
    test bl, bh             ; one that was not there before
    jz .wait
    call newline
    jmp int19
.key:
    xor ah, ah
    int 16h
    cmp ah, 53h
    jne .menu
    call setup
    jmp 0FFFFh:0
.menu:
    call boot_menu
    jmp int19

; AL = bit 0 for a readable floppy in A:, bit 1 for B:. DS = 40h
floppies_ready:
    push cx
    push dx
    xor cx, cx
.next:
    cmp cl, [p_floppies]
    jae .done
    mov dl, cl
    call disk_info
    mov dx, DSK_SECTORS
    in al, dx
    test al, al
    jz .empty
    inc cl
    or ch, cl               ; drive 0 is bit 0, drive 1 is bit 1
    dec cl
.empty:
    inc cl
    jmp .next
.done:
    mov al, ch
    pop dx
    pop cx
    ret

try_boot:                   ; DL = device; returns only on failure. DS = 40h
    call device_present
    jc .fitted
    ret
.fitted:
    xor ax, ax
    mov es, ax
    mov di, 3
.retry:
    push dx
    mov ax, 0201h
    mov bx, 7C00h
    mov cx, 1
    xor dh, dh
    int 13h
    pop dx
    jnc .loaded
    push dx
    xor ah, ah
    int 13h
    pop dx
    dec di
    jnz .retry
    ret
.loaded:
    cmp word [es:7DFEh], 0AA55h
    je .signed
.no:
    ret
.signed:                    ; Floppies made with mtools jump to the hard disk, even when there is none: skip them.
    cmp word [es:7C3Eh], 31FAh
    jne .formatted
    cmp word [es:7C4Fh], 0A5F3h
    jne .formatted
    cmp word [es:7C51h], 56EAh
    je .no
.formatted:                 ; Also those of FORMAT, which only wait for a key. They say so in their sector.
    push cs
    pop ds
    mov di, 7C3Eh
.search:
    mov si, not_bootable
    mov cx, not_bootable.end-not_bootable
    push di
    repe cmpsb
    pop di
    je .no_system
    inc di
    cmp di, 7DE0h
    jb .search
    jmp .go
.no_system:
    mov ax, 40h
    mov ds, ax
    ret
.go:
    xor ax, ax
    mov ds, ax
    xor dh, dh
    jmp 0:7C00h

; ==================================================================
; Hardware interrupts
; ==================================================================
int08:
    push ax
    push ds
    mov ax, 40h
    mov ds, ax
    mov byte [p_polls], 0
    inc word [b_ticks]
    jnz .no_carry
    inc word [b_ticks+2]
.no_carry:
    cmp word [b_ticks+2], 18h
    jne .same_day
    cmp word [b_ticks], 0B0h
    jne .same_day
    mov word [b_ticks], 0
    mov word [b_ticks+2], 0
    mov byte [b_midnight], 1
.same_day:
    int 1Ch
    mov al, 20h
    out PIC_CMD, al
    pop ds
    pop ax
    iret

int0e:                      ; disk finished
irq_unused:
    push ax
    mov al, 20h
    out PIC_CMD, al
    pop ax
    iret

int_unused:
    iret

irq_unused_2:               ; lines 8 to 15
    push ax
    mov al, 20h
    out PIC2_CMD, al
    out PIC_CMD, al
    pop ax
    iret

int71:                      ; line 9 is what the cards call line 2
    push ax
    mov al, 20h
    out PIC2_CMD, al
    pop ax
    int 0Ah
    iret

int74:                      ; mouse
    push ax
    push bx
    push cx
    push dx
    push si
    push di
    push bp
    push ds
    push es
    cld
    mov ax, 40h
    mov ds, ax
    in al, KBC
    and al, 21h
    cmp al, 21h
    jne .done
    in al, KBD_DATA
    mov bl, [p_mousecnt]
    xor bh, bh
    test bl, bl
    jnz .store
    test al, 8              ; the first byte always has this bit
    jz .done
.store:
    mov [p_mousedata+bx], al
    inc bx
    mov [p_mousecnt], bl
    cmp bl, 3
    jb .done
    mov byte [p_mousecnt], 0
    mov ax, [p_mouse]
    or ax, [p_mouse+2]
    jz .done
    xor ah, ah
    mov al, [p_mousedata]
    push ax
    mov al, [p_mousedata+1]
    push ax
    mov al, [p_mousedata+2]
    push ax
    xor al, al
    push ax
    call far [p_mouse]
    add sp, 8
.done:
    cli
    mov al, 20h
    out PIC2_CMD, al
    out PIC_CMD, al
    pop es
    pop ds
    pop bp
    pop di
    pop si
    pop dx
    pop cx
    pop bx
    pop ax
    iret

int09:
    push ax
    push bx
    push cx
    push dx
    push si
    push di
    push ds
    push es
    cld
    mov ax, 40h
    mov ds, ax
    in al, KBD_DATA
    mov ah, al
    in al, KBD_CTRL         ; acknowledge
    or al, 80h
    out KBD_CTRL, al
    and al, 7Fh
    out KBD_CTRL, al
    mov al, ah
    cmp byte [p_at], 0
    je .accepted
    mov ah, 4Fh             ; a program may change or swallow the key
    stc
    int 15h
    jnc .swallowed
.accepted:
    mov bl, [b_shift]
    cmp al, 0E0h
    jne .plain
    or byte [b_kbflags], 2  ; the next key is one of those between the letters and the number pad
.swallowed:
    jmp .done
.plain:
    ja .swallowed
    test byte [b_kbflags], 2
    jz .one_byte
    and byte [b_kbflags], 0FDh
    mov ah, al
    and ah, 7Fh
    cmp ah, 2Ah             ; some send a false Shift along
    je .swallowed
    cmp ah, 36h
    je .swallowed
    cmp ah, 35h             ; the second /
    jne .grey
    and bl, 0FCh
.grey:
    cmp ah, 47h
    jb .one_byte
    and bl, 0DCh            ; arrows are arrows, whatever Num Lock says
.one_byte:
    mov cx, 8               ; modifier keys
    mov si, modifiers
.modifier:
    mov ah, [cs:si]
    cmp al, ah
    je .pressed
    or ah, 80h
    cmp al, ah
    je .released
    add si, 2
    loop .modifier
    test al, 80h
    jnz .done
    jmp .key
.pressed:
    mov ah, [cs:si+1]
    cmp ah, 10h             ; Scroll, Num, Caps and Ins toggle
    jae .toggle
    or [b_shift], ah
    jmp .done
.toggle:
    cmp al, 46h             ; Ctrl+Scroll Lock is Break
    jne .not_break
    test bl, 4
    jz .not_break
    mov byte [b_break], 80h
    mov ax, [b_bufstart]
    mov [b_head], ax
    mov [b_tail], ax
    int 1Bh
    xor ax, ax
    call store_key
    jmp .done
.not_break:
    xor [b_shift], ah
    cmp al, 52h             ; Ins is a key as well
    je .key
    jmp .done
.released:
    mov ah, [cs:si+1]
    cmp ah, 10h
    jae .done
    not ah
    and [b_shift], ah
    cmp al, 0B8h            ; Alt released: character typed on the number pad
    jne .done
    xor ax, ax
    xchg al, [b_numpad]
    test al, al
    jz .done
    call store_key
.done:
    cli
    mov al, 20h             ; only now may the next key come in, or fast typing would reorder
    out PIC_CMD, al
    pop es
    pop ds
    pop di
    pop si
    pop dx
    pop cx
    pop bx
    pop ax
    iret

.key:                       ; AL = scan code, BL = modifiers
    mov ah, al
    test bl, 8
    jnz .alt
    test bl, 4
    jnz .ctrl
    cmp al, 3Bh
    jae .function
    mov si, keys_plain
    test bl, 3
    jz .lookup
    mov si, keys_shift
.lookup:
    xor bh, bh
    push bx
    mov bl, al
    mov al, [cs:si+bx]
    pop bx
    test bl, 40h            ; Caps Lock flips the case of letters
    jz .store
    mov dl, al
    or dl, 20h
    cmp dl, 'a'
    jb .store
    cmp dl, 'z'
    ja .store
    xor al, 20h
.store:
    test ax, ax
    jz .done
    call store_key
    jmp .done
.function:
    cmp al, 45h
    jae .pad
    xor al, al
    test bl, 3
    jz .store
    add ah, 19h             ; Shift+F1 = 54h
    jmp .store
.pad:
    cmp al, 54h
    jb .number_pad
    add ah, 2Eh             ; F11 = 85h
    cmp al, 57h
    je .new_function
    cmp al, 58h
    je .new_function
    jmp .done
.new_function:
    xor al, al
    jmp .store
.number_pad:
    sub al, 47h
    jae .on_pad
    jmp .done
.on_pad:
    mov bh, bl
    and bh, 20h             ; Num Lock
    test bl, 3
    jz .pad_shift
    xor bh, 20h
.pad_shift:
    push bx
    mov bl, al
    xor bh, bh
    mov al, [cs:keys_pad+bx]
    pop bx
    cmp al, '-'
    je .store
    cmp al, '+'
    je .store
    test bh, bh
    jnz .store
    xor al, al
    jmp .store
.ctrl:
    cmp al, 3Bh
    jae .ctrl_function
    mov bl, al
    xor bh, bh
    mov al, [cs:keys_plain+bx]
    cmp al, 'a'
    jb .ctrl_special
    cmp al, 'z'
    ja .ctrl_special
    and al, 1Fh
    jmp .store
.ctrl_special:
    mov si, keys_ctrl
    mov cx, 9
.ctrl_find:
    cmp ah, [cs:si]
    je .ctrl_found
    add si, 2
    loop .ctrl_find
.none:
    jmp .done
.ctrl_found:
    mov al, [cs:si+1]
    jmp .store
.ctrl_function:
    cmp al, 45h
    jae .ctrl_pad
    add ah, 23h             ; Ctrl+F1 = 5Eh
    xor al, al
    jmp .store
.ctrl_pad:
    sub al, 47h
    jb .none
    cmp al, 0Ch
    ja .none
    mov bl, al
    xor bh, bh
    mov ah, [cs:keys_ctrl_pad+bx]
    xor al, al
    jmp .store
.alt:
    cmp al, 53h
    jne .alt_key
    test bl, 4
    jz .alt_key
    mov word [b_reset], 1234h
    jmp 0FFFFh:0            ; Ctrl+Alt+Del
.alt_key:
    cmp al, 47h
    jae .alt_pad
    cmp al, 3Bh
    jae .alt_function
    cmp al, 2
    jb .none
    cmp al, 0Dh
    ja .alt_letter
    add ah, 76h             ; Alt+1 = 78h
    xor al, al
    jmp .store
.alt_letter:
    mov bl, al
    xor bh, bh
    mov al, [cs:keys_plain+bx]
    cmp al, ' '
    je .store
    cmp al, 'a'
    jb .none
    cmp al, 'z'
    ja .none
    xor al, al
    jmp .store
.alt_function:
    cmp al, 45h
    jae .none
    add ah, 2Dh             ; Alt+F1 = 68h
    xor al, al
    jmp .store
.alt_pad:
    sub al, 47h
    mov bl, al
    xor bh, bh
    cmp bl, 0Bh
    ja .none
    mov al, [cs:keys_pad+bx]
    sub al, '0'
    jb .none
    cmp al, 9
    ja .none
    mov dl, al
    mov al, 10
    mul byte [b_numpad]
    add al, dl
    mov [b_numpad], al
    jmp .done

store_key:                  ; AX; CF set when the buffer is full. DS = 40h
    push bx
    push si
    cli
    mov bx, [b_tail]
    mov si, bx
    add si, 2
    cmp si, [b_bufend]
    jb .no_wrap
    mov si, [b_bufstart]
.no_wrap:
    cmp si, [b_head]
    je .full
    mov [bx], ax
    mov [b_tail], si
    sti
    pop si
    pop bx
    clc
    ret
.full:
    sti
    pop si
    pop bx
    stc
    ret

; ==================================================================
; INT 16h: keyboard
; ==================================================================
int16:
    ENTER_SERVICE
    and ah, 0EFh            ; the enhanced calls behave the same
    cmp ah, 0
    je .read
    cmp ah, 1
    je .peek
    cmp ah, 2
    je .flags
    cmp ah, 5
    je .store
    jmp leave_service
.read:
    cli
    mov bx, [b_head]
    cmp bx, [b_tail]
    jne .take
    sti
    hlt                     ; sleep until something happens
    jmp .read
.take:
    mov ax, [bx]
    add bx, 2
    cmp bx, [b_bufend]
    jb .no_wrap
    mov bx, [b_bufstart]
.no_wrap:
    mov [b_head], bx
    mov byte [p_polls], 0
    mov [bp+f_ax], ax
    jmp leave_service
.peek:
    cli
    mov bx, [b_head]
    cmp bx, [b_tail]
    jne .waiting
    ; A program that polls this often in one tick is only waiting: sleep until the next interrupt.
    inc byte [p_polls]
    cmp byte [p_polls], IDLE_POLLS
    jb .empty
    mov byte [p_polls], IDLE_POLLS
    sti
    hlt
    cli
    mov bx, [b_head]
    cmp bx, [b_tail]
    jne .waiting
.empty:
    or byte [bp+f_fl], 40h
    jmp leave_service
.waiting:
    mov ax, [bx]
    mov [bp+f_ax], ax
    and byte [bp+f_fl], 0BFh
    jmp leave_service
.flags:
    mov al, [b_shift]
    mov [bp+f_ax], al
    jmp leave_service
.store:
    mov ax, cx
    call store_key
    mov al, 0
    adc al, 0
    mov [bp+f_ax], al
    jmp leave_service

; ==================================================================
; INT 10h: video. In the graphics modes of a CGA no text is drawn.
; ==================================================================
int10:
    ENTER_SERVICE
    mov byte [p_polls], 0
    cmp ah, 1Ah
    ja .done
    push bx
    mov bl, ah
    xor bh, bh
    shl bx, 1
    mov si, bx
    pop bx
    mov es, [p_video]
    call [cs:video_functions+si]
.done:
    jmp leave_service

video_functions:
    dw v_set_mode, v_shape, v_set_cursor, v_get_cursor, v_none, v_page, v_scroll, v_scroll
    dw v_read, v_write, v_write, v_palette, v_put_pixel, v_get_pixel, v_teletype, v_get_mode
    dw v_colours, v_font, v_select, v_string, v_none, v_none, v_none, v_none, v_none, v_none, v_display

v_none:
    ret

is_text:                    ; CF set in text modes. DS = 40h
    cmp byte [b_mode], 7
    je .yes
    cmp byte [b_mode], 4
    ret
.yes:
    stc
    ret

v_set_mode:
    cmp byte [p_card], 0
    je .plain
    jmp vga_set_mode
.plain:
    mov ah, al
    and al, 7Fh
    call is_mono
    jnc .has_colour
    mov al, 7               ; the only mode an MDA has
    jmp .known
.has_colour:
    cmp al, 7
    jb .known
    mov al, 3
.known:
    mov [b_mode], al
    mov bl, al
    xor bh, bh
    mov al, [cs:mode_control+bx]
    mov [b_modereg], al
    mov dx, [b_crtc]
    add dx, 4
    out dx, al
    inc dx
    mov al, 30h
    cmp bl, 6
    jne .palette
    mov al, 3Fh
.palette:
    mov [66h], al
    out dx, al
    test ah, 80h
    jnz .cleared
    mov ax, 0720h
    call is_text
    jb .clear
    xor ax, ax
.clear:
    xor di, di
    mov cx, 2000h
    rep stosw
.cleared:
    mov word [b_cols], 80
    mov word [b_pagesize], 1000h
    cmp bl, 2
    jb .narrow
    call is_text
    jb .wide
    mov word [b_pagesize], 4000h
    cmp bl, 6
    je .wide
    mov word [b_cols], 40
    jmp .wide
.narrow:
    mov word [b_cols], 40
    mov word [b_pagesize], 800h
.wide:
    mov byte [b_rows], 24
    mov byte [b_height], 8
    push ds
    pop es
    mov di, b_cursor
    xor ax, ax
    mov cx, 8
    rep stosw
    mov byte [b_page], 0
    mov word [b_pagestart], 0
    mov al, 1               ; characters per row
    mov ah, [b_cols]
    call crtc
    mov ax, 000Ch
    call crtc
    mov ax, 000Dh
    call crtc
    mov cx, 0607h
    call is_mono
    jnc .shape
    mov cx, 0B0Ch
.shape:
    call v_shape
    jmp place_cursor

crtc:                       ; AL = register, AH = value
    push dx
    mov dx, [b_crtc]
    out dx, al
    inc dx
    xchg al, ah
    out dx, al
    pop dx
    ret

v_shape:
    mov [b_shape], cx
    cmp byte [p_card], 0
    je .as_told
    test ch, 20h
    jnz .as_told
    mov ah, [b_height]      ; programs count the eight lines of a CGA
    sub ah, 9
    jbe .as_told
    cmp ch, 8
    jae .as_told
    cmp cl, 8
    jae .as_told
    add cl, ah
    cmp ch, 4
    jb .as_told
    add ch, ah
.as_told:
    mov al, 0Ah
    mov ah, ch
    call crtc
    mov al, 0Bh
    mov ah, cl
    jmp crtc

v_set_cursor:
    mov bl, bh
    and bx, 7
    shl bx, 1
    mov [b_cursor+bx], dx
place_cursor:               ; show the cursor of the active page
    mov bl, [b_page]
    xor bh, bh
    shl bx, 1
    mov dx, [b_cursor+bx]
    mov al, [b_cols]
    mul dh
    xor dh, dh
    add ax, dx
    mov bx, [b_pagestart]
    call is_text
    jae .graphics
    shr bx, 1
    add bx, ax
.graphics:
    mov al, 0Eh
    mov ah, bh
    call crtc
    mov al, 0Fh
    mov ah, bl
    jmp crtc

v_get_cursor:
    mov bl, bh
    and bx, 7
    shl bx, 1
    mov dx, [b_cursor+bx]
    mov [bp+f_dx], dx
    mov cx, [b_shape]
    mov [bp+f_cx], cx
    ret

v_page:
    and al, 7
    mov [b_page], al
    xor ah, ah
    mul word [b_pagesize]
    mov [b_pagestart], ax
    mov bx, ax
    call is_text
    jae .graphics
    shr bx, 1
.graphics:
    mov al, 0Ch
    mov ah, bh
    call crtc
    mov al, 0Dh
    mov ah, bl
    call crtc
    jmp place_cursor

v_get_mode:
    mov al, [b_mode]
    mov ah, [b_cols]
    mov [bp+f_ax], ax
    mov bh, [b_page]
    mov [bp+f_bx+1], bh
    ret

v_palette:
    cmp byte [p_card], 0
    je .plain
    jmp vga_palette
.plain:
    mov al, [66h]
    test bh, bh
    jnz .palette
    and al, 0E0h
    and bl, 1Fh
    or al, bl
    jmp .set
.palette:
    and al, 0DFh
    test bl, 1
    jz .set
    or al, 20h
.set:
    mov [66h], al
    mov dx, 3D9h
    out dx, al
    ret

; AL = row, CL = column of the active page. Returns AX = offset. Changes nothing else.
cell:
    push dx
    mul byte [b_cols]
    xor dh, dh
    mov dl, cl
    add ax, dx
    shl ax, 1
    add ax, [b_pagestart]
    pop dx
    ret

v_scroll:                   ; AL lines, BH attribute, CX top left, DX bottom right
    call is_text
    jb .text
    call can_draw
    jc .graphics
    ret
.graphics:
    jmp g_scroll
.text:
    cmp dl, [b_cols]
    jb .width_ok
    mov dl, [b_cols]
    dec dl
.width_ok:
    cmp dh, [b_rows]
    jbe .height_ok
    mov dh, [b_rows]
.height_ok:
    cmp dh, ch
    jb .done
    cmp dl, cl
    jb .done
    push ds
    push bp
    mov bp, ax              ; low byte = lines, high byte = function
    mov ah, dh
    sub ah, ch
    inc ah
    test al, al
    jz .all
    cmp al, ah
    jbe .lines_ok
.all:
    mov al, ah
    mov ah, 0
    and bp, 0FF00h
    or bp, ax
.lines_ok:
    mov bl, ch              ; first row to fill
    test bp, 0100h
    jz .row
    mov bl, dh
.row:                       ; BL = destination row
    mov ax, bp
    test ah, 1
    jnz .down
    add al, bl
    cmp al, dh
    ja .fill
    jmp .copy
.down:
    neg al
    add al, bl
    js .fill
    cmp al, ch
    jb .fill
.copy:
    call cell
    mov si, ax
    mov al, bl
    call cell
    mov di, ax
    push cx
    push ds
    call .width
    push es
    pop ds
    rep movsw
    pop ds
    pop cx
    jmp .next
.fill:
    mov al, bl
    call cell
    mov di, ax
    push cx
    call .width
    mov ah, bh
    mov al, ' '
    rep stosw
    pop cx
.next:
    test bp, 0100h
    jnz .previous
    inc bl
    cmp bl, dh
    jbe .row
    jmp .finished
.previous:
    dec bl
    js .finished
    cmp bl, ch
    jae .row
.finished:
    pop bp
    pop ds
.done:
    ret
.width:
    mov al, dl
    sub al, cl
    xor ah, ah
    inc ax
    mov cx, ax
    ret

; BH = page. Returns DI = offset of its cursor. Uses AX, SI.
cursor_cell:
    push bx
    push dx
    mov bl, bh
    and bx, 7
    mov ax, [b_pagesize]
    mul bx
    mov di, ax
    shl bx, 1
    mov dx, [b_cursor+bx]
    mov al, [b_cols]
    mul dh
    xor dh, dh
    add ax, dx
    shl ax, 1
    add di, ax
    pop dx
    pop bx
    ret

v_read:
    call cursor_cell
    mov ax, [es:di]
    mov [bp+f_ax], ax
    ret

v_write:                    ; 09h with attribute, 0Ah without
    call is_text
    jb .text
    call can_draw
    jnc .done
    push bx
    push ax
    mov al, bh
    xor ah, ah
    mov si, ax
    shl si, 1
    pop ax
    mov dx, [b_cursor+si]
    pop bx
.draw:
    jcxz .done
    call g_character
    inc dl
    dec cx
    jmp .draw
.text:
    push ax
    call cursor_cell
    pop ax
    jcxz .done
    cmp ah, 0Ah
    je .character
    mov ah, bl
    rep stosw
.done:
    ret
.character:
    stosb
    inc di
    loop .character
    ret

v_teletype:
    mov bh, [b_page]
teletype:                   ; AL = character, BH = page, BL = colour in graphics modes
    push ax
    push bx
    push dx
    mov bl, bh
    and bx, 7
    shl bx, 1
    mov dx, [b_cursor+bx]
    cmp al, 13
    je .return
    cmp al, 10
    je .feed
    cmp al, 8
    je .back
    cmp al, 7
    je .bell
    call is_text
    jb .in_text
    call can_draw
    jnc .advance
    push bx
    shr bx, 1
    mov bh, bl
    mov si, sp
    mov bl, [ss:si+4]
    call g_character
    pop bx
    jmp .advance
.in_text:
    push bx
    shr bx, 1
    mov bh, bl
    push ax
    call cursor_cell
    pop ax
    pop bx
    stosb
.advance:
    inc dl
    cmp dl, [b_cols]
    jb .move
    xor dl, dl
.feed:
    inc dh
    cmp dh, [b_rows]
    jbe .move
    mov dh, [b_rows]
    mov [b_cursor+bx], dx
    push bx
    push cx
    push dx
    mov bh, 0               ; new line keeps the attribute of the last one
    call is_text
    jae .scroll
    mov al, [b_rows]
    mov cl, 0
    call cell
    mov di, ax
    mov bh, [es:di+1]
.scroll:
    mov ax, 0601h
    xor cx, cx
    mov dh, [b_rows]
    mov dl, [b_cols]
    dec dl
    call v_scroll
    pop dx
    pop cx
    pop bx
    jmp .move
.return:
    xor dl, dl
    jmp .move
.back:
    test dl, dl
    jz .move
    dec dl
    jmp .move
.bell:
    mov al, 3
    call beep
.move:
    mov [b_cursor+bx], dx
    call place_cursor
    pop dx
    pop bx
    pop ax
    ret

v_string:                   ; ES:BP string, CX length, DX position, BL attribute, AL mode
    jcxz .done
    push bx
    mov bl, bh
    and bx, 7
    shl bx, 1
    push word [b_cursor+bx]
    mov [b_cursor+bx], dx
    pop dx                  ; previous position
    pop bx
    mov si, [bp+f_bp]
    mov ah, al              ; AH = mode
.next:
    push ds
    mov ds, [bp+f_es]
    lodsb
    test ah, 2
    jz .got
    mov bl, [si]
    inc si
.got:
    pop ds
    push ax
    push si
    push cx
    cmp al, 14
    jae .visible
    cmp al, 7
    jb .visible
    cmp al, 9
    je .visible
    cmp al, 11
    je .visible
    cmp al, 12
    je .visible
    jmp .control
.visible:
    push ax
    mov ah, 9
    mov cx, 1
    call v_write
    pop ax
.control:
    call teletype
    pop cx
    pop si
    pop ax
    loop .next
    test ah, 1
    jnz .done
    mov bl, bh
    and bx, 7
    shl bx, 1
    mov [b_cursor+bx], dx
    call place_cursor
.done:
    ret

%include "src/main/bios/vga.inc"

; ==================================================================
; INT 13h: disks
; ==================================================================
int13:
    ENTER_SERVICE
    mov byte [p_polls], 0
    cmp ah, 1
    je .status
    push ax
    mov al, [p_floppies]
    test dl, 80h
    jz .check
    mov al, [b_hdds]
.check:
    mov ah, dl
    and ah, 7Fh
    cmp ah, al
    pop ax
    jb .fitted
    cmp ah, 15h             ; "no such drive" is an answer here
    jne .missing
    mov byte [bp+f_ax+1], 0
    jmp leave_ok
.missing:
    mov ah, 1
    jmp .fail
.status:
    mov al, [b_fstatus]
    test dl, 80h
    jz .have_status
    mov al, [b_hstatus]
.have_status:
    mov ah, al
    mov [bp+f_ax+1], ah
    test ah, ah
    jz .status_ok
    jmp leave_error
.status_ok:
    jmp leave_ok
.fitted:
    mov cl, CMD_READ
    cmp ah, 2
    je .transfer
    mov cl, CMD_WRITE
    cmp ah, 3
    je .transfer
    mov cl, CMD_VERIFY
    cmp ah, 4
    je .transfer
    cmp ah, 5
    je .format
    cmp ah, 8
    je .parameters
    cmp ah, 15h
    je .type
    cmp ah, 16h
    je .changed
    cmp ah, 18h
    je .media
    cmp ah, 0               ; reset, recalibrate, test ready: nothing to do
    je .success
    cmp ah, 0Ch
    je .success
    cmp ah, 0Dh
    je .success
    cmp ah, 10h
    je .success
    cmp ah, 11h
    je .success
    cmp ah, 17h
    je .success
    mov ah, 1
.fail:                      ; AH = status
    call .remember
    jmp leave_error
.success:
    xor ah, ah
    call .remember
    mov [bp+f_ax+1], ah
    jmp leave_ok
.remember:
    test byte [bp+f_dx], 80h
    jnz .hard_status
    mov [b_fstatus], ah
    ret
.hard_status:
    mov [b_hstatus], ah
    ret

.format:                    ; whole track
    push ax
    call disk_info
    mov dx, DSK_SECTORS
    in al, dx
    mov [bp+f_ax], al       ; becomes the sector count
    and byte [bp+f_cx], 0C0h
    or byte [bp+f_cx], 1
    pop ax
    mov cl, CMD_FORMAT
    mov dl, [bp+f_dx]
.transfer:                  ; CL = command
    push cx
    call disk_info
    pop cx
    mov dx, DSK_SECTORS
    in al, dx
    mov ah, 80h             ; no medium: not ready
    test al, al
    jz .fail
    mov bl, al              ; BL = sectors per track
    mov al, [bp+f_cx]
    and al, 3Fh
    mov ah, 4
    jz .fail
    cmp al, bl
    ja .fail
    dec al
    mov bh, al              ; BH = sector index
    mov dx, DSK_HEADS
    in al, dx
    cmp [bp+f_dx+1], al
    jae .fail
    push cx
    mov ch, [bp+f_cx]       ; cylinder from CX
    mov cl, 6
    shr ch, cl
    xchg ch, cl
    mov ah, cl
    pop cx
    push ax                 ; heads in AL
    mov al, [bp+f_cx+1]
    mov si, ax              ; SI = cylinder
    mov dx, DSK_CYLS
    in ax, dx
    cmp si, ax
    pop ax
    mov ah, 4
    jae .fail
    xor ah, ah
    mul si
    xor dh, dh
    mov dl, [bp+f_dx+1]
    add ax, dx              ; track
    mov dl, bl
    xor dh, dh
    mul dx
    mov bl, bh
    xor bh, bh
    add ax, bx
    adc dx, 0
    mov bl, dl              ; BL:AX = sector number
    mov dx, DSK_LBA
    out dx, ax
    inc dx
    inc dx
    mov al, bl
    out dx, al
    push cx
    mov ax, [bp+f_es]       ; 20-bit address of the buffer
    mov bx, ax
    mov cl, 4
    shl ax, cl
    mov cl, 12
    shr bx, cl
    pop cx
    add ax, [bp+f_bx]
    adc bl, 0
    mov dx, DSK_ADDRESS
    out dx, ax
    inc dx
    inc dx
    mov al, bl
    out dx, al
    mov al, [bp+f_ax]
    mov dx, DSK_COUNT
    out dx, al
    mov al, cl
    call disk_command
    mov ah, al
    test ah, ah
    jz .done
    mov byte [bp+f_ax], 0
    jmp .fail
.done:
    jmp .success

.parameters:
    call disk_info
    in al, dx
    cmp al, TYPE_CARD
    jne .known
    mov al, 3               ; DOS knows no cards. It learns the size from the boot sector anyway.
.known:
    mov [bp+f_bx], al
    mov dx, DSK_SECTORS
    in al, dx
    test al, al
    jnz .have_medium
    mov bl, [bp+f_bx]       ; empty drive: report what it could hold
    and bx, 3
    shl bx, 1
    mov ax, [cs:drive_formats+bx]
    mov [bp+f_cx], ax
    mov byte [bp+f_dx+1], 1
    jmp .counts
.have_medium:
    mov cl, al
    mov dx, DSK_CYLS
    in ax, dx
    dec ax
    mov ch, al
    push cx
    mov cl, 6
    shl ah, cl
    pop cx
    or cl, ah
    mov [bp+f_cx], cx
    mov dx, DSK_HEADS
    in al, dx
    dec al
    mov [bp+f_dx+1], al
.counts:
    mov al, [b_hdds]
    test byte [bp+f_dx], 80h
    jnz .count
    mov al, [p_floppies]
    mov word [bp+f_di], diskette_table
    mov [bp+f_es], cs
.count:
    mov [bp+f_dx], al
    mov word [bp+f_ax], 0
    jmp leave_ok

.type:
    test dl, 80h
    jnz .fixed
    mov byte [bp+f_ax+1], 2     ; floppy with change line
    jmp leave_ok
.fixed:
    call disk_info
    mov dx, DSK_SECTORS
    in al, dx
    mov bl, al
    mov dx, DSK_HEADS
    in al, dx
    mul bl
    mov bx, ax
    mov dx, DSK_CYLS
    in ax, dx
    mul bx
    mov [bp+f_cx], dx
    mov [bp+f_dx], ax
    mov byte [bp+f_ax+1], 3
    jmp leave_ok

.changed:
    call disk_info
    mov al, CMD_CHANGED
    call disk_command
    mov ah, al
    test ah, ah
    jz .unchanged
    jmp .fail
.unchanged:
    jmp .success

.media:                     ; CH = last cylinder, CL = sectors: accept what the medium is
    call disk_info
    mov dx, DSK_SECTORS
    in al, dx
    mov ah, 0Ch
    mov bl, [bp+f_cx]
    and bl, 3Fh
    cmp al, bl
    je .media_ok
    jmp .fail
.media_ok:
    mov word [bp+f_di], diskette_table
    mov [bp+f_es], cs
    jmp .success

disk_command:               ; AL = command, returns AL = status
    mov dx, DSK_COMMAND
    out dx, al
    mov dx, DSK_STATUS
.wait:
    cli
    in al, dx
    cmp al, BUSY
    jne .done
    sti
    hlt                     ; the controller interrupts when it is finished
    jmp .wait
.done:
    sti
    ret

; ==================================================================
; Small services
; ==================================================================
int11:
    push ds
    mov ax, 40h
    mov ds, ax
    mov ax, [b_equip]
    pop ds
    iret

int12:
    push ds
    mov ax, 40h
    mov ds, ax
    mov ax, [b_memory]
    pop ds
    iret

; ---- Serial ports ----
; AH = 0 set up, 1 send, 2 receive, 3 status; DX = port. Returns AH = line status, bit 7 = timed out.
int14:
    ENTER_SERVICE
    cmp dx, 4
    jae .missing
    mov bx, dx
    shl bx, 1
    mov dx, [bx+b_com]
    test dx, dx
    jz .missing
    test ah, ah
    jz .init
    dec ah
    jz .send
    dec ah
    jz .receive
    dec ah
    jz .status
    jmp leave_service
.missing:
    mov byte [bp+f_ax+1], 80h
    jmp leave_service

.init:
    mov bl, al
    mov cl, 4
    shr bl, cl
    and bx, 0Eh
    mov cx, [cs:bx+baud_divisors]
    mov ah, al
    add dx, 3
    mov al, 80h
    out dx, al
    sub dx, 3
    mov al, cl
    out dx, al
    inc dx
    mov al, ch
    out dx, al
    inc dx
    inc dx
    mov al, ah
    and al, 1Fh
    out dx, al              ; length, stop bits, parity
    dec dx
    dec dx
    xor al, al
    out dx, al              ; no interrupts
    dec dx
    call serial_ready       ; DOS polls for characters without asking to receive
.status:
    add dx, 5
    in al, dx
    mov [bp+f_ax+1], al
    inc dx
    in al, dx
    mov [bp+f_ax], al
    jmp leave_service

.send:
    mov cl, al
    call serial_ready
    add dx, 6
    mov ah, 30h             ; the other side is on and lets us send
    call wait_port
    jc .timeout
    dec dx
    mov ah, 20h             ; room for a character
    call wait_port
    jc .timeout
    in al, dx
    and al, 7Fh
    mov [bp+f_ax+1], al
    sub dx, 5
    mov al, cl
    out dx, al
    jmp leave_service

.receive:
    call serial_ready
    add dx, 6
    mov ah, 20h             ; the other side is on
    call wait_port
    jc .timeout
    dec dx
    mov ah, 1
    call wait_port          ; returns the status, whose errors a second read would miss
    jc .timeout
    and al, 1Eh
    mov [bp+f_ax+1], al
    sub dx, 5
    in al, dx
    mov [bp+f_ax], al
    jmp leave_service

.timeout:
    add dx, 5
    and dx, 3F8h
    or dx, 5
    in al, dx
    or al, 80h
    mov [bp+f_ax+1], al
    jmp leave_service

; Tells the other side that we are on and that it may send. DX = base, kept.
serial_ready:
    add dx, 4
    in al, dx
    or al, 3
    out dx, al
    sub dx, 4
    ret

; Waits up to two seconds until all bits AH of port DX are set. Returns AL = the port, CF set on timeout.
wait_port:
    push bx
    push cx
    mov bx, [b_ticks]
.poll:
    in al, dx
    mov ch, al
    and al, ah
    cmp al, ah
    je .ready
    push ax
    mov ax, [b_ticks]
    sub ax, bx
    cmp ax, 36
    pop ax
    jb .poll
    stc
    pop cx
    pop bx
    ret
.ready:
    mov al, ch
    clc
    pop cx
    pop bx
    ret

baud_divisors dw 1047, 768, 384, 192, 96, 48, 24, 12

; ---- Printers ----
; AH = 0 print AL, 1 reset, 2 status; DX = port. Returns AH = status, bit 0 = timed out.
int17:
    ENTER_SERVICE
    cmp dx, 3
    jae .missing
    mov bx, dx
    shl bx, 1
    mov dx, [bx+b_lpt]
    test dx, dx
    jz .missing
    test ah, ah
    jz .print
    dec ah
    jz .reset
    dec ah
    jz .status
    jmp leave_service
.missing:
    mov byte [bp+f_ax+1], 30h
    jmp leave_service
.reset:
    inc dx
    inc dx
    mov al, 8
    out dx, al
    mov cx, 1000
    loop $
    mov al, 0Ch
    out dx, al
    dec dx
    dec dx
.status:
    inc dx
    in al, dx
    and al, 0F8h
    xor al, 48h
    mov [bp+f_ax+1], al
    jmp leave_service
.print:
    out dx, al
    inc dx
    mov ah, 80h             ; not busy
    call wait_port
    jc .busy
    inc dx
    mov al, 0Dh             ; strobe
    out dx, al
    dec al
    out dx, al
    dec dx
    dec dx
    jmp .status
.busy:
    in al, dx
    and al, 0F8h
    xor al, 48h
    or al, 1
    mov [bp+f_ax+1], al
    jmp leave_service

int15:
    cmp ah, 4Fh
    jne .service
    stc                     ; the key stays as it is
    retf 2
.service:
    ENTER_SERVICE
    cmp ah, 86h
    je .wait
    cmp byte [p_at], 0
    je .unknown
    cmp ah, 87h
    je .move
    cmp ah, 88h
    je .extended
    cmp ah, 24h
    je .a20
    cmp ah, 0C0h
    je .table
    cmp ah, 0C2h
    je .mouse
.unknown:
    mov ah, 86h             ; not supported, like an XT
    jmp leave_error
.move:
    jmp block_move
.mouse:
    jmp mouse_service
.wait:                      ; CX:DX microseconds, rounded up to ticks
    mov ax, cx
    mov dx, 6
    mul dx
    mov bx, 5
    div bx
    inc ax
    mov cx, ax
.tick:
    mov al, [b_ticks]
.same:
    hlt
    cmp al, [b_ticks]
    je .same
    loop .tick
    jmp leave_ok
.extended:
    mov al, CM_EXT_POST+1
    call cmos_get
    mov ah, al
    push ax
    mov al, CM_EXT_POST
    call cmos_get
    pop bx
    mov ah, bh
    mov [bp+f_ax], ax
    jmp leave_ok
.a20:                       ; AL = 0 close, 1 open, 2 state, 3 how
    mov byte [bp+f_ax+1], 0
    cmp al, 1
    ja .a20_state
    shl al, 1
    out SYS_CTRL, al
    jmp leave_ok
.a20_state:
    cmp al, 2
    jne .a20_how
    in al, SYS_CTRL
    shr al, 1
    and al, 1
    mov [bp+f_ax], al
    jmp leave_ok
.a20_how:
    mov word [bp+f_bx], 3
    jmp leave_ok
.table:
    mov byte [bp+f_ax+1], 0
    mov word [bp+f_bx], system_table
    mov [bp+f_es], cs
    jmp leave_ok

system_table:
    dw 8
    db 0FCh, 1, 0, 70h, 0, 0, 0, 0

; Copies CX words. ES:SI = six descriptors: two for us, the source, the target, two for us.
cpu 286
block_move:
    cli
    in al, SYS_CTRL
    push ax
    or al, 2
    and al, 0FEh
    out SYS_CTRL, al
    mov ax, es
    mov dx, ax
    shr dx, 12
    shl ax, 4
    add ax, si
    adc dx, 0
    mov word [es:si+8], 2Fh
    mov [es:si+0Ah], ax
    mov [es:si+0Ch], dx     ; the access byte does not matter here
    mov word [es:si+20h], 0FFFFh
    mov word [es:si+22h], 0
    mov word [es:si+24h], 9B0Fh
    mov word [es:si+26h], 0
    mov ax, ss
    mov dx, ax
    shr dx, 12
    shl ax, 4
    mov word [es:si+28h], 0FFFFh
    mov [es:si+2Ah], ax
    mov dh, 93h
    mov [es:si+2Ch], dx
    mov word [es:si+2Eh], 0
    mov [b_return], sp
    mov [b_return+2], ss
    mov bl, [p_at]
    lgdt [es:si+8]
    smsw ax
    or al, 1
    lmsw ax
    jmp 20h:.protected
.protected:
    mov ax, 28h
    mov ss, ax
    mov ax, 10h
    mov ds, ax
    mov ax, 18h
    mov es, ax
    xor si, si
    xor di, di
    rep movsw
    cmp bl, 3
    je .386
    mov al, CM_SHUTDOWN     ; only a reset gets a 286 out of protected mode
    out CMOS_INDEX, al
    mov al, 9
    out CMOS_DATA, al
    mov al, 0FEh
    out KBC, al
    hlt
cpu 386
.386:
    mov ax, 28h             ; real mode keeps the limits
    mov ds, ax
    mov es, ax
    mov eax, cr0
    and al, 0FEh
    mov cr0, eax
    jmp 0F000h:.real
.real:
    mov ax, 40h
    mov ds, ax
    lss_return
cpu 8086
block_moved:                ; DS = 40h, the stack is back
    pop ax
    and al, 2
    out SYS_CTRL, al
    mov bp, sp
    mov byte [bp+f_ax+1], 0
    jmp leave_ok

; INT 15h, AH = C2h: a mouse on its own port, AL = function
mouse_service:
    cmp al, 7
    ja .bad
    mov bl, al
    mov bh, 0
    shl bx, 1
    jmp [cs:.functions+bx]
.functions dw .enable, .reset, .rate, .resolution, .type, .init, .extended, .handler
.bad:
    mov ah, 1
    jmp leave_error
.failed:
    mov ah, 3
    jmp leave_error
.ok:
    mov byte [bp+f_ax+1], 0
    jmp leave_ok
.enable:
    mov ah, 0F5h
    cmp byte [bp+f_bx+1], 0
    je .switch
    mov ah, 0F4h
.switch:
    call .open
    call mouse_send
    pushf
    call .close
    popf
    jc .failed
    jmp .ok
.init:
.reset:
    call .open
    mov ah, 0FFh
    call mouse_send
    jc .shut
    call mouse_byte
    call mouse_byte
    clc
.shut:
    pushf
    call .close
    popf
    jc .failed
    mov word [bp+f_bx], 00AAh
    jmp .ok
.rate:
    mov bl, [bp+f_bx+1]
    cmp bl, 6
    ja .bad
    xor bh, bh
    mov bl, [cs:.rates+bx]
    mov ah, 0F3h
    jmp .pair
.rates db 10, 20, 40, 60, 80, 100, 200
.resolution:
    mov bl, [bp+f_bx+1]
    mov ah, 0E8h
.pair:                      ; command AH with its data BL
    call .open
    call mouse_send
    jc .shut_pair
    mov ah, bl
    call mouse_send
.shut_pair:
    pushf
    call .close
    popf
    jc .failed
    jmp .ok
.type:
    mov byte [bp+f_bx+1], 0
    jmp .ok
.extended:
    mov al, [bp+f_bx+1]
    cmp al, 0
    je .status
    cmp al, 2
    ja .bad
    mov ah, 0E5h            ; 1 = scaling 1:1, 2 = scaling 2:1
    add ah, al
    jmp .switch
.status:
    call .open
    mov ah, 0E9h
    call mouse_send
    jc .shut_pair
    call mouse_byte
    mov [bp+f_bx], al
    call mouse_byte
    mov byte [bp+f_cx], al
    call mouse_byte
    mov [bp+f_dx], al
    call .close
    jmp .ok
.handler:
    cli
    mov ax, [bp+f_bx]
    mov [p_mouse], ax
    mov ax, [bp+f_es]
    mov [p_mouse+2], ax
    jmp .ok
.open:                      ; no interrupts from the keyboard controller while we talk to it
    cli
    mov byte [p_mousecnt], 0
    mov al, 60h
    out KBC, al
    mov al, 54h             ; the keys wait
    out KBD_DATA, al
.drain:
    in al, KBC
    test al, 1
    jz .open_done
    in al, KBD_DATA
    jmp .drain
.open_done:
    ret
.close:
    mov al, 60h
    out KBC, al
    mov al, 47h
    out KBD_DATA, al
    ret

mouse_send:                 ; AH = byte. CF set when nobody answers
    mov al, 0D4h
    out KBC, al
    mov al, ah
    out KBD_DATA, al
mouse_byte:                 ; returns AL
    push cx
    mov cx, 8000
.wait:
    in al, KBC
    test al, 1
    jnz .got
    loop .wait
    pop cx
    stc
    ret
.got:
    in al, KBD_DATA
    pop cx
    clc
    ret

int18:                      ; a boot sector gives up: go on with the next device
    sti
    cld
    mov ax, 40h
    mov ds, ax
    xor ax, ax
    mov ss, ax
    mov sp, 7C00h
    mov bl, [p_next]
    xor bh, bh
    jmp int19.skip

int1a:
    ENTER_SERVICE
    cmp ah, 5
    ja .bad
    mov bl, ah
    xor bh, bh
    shl bx, 1
    jmp [cs:.functions+bx]
.functions dw .get, .set, .get_time, .set_time, .get_date, .set_date
.bad:
    jmp leave_error
.get:
    cli
    mov ax, [b_ticks]
    mov [bp+f_dx], ax
    mov ax, [b_ticks+2]
    mov [bp+f_cx], ax
    xor al, al
    xchg al, [b_midnight]
    mov [bp+f_ax], al
    jmp leave_ok
.set:
    cli
    mov [b_ticks], dx
    mov [b_ticks+2], cx
    mov byte [b_midnight], 0
    jmp leave_ok
.get_time:
    mov al, 4
    call cmos_get
    mov [bp+f_cx+1], al
    mov al, 2
    call cmos_get
    mov [bp+f_cx], al
    xor al, al
    call cmos_get
    mov [bp+f_dx+1], al
    mov byte [bp+f_dx], 0
    jmp leave_ok
.set_time:
    mov al, 4
    mov ah, ch
    call cmos_set
    mov al, 2
    mov ah, cl
    call cmos_set
    xor al, al
    mov ah, [bp+f_dx+1]
    call cmos_set
    jmp leave_ok
.get_date:
    mov al, 9
    call cmos_get
    mov [bp+f_cx], al
    mov byte [bp+f_cx+1], 19h
    cmp al, 80h
    jae .month
    mov byte [bp+f_cx+1], 20h
.month:
    mov al, 8
    call cmos_get
    mov [bp+f_dx+1], al
    mov al, 7
    call cmos_get
    mov [bp+f_dx], al
    jmp leave_ok
.set_date:
    mov al, 9
    mov ah, cl
    call cmos_set
    mov al, 8
    mov ah, [bp+f_dx+1]
    call cmos_set
    mov al, 7
    mov ah, [bp+f_dx]
    call cmos_set
    jmp leave_ok

; ==================================================================
; Tables
; ==================================================================
vectors:
    dw 08h*4, int08, 09h*4, int09, 0Ah*4, irq_unused, 0Bh*4, irq_unused, 0Ch*4, irq_unused
    dw 0Dh*4, irq_unused, 0Eh*4, int0e, 0Fh*4, irq_unused, 10h*4, int10, 11h*4, int11
    dw 12h*4, int12, 13h*4, int13, 14h*4, int14, 15h*4, int15, 16h*4, int16, 17h*4, int17
    dw 18h*4, int18, 19h*4, int19, 1Ah*4, int1a, 1Eh*4, diskette_table
    dw 70h*4, irq_unused_2, 71h*4, int71, 72h*4, irq_unused_2, 73h*4, irq_unused_2, 74h*4, int74
    dw 75h*4, irq_unused_2, 76h*4, irq_unused_2, 77h*4, irq_unused_2, 0FFFFh

mode_control db 2Ch, 28h, 2Dh, 29h, 2Ah, 2Eh, 1Eh, 29h
drive_formats dw 4F12h, 2709h, 4F0Fh, 4F09h    ; types 4, 1, 2, 3
diskette_table db 0DFh, 2, 25h, 2, 15, 1Bh, 0FFh, 54h, 0F6h, 15, 8

modifiers db 2Ah, 2, 36h, 1, 1Dh, 4, 38h, 8, 3Ah, 40h, 45h, 20h, 46h, 10h, 52h, 80h

;             0   1   2    3    4    5    6    7    8    9    A    B    C    D    E  F
keys_plain db 0, 27, '1', '2', '3', '4', '5', '6', '7', '8', '9', '0', '-', '=', 8, 9
           db 'qwertyuiop[]', 13, 0, 'as'
           db 'dfghjkl;', 27h, '`', 0, '\zxcv'
           db 'bnm,./', 0, '*', 0, ' ', 0
keys_shift db 0, 27, '!@#$%^&*()_+', 8, 0
           db 'QWERTYUIOP{}', 13, 0, 'AS'
           db 'DFGHJKL:"~', 0, '|ZXCV'
           db 'BNM<>?', 0, '*', 0, ' ', 0
keys_ctrl  db 03h, 0, 07h, 1Eh, 0Ch, 1Fh, 0Eh, 7Fh, 1Ah, 1Bh, 1Bh, 1Dh, 1Ch, 10, 2Bh, 1Ch, 39h, ' '
keys_pad   db '789-456+1230.'
keys_ctrl_pad db 77h, 8Dh, 84h, 8Eh, 73h, 8Fh, 74h, 90h, 75h, 91h, 76h, 92h, 93h

msg_banner      db 'TactBIOS v0.2', 13, 10, 'TactCraft Personal Computer, ', 0
msg_memory      db 13, 'Memory test: ', 0
msg_kb          db ' KB', 0
msg_mb          db ' MB', 0
msg_extended    db ' + ', 0
msg_ok          db ' OK', 13, 10, 0
msg_drives      db 13, 10, 'Drives:', 13, 10, 0
msg_indent      db '  ', 0
msg_serial      db 'COM', 0
msg_printer     db 'LPT', 0
msg_empty       db 'empty', 0
msg_absent      db 'not installed', 0
msg_keys        db 13, 10, 'Press F8 for the boot menu, DEL to enter setup', 13, 10, 0
msg_newline     db 13, 10, 0
msg_dot         db '. ', 0
msg_no_system   db 13, 10, 'No operating system found.', 13, 10
                db 'Insert a system disk, or press a key for the boot menu, DEL for setup.', 13, 10, 0
not_bootable    db 'not a bootable disk'
.end:
msg_menu_title  db 'TactBIOS - Boot menu', 0
msg_menu_help   db 'Arrows or 1-4 select, ENTER boots, ESC follows the boot order', 0
msg_setup_title db 'TactBIOS - Setup', 0
msg_setup_help  db 'Up/Down select, Left/Right change, F10 saves and restarts, ESC discards', 0
msg_19          db '19', 0
msg_20          db '20', 0
name_card       db 'Memory card A:    ', 0
name_a          db 'Floppy drive A:   ', 0
name_b          db 'Floppy drive B:   ', 0
name_c          db 'Hard disk C:      ', 0
name_d          db 'Hard disk D:      ', 0
name_none       db 'None              ', 0
lbl_year        db 'Year               ', 0
lbl_month       db 'Month              ', 0
lbl_day         db 'Day                ', 0
lbl_hour        db 'Hour               ', 0
lbl_minute      db 'Minute             ', 0
lbl_boot1       db 'First boot device  ', 0
lbl_boot2       db 'Second boot device ', 0
lbl_boot3       db 'Third boot device  ', 0

times 0FFF0h-($-$$) db 0FFh
    jmp 0F000h:start        ; the CPU starts here
    db '12/24/90'
    db 0FFh
    db 0FEh                 ; model: XT
    db 0
