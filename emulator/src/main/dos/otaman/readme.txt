Otaman Commander 1.0, two folders side by side
==============================================

OC            starts it right from this floppy
INSTALL       copies it to the hard disk, so that OC works everywhere
INSTALL AUTO  the same, and it starts together with the computer

It is made for computers without a mouse. Tab goes to the other side,
the arrows choose, Enter opens. The bottom line shows what F1 to F10 do:
F5, for example, copies the chosen file to the folder on the other side.
Ins marks several files. What you type is a command for DOS.

Otaman only opens other programs. They come on their own floppies:

    EDIT          Office (MidSoft) or Programming (Borshland)
    COMM          COMM (Hayloft)
    BBS           BBS (Hayloft)
    PBX           PBX (Dzvin Systems)
    MSC           Operator (Sota Telecom)
    TERM, XFER    FreeDOS
    NET           Network (Hayloft): its INSTALL copies it to the hard disk

Copy them to the hard disk, for example

    copy b:edit.com c:\freedos

and F2 shows them. Without EDIT F4 does not work, without XFER files
cannot be sent.

If you no longer want Otaman to start by itself, take the last line out
of C:\FDAUTO.BAT with EDIT and delete C:\FREEDOS\OC.AUT.

The source is in OC.ASM and SHELL.INC. It is written for NASM, which is
not on the programming floppy.
