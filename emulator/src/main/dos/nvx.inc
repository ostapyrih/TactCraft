; What the programs of Novak NetWork for DOS share with NVX, the resident part that makes drive F:.
; Its services at INT 2Fh, AH = NVX_ID:
;   AL = 0  is it there? AL = 0FFh, BX = 'NV', ES:DI -> info
;   AL = 1  a request to the server. DL = function, DS:SI -> CX bytes. Carry: AL = DOS error. Else ES:DI -> CX bytes of answer
;   AL = 2  look for servers. ES:DI -> CX entries of FOUND_SIZE bytes: address, name
;   AL = 3  choose the server with the address at DS:SI
; All registers but BP, DS and SS may change.

NVX_ID          equ 0D7h
NAME_SIZE       equ 16
FOUND_SIZE      equ 6 + NAME_SIZE
INFO_DRIVE      equ 0               ; letter
INFO_SERVER     equ 1               ; address
INFO_NAME       equ 7               ; of the server

HELLO           equ 1
LOGIN           equ 2
LOGOUT          equ 3
WHO             equ 4
PASSWORD        equ 5
USERLIST        equ 6
RIDDLE          equ 7
OPEN            equ 16
CLOSE           equ 17
READ            equ 18
WRITE           equ 19
RESIZE          equ 20
SAVE            equ 21
FIND_FIRST      equ 22
FIND_NEXT       equ 23
GET_ATTRIBUTES  equ 24
SET_ATTRIBUTES  equ 25
MAKE_DIRECTORY  equ 26
REMOVE_DIRECTORY equ 27
DELETE          equ 28
RENAME          equ 29
SPACE           equ 30

NO_LOGIN        equ 0F0h
