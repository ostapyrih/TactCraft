MidSoft Vikna 2.1, a graphical shell for DOS
============================================

VIKNA         starts it right from this floppy
INSTALL       copies it to the hard disk. From then on it starts together
              with the computer
INSTALL MANUAL  the same, but it starts only when you type VIKNA
MOUSE         the driver for a mouse. Start it once, before VIKNA.
              After INSTALL the computer does it for you

It needs a 286. An EGA or VGA card shows 16 colours, a CGA card two, and
a green screen shows the same with characters. For an XT there is Otaman
Commander, from Otaman Computing.

Click a picture twice to open it. Without a mouse the arrows choose and
Enter opens. Esc returns to the desktop, F10 opens the menu and F1 shows
all keys.

MOUSE finds a round PS/2 mouse, or one at COM1 or COM2. It takes the
port for itself, so do not use a modem at the same one.

Vikna only opens other programs. They come on their own floppies:

    EDIT          Office (MidSoft) or Programming (Borshland)
    COMM          COMM (Hayloft)
    BBS           BBS (Hayloft)
    PBX           PBX (Dzvin Systems)
    MSC           Operator (Sota Telecom)
    TERM, XFER    FreeDOS
    NET           Network (Hayloft): its INSTALL copies it to the hard disk.
                  Everything in the Network menu needs it, and a network card

Copy them to the hard disk, for example

    copy b:edit.com c:\freedos

and they appear on the desktop. Without EDIT Vikna cannot open texts,
without XFER it cannot send files. To put any other program on the
desktop, choose it in its folder and take "Add to desktop" from the
File menu. The list is kept in VIKNA.INI next to VIKNA.COM.

After changing a floppy press F9.

What you add to C:\FDAUTO.BAT yourself, such as CALL NET, belongs above the
line VIKNA. What is below waits until you leave Vikna.

If you no longer want Vikna to start by itself, take the last line out
of C:\FDAUTO.BAT with EDIT and delete C:\FREEDOS\VIKNA.AUT.

The source is in VIKNA.ASM, SHELL.INC, MOUSE.ASM and the two files with
pictures. It is written for NASM, which is not on the programming floppy.
