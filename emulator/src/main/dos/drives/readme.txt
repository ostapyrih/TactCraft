Hayloft Drives: more drives for DOS
===================================

MEMORY CARDS
  A palmtop needs nothing: a card in its slot is drive A:
  A desktop computer needs the card reader and its driver:
             INSTALL CARD
  Restart, and the reader has a letter, for example D:
  New cards are formatted. Do not use FORMAT on them.

PORTABLE FLOPPY DRIVE
  Connect it to a COM port with a serial cable. It takes 3.5" floppies.
             INSTALL LINK         at COM1
             INSTALL LINK 2       at COM2
  Restart, and it has a letter, for example D:
  No computer can start from it: the drive appears only with DOS.

THE DRIVES OF ANOTHER COMPUTER
  1. Connect the two with a serial cable.
  2. On the one that lends its drives:  DRVLINK      or DRVLINK 2 at COM2
     It does nothing else meanwhile. Esc stops it.
  3. The other one needs INSTALL LINK, once. It gets three letters:
             D:  hard disk of the other computer, or a portable drive
             E:  its drive A:
             F:  its drive B:
  DIR, COPY and INSTALL work there as everywhere, only slower: about 8 KB
  a second. While nobody lends a drive it is "not ready".

BATTERY OF A PALMTOP
  BATTERY shows how full it is and how long it lasts. New palmtops have it.
             INSTALL BATTERY      for an older one

COM PORT IN USE  The driver needs the port only while you use its drives.
                 A modem at the same port has to be unplugged.

The language of the cable is in DRVLINK.INC, for programs of your own.
