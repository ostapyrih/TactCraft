---
description: "Power, UPS and heat of computers in TactCraft, and how it works with VoltCraft."
---
Without the mod [VoltCraft](https://github.com/ostapyrih/VoltCraft) everything runs by itself, and you can go straight to “Heat”.

## Plugging in

1. Place a VoltCraft socket within **3 blocks** and give it 230 V.
2. <kbd>Shift</kbd> + use with an **empty hand** on the device: you hold its plug.
3. Click the socket.

Every device has its own plug. **The monitor is plugged in apart** from the computer.

The mains feed computers, monitors, printers, radio modems, telephone modems, exchanges, chargers, base stations, repeaters, analysers and jammers. Telephones get theirs from the exchange.

## When the power fails

- The computer goes off. What was in memory is lost, **files on disks stay**.
- The {% include i.html id="ups" %} goes into the case and keeps a computer with a green monitor running for about **13 minutes**. It beeps while there is no power and charges while there is.
- The {% include i.html id="exchange_battery" %} does the same for a telephone exchange: click the exchange with it.

## How much it takes

A computer with a hard disk and a green monitor takes about 110 W, and 25 W more while the disk spins up. The case window shows how much it is now.

## Heat

The case window shows the temperature too. From VoltCraft 0.7.1 its multimeter, oscilloscope and thermal camera do as well.

| Temperature | What happens |
|---|---|
| up to 55 °C | all is well |
| above 55 °C | smoke, memory errors, programs may break |
| 70 °C | the computer switches off |
| below 60 °C | it can be switched on again |

**To keep it cool:**

- do not wall the case in, leave its sides free;
- do not pack several computers together, least of all in a desert;
- add a {% include i.html id="case_fan" %};
- none lasts long in the Nether.
