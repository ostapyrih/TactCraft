; Strings where they are used, for PBX and MSC

; A string that the code next to it uses
%macro STRING 2+            ; register, text
    [section .data]
%%s: db %2, 0
    __SECT__
    mov %1, %%s
%endmacro
%macro MSG 1+               ; to the message
    STRING si, %1
    call m_string
%endmacro
%macro IS 1                 ; ZF if the word is this
    STRING di, %1
    call same
%endmacro
