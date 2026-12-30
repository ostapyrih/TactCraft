Network for DOS, collected by Hayloft
=====================================

You need a network card (NE1000 or NE2000), a T-connector on it and coaxial cable to
the next computer. Both ends of the whole cable need a terminator.

INSTALL       copies everything to C:\NET. Without a hard disk use a copy of
              this floppy, because NET writes its settings next to itself:
              DISKCOPY makes one
NET 5         starts the network; this computer is number 5, 192.168.1.5
NET           the same with the last number. Add the line CALL NET to
              C:\FDAUTO.BAT and it starts together with the computer
PING 192.168.1.7   asks computer number 7 for an answer
SHARE         offers the directory C:\SHARE to all others. Without an
              installed network it offers all drives
FTP 192.168.1.7    opens what number 7 offers. User guest, password guest.
              DIR, CD, GET file, PUT file, QUIT
CHAT          waits for a call; CHAT 7 calls number 7. Alt+X ends it
MOZAIKA 192.168.1.7   shows the web pages of number 7. F1 explains the keys.
              Vikna has the same in a window
WEBSRV        shows your own pages to the others. They are in C:\WEB, the
              first one is INDEX.HTM. Another directory: WEBSRV A:\
PKTTOOL       listens to what goes over the cable: PKTTOOL SNIFF 0x60
GATE 1        joins two networks through a radio modem at COM1

DOS runs one program at a time. A computer answers PING, FTP, CHAT and browsers only
while a network program is running on it. For files that should always be
there, leave one computer with SHARE or WEBSRV running.

Vikna, the graphical shell of MidSoft, has a Network menu for all this.

GATE: put a radio modem on one computer of each network and run GATE on both.
All computers of both networks need different numbers. Set the modem to 9600
baud first: TERM, then BAUD 9600. GATE 1 7 uses link number 7, for others on
the same frequency. A null modem cable works too. Never join the same two
networks twice.

NE1000.COM and NE2000.COM are Crynwr packet drivers, free under the GNU GPL version 1, see
COPYING.DOC.
PING, FTP, FTPSRV, NC and PKTTOOL are mTCP by Michael B. Brutman, free under
the GNU GPL version 3, see COPYING.TXT. Both come unchanged and without any
warranty. Their source code is at
https://github.com/ostapyrih/TactCraft in emulator/tools/network

Your own programs can use the packet driver at interrupt 60h. GATE.ASM,
in emulator/src/main/dos there, shows how.
