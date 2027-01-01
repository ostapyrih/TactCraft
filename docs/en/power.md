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
| **earthed**, 16 A | 3 insulated copper cables, 2 copper ingots, 2 rubber sheets | everything that has no adapter |
| **low voltage**, 3 A | 2 enameled copper magnet wires, 2 iron nuggets, rubber sheet, black dye: makes 2 | small devices, through a [power adapter](#small-devices-and-adapters) |

## Small devices and adapters

Small devices take low voltage, so they need two things of VoltCraft: a **power adapter** in the socket and a **low-voltage cord**.

1. Click the socket with the adapter.
2. Click the device with the cord, then the adapter. They may be 3 blocks apart.

| Adapter | Devices |
|---|---|
| **12 V**, red stripe | {% include i.html id="radio_modem" %}, {% include i.html id="phone_modem" %}, {% include i.html id="network_hub" %}, {% include i.html id="speakers" %}, {% include i.html id="console_8bit" %}, {% include i.html id="mcu_programmer" %}, {% include i.html id="palmtop_dos" %} |
| **16 V**, green stripe | {% include i.html id="ender_archive" %} |
| **21 V**, purple stripe | {% include i.html id="network_switch" %} |
| **24 V**, yellow stripe | {% include i.html id="phone_charger" %}, {% include i.html id="microwave_dish" %} |

The plug is the same on all of them. With the wrong adapter the device stays off, and VoltCraft tells you which voltage it needs. Nothing breaks: take the right one and it works.

**Updating from 0.19.2 or older?** These devices lose their old cords: you find them as items at the socket. Connect the devices again through adapters.

## Good to know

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
