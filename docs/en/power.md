---
description: "Power, UPS and heat of computers in TactCraft, and how it works with VoltCraft."
---
Without the mod [VoltCraft](https://github.com/ostapyrih/VoltCraft) everything runs by itself, and you can go straight to “Heat”.

## Plugging in

1. Place a VoltCraft socket within **3 blocks** and give it 230 V.
2. Craft a **mains cord** of VoltCraft, one for each device.
3. Click the device with the cord, then the socket, or the other way round.

| Cord of VoltCraft | Recipe | For |
|---|---|---|
| **earthed**, 16 A | 3 insulated copper cables, 2 copper ingots, 2 rubber sheets | everything |
| **thin**, 2.5 A | 3 insulated copper cables, 2 copper ingots, 1 rubber sheet | only radio modem, telephone modem, network hub, network switch, microwave dish and charger |
| **low voltage, 12 V** | see [Charging](palmtop.html#charging) | only the palmtop, with an adapter for 12 V |

**To pull a cord out,** press <kbd>Shift</kbd> + use with an empty hand on the device. You get the cord back.

**The monitor is plugged in apart** from the computer and needs a cord of its own.

**The cabinet of a mobile tower** needs a three-phase socket.

Keyboards, mice, antennas, the switch box for 4 computers, poles and boxes are not plugged in. Telephones get their power from the exchange. The page of [each block](items.html) says whether it needs power.

## When the power fails

- The computer goes off. What was in memory is lost, **files on disks stay**.
- The {% include i.html id="ups" %} goes into the case and keeps a computer with a green monitor running for about **13 minutes**. It beeps while there is no power and charges while there is.
- The {% include i.html id="exchange_battery" %} does the same for a telephone exchange: click the exchange with it.
- The {% include i.html id="battery_cabinet" %} feeds towers, centres, dishes, repeaters and exchanges, see [Mobile network](mobile.html#when-the-power-fails).

## How much it takes

A computer with a hard disk and a green monitor takes about 110 W, and 25 W more while the disk spins up. The case window shows how much it is now.

## Heat

The case window shows the temperature too. The VoltCraft multimeter, oscilloscope and thermal camera do as well.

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
