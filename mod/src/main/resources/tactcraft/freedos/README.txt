fdsetup.img is the FreeDOS installer floppy of TactCraft, fdcard.img the memory
card that does the same for a palmtop.

The programs on them come unmodified from the FreeDOS 1.4 Floppy Edition; the
start-up scripts, TERM.COM, XFER.COM, DISKCOPY.COM and ASK.COM are TactCraft's (source: emulator/src/main/dos). FreeDOS is free software, mostly under the GNU
General Public License 2 (COPYING.txt), and comes with no warranty. The source
code of exactly these programs:
  https://github.com/ostapyrih/TactCraft/tree/main/emulator/tools/freedos
More about FreeDOS:
  https://www.freedos.org/download/
  https://www.ibiblio.org/pub/micro/pc-stuff/freedos/files/distributions/1.4/
Build it again with: gradle :emulator:freedosFloppy
