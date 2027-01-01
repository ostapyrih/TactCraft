Network for DOS, collected by Hayloft
=====================================

You need a network card (NE1000 or NE2000), a T-connector on it and coaxial cable to
the next computer. A computer without a card can come in by radio, see NETCOM. Both ends of the whole cable need a terminator.

INSTALL       copies everything to C:\NET. Without a hard disk use a copy of
              this floppy, because NET writes its settings next to itself:
              DISKCOPY makes one
NET 5         starts the network; this computer is number 5, 192.168.1.5
NET           the same with the last number. Add the line CALL NET to
              C:\FDAUTO.BAT and it starts together with the computer
NET AUTO      asks a server for a free number, if there is one that gives them
NET TEST      looks where the network is broken: card, cable, address, router,
              names. NET TEST 7 also asks number 7 for an answer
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
NETCOM 1      a network card made of COM1, for computers without one: a radio
              modem there, or a null modem cable to a computer with GATE. NET
              does it by itself when there is no card. NETCOM 1 7 takes link
              number 7, NETCOM STOP gives the port back
GATE 1        joins two networks through a radio modem at COM1
ROUTE 1.1 2.1 joins networks 1 and 2 through two cards in this computer
TRACERT 2.5   shows every router on the way to 2.5, and where it ends

Where a number is wanted, 7 is 192.168.1.7 and 2.5 is number 5 in network 2,
192.168.2.5. CHAT, MOZAIKA and NET TEST also take the names that a Novak
server knows.

DOS runs one program at a time. A computer answers PING, FTP, CHAT and browsers only
while a network program is running on it. For files that should always be
there, leave one computer with SHARE or WEBSRV running.

Vikna, the graphical shell of MidSoft, has a Network menu for all this.

ROUTE: number 1 of a network is its router, unless NET is told another one:
NET 2.5 GATE 9. Type NET 2.5 on the computers of network 2. More networks
follow as pairs of network and next router, * is for all others:
ROUTE 1.1 2.1 3 2.9. ROUTE alone does the same as last time. It needs the
whole computer. GATE makes one network out of two, ROUTE keeps them apart.

Many networks go into a file, up to 256 of them. Notes follow a ;
    10.1.0.1/24              ; the first card of this computer
    10.2.0.1/24              ; the second one
    10.3.0.0/16   10.2.0.9   ; everything from 10.3.0.0 to 10.3.255.255
    *             10.1.0.7   ; all others
ROUTE CHECK CITY.CFG looks for mistakes and shows the table, ROUTE LOAD
CITY.CFG starts with it, ROUTE WAY 10.3.7.5 shows which line counts: the one
with the longest mask. T shows the table while it runs, with what has passed.
The other computers there: NET 10.1.0.5/24. Without / it is /24.

GATE: put a radio modem on one computer of each network and run GATE on both.
All computers of both networks need different numbers. Set the modem to 9600
baud first: TERM, then BAUD 9600. GATE 1 7 uses link number 7, for others on
the same frequency. A null modem cable works too. Never join the same two
networks twice.

NETCOM: one computer with a card runs GATE, and any number of palmtops and
others come in by radio through it, with the same frequency, speed and link
number. They share up to 1000 characters in a second. While NETCOM runs,
other programs should leave the port alone.

NE1000.COM and NE2000.COM are Crynwr packet drivers, free under the GNU GPL version 1, see
COPYING.DOC.
PING, FTP, FTPSRV and NC are mTCP by Michael B. Brutman, free under
the GNU GPL version 3, see COPYING.TXT. Both come unchanged and without any
warranty. Their source code is at
https://github.com/ostapyrih/TactCraft in emulator/tools/network

Your own programs can use the packet driver at interrupt 60h. GATE.ASM,
in emulator/src/main/dos there, shows how.
