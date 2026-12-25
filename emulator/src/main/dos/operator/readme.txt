Sota Telecom: a mobile network of your own
==========================================

THE RACKS
  Switching centre   connects calls. MSC runs it. Connect it to COM1
  Register           knows the subscribers. HLR opens it. Connect it to COM2
  Tower              a cabinet with carrier modules, a cell antenna on a mast
  Join them with trunk cables: register, towers and, if you like, a telephone
  exchange go to the switching centre. Where no cable can go, use a pair of
  microwave dishes and aim them at each other with a screwdriver.

START
  0. Type INSTALL. It copies the programs to disk C:
  1. Click the register with SIM cards, telephones of the first generation and
     pagers: each gets a number.
  2. Run MSC and leave it running. DOS runs one program at a time, so the
     network works only while MSC does.
  3. Switch a telephone on near a tower.

MSC [port]   HELP lists its commands. It writes MSC.LOG and MSC.CFG next to
             itself, so it needs a hard disk or a copy of this floppy.
VMSC [port]  the same as MSC, with windows and a mouse, for MidSoft Vikna. Both
             share MSC.CFG and MSC.LOG, so change over when you like.
HLR [port]   a terminal to the register: LIST, NUM, BAR, UNBAR, DEL, NAME.
             Esc quits. A second serial port is not a must: the register can
             take the cable of the centre for a moment, or have its own
             computer.

THE TOWER has a serial port, too. TERM and then:
  CHAN 12      carrier 12. Neighbours need different ones, or they disturb
               each other
  MODE GSM     or MODE 1G
  POWER 20     watts
  ON, OFF, STATUS

LANDLINE     with a telephone exchange at the switching centre, telephones of
             both kinds can call each other. The exchange needs PBX 1.2.

MSC.TXT describes the switching centre for programmers, MSC.ASM is the source.
