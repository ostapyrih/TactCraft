---
heading: "SHARE"
description: "Opens your directory to other computers: they take files with FTP."
floppies: [net]
run: "share"
guides: [network]
programs: [net, ftp, workgrp]
---
1. Start the network with `net`.
2. Put files into `C:\SHARE`. It makes the directory by itself.
3. Type `share` and leave the computer running.

Others open it with `ftp 192.168.1.5`, where 5 is the number of this computer. User `guest`, password `guest`. They can **leave** files, too.

> While `SHARE` runs, the computer is busy. A computer of its own is best for shared files.
{: .warn}

If the network is not installed on a hard disk, `SHARE` opens **all** drives.
