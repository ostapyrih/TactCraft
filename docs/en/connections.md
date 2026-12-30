---
description: "All ports, cables and lengths in TactCraft: what connects to what."
---
One rule for everything: **click the first device with the cable, then the second.** The order does not matter. When there is no port, first put the card that has it into the case.

## The whole table

| Connect | To | With | Length | Needed in the case |
|---|---|---|---|---|
| {% include i.html id="monitor_mono" %} | computer | {% include i.html id="video_cable" %} | 4 | {% include i.html id="card_mda" %} |
| {% include i.html id="monitor_color" %} | computer | {% include i.html id="video_cable" %} | 4 | {% include i.html id="card_cga" %} |
| {% include i.html id="keyboard_xt" %} | computer | its own cord, by itself | 3 | nothing |
| {% include i.html id="keyboard_at" %} | 286, 386 | its own cord, by itself | 3 | nothing |
| {% include i.html id="keyboard_ps2" %} | 386 | its own cord, by itself | 3 | nothing |
| {% include i.html id="mouse_ps2" %} | 386 | its own cord, Shift + empty hand | 3 | nothing |
| {% include i.html id="mouse_serial" %} | computer | its own cord, Shift + empty hand | 3 | {% include i.html id="card_serial_at" %} |
| {% include i.html id="monitor_ega" %} | computer | {% include i.html id="video_cable" %} | 4 | {% include i.html id="card_ega" %} |
| {% include i.html id="monitor_vga" %} | computer | {% include i.html id="vga_cable" %} | 4 | {% include i.html id="card_vga" %} |
| Another computer | computer | {% include i.html id="serial_cable" %} | 12 | {% include i.html id="card_serial" %} in both |
| {% include i.html id="radio_modem" %} | computer | {% include i.html id="serial_cable" %} | 12 | {% include i.html id="card_serial" %} |
| {% include i.html id="phone_modem" %} | computer | {% include i.html id="serial_cable" %} | 12 | {% include i.html id="card_serial" %} |
| {% include i.html id="phone_exchange" %} | computer | {% include i.html id="serial_cable" %} | 12 | {% include i.html id="card_serial" %} |
| {% include i.html id="repeater" %} | computer, only to set it up | {% include i.html id="serial_cable" %} | 12 | {% include i.html id="card_serial" %} |
| {% include i.html id="spectrum_analyzer" %} | computer, if you like | {% include i.html id="serial_cable" %} | 12 | {% include i.html id="card_serial" %} |
| {% include i.html id="palmtop_dos" %} | computer or modem | {% include i.html id="serial_cable" %} | 12 | {% include i.html id="card_serial" %} |
| {% include i.html id="portable_floppy_drive" %} | palmtop or computer | {% include i.html id="serial_cable" %} | 12 | {% include i.html id="card_serial" %} |
| {% include i.html id="memory_card_512k" %} | palmtop, or the slot at the back of a computer | by hand | | {% include i.html id="card_memory_reader" %} |
| {% include i.html id="phone_charger" %} with a telephone | computer | {% include i.html id="phone_data_cable" %} | 12 | {% include i.html id="card_serial" %} |
| {% include i.html id="printer_dot_matrix" %} | computer | {% include i.html id="parallel_cable" %} | 4 | {% include i.html id="card_parallel" %} |
| A computer in a [network](network.html) | the next computer | {% include i.html id="network_coax_cable" %} | 32 | {% include i.html id="card_ne1000" %} and a {% include i.html id="bnc_tee" %} on its port |
| A computer with {% include i.html id="card_ne2000" %} | {% include i.html id="network_hub" %}, {% include i.html id="network_switch" %} | {% include i.html id="network_utp_cable" %} | 100 | {% include i.html id="card_ne2000" %} |
| Antenna or its mast | radio device | {% include i.html id="coax_cable" %} | 32 | |
| Telephone, payphone, telephone modem | {% include i.html id="phone_exchange" %} | {% include i.html id="phone_cable" %} | 64 per span | |
| {% include i.html id="phone_distribution_box" %} | {% include i.html id="phone_exchange" %} | {% include i.html id="phone_cable_multi" %} | 64 per span | |
| Second exchange | {% include i.html id="phone_exchange" %} | {% include i.html id="trunk_cable" %} | 64 per span | |
| {% include i.html id="msc_rack" %} | a computer | {% include i.html id="serial_cable" %} | 12 | {% include i.html id="card_serial" %} |
| {% include i.html id="hlr_rack" %} | a computer, only to set it up | {% include i.html id="serial_cable" %} | 12 | {% include i.html id="card_serial" %} |
| {% include i.html id="hlr_rack" %}, {% include i.html id="bts_cabinet" %}, {% include i.html id="phone_exchange" %} | {% include i.html id="msc_rack" %} | {% include i.html id="trunk_cable" %} | 64 per span | |
| {% include i.html id="cell_antenna_omni" %}, {% include i.html id="cell_antenna_sector" %} | {% include i.html id="bts_cabinet" %} | {% include i.html id="coax_cable" %} | 32 | |
| Computer, monitor and everything else on the mains | VoltCraft socket | [mains cord](power.html) | 3 | |

## Typical setups

**Computer**

{% include chain.html c="monitor_mono|video_cable:4|pc_case_xt|:3|keyboard_xt" %}

**Two computers side by side**

{% include chain.html c="pc_case_xt|serial_cable:12|pc_case_xt" %}

**Computer on the radio**

{% include chain.html c="pc_case_xt|serial_cable:12|radio_modem|coax_cable:32|antenna_yagi" %}

**Network:** terminators at both ends

{% include chain.html c="bnc_terminator|pc_case_xt|network_coax_cable:32|pc_case_xt|network_coax_cable:32|pc_case_xt|bnc_terminator" %}

**Telephones**

{% include chain.html c="pc_case_xt|serial_cable:12|phone_exchange|phone_cable:64|phone_rotary" %}

**A telephone far away**

{% include chain.html c="phone_exchange|phone_cable:64|phone_pole_top|phone_cable:64|phone_junction_box|phone_cable:64|phone_desk" %}

**Computer on the telephone**

{% include chain.html c="pc_case_xt|serial_cable:12|phone_modem|phone_cable:64|phone_exchange" %}

**Repeater:** first the antenna that receives, then the one that sends

{% include chain.html c="antenna_whip|coax_cable:32|repeater|coax_cable:32|antenna_whip" %}

**[Mobile network](mobile.html)**

{% include chain.html c="pc_case_xt|serial_cable:12|msc_rack|trunk_cable:64|bts_cabinet|coax_cable:32|cell_antenna_omni" %}

**Printer**

{% include chain.html c="pc_case_xt|parallel_cable:4|printer_dot_matrix" %}

## Connectors at the back

![Cards and cables at the back](../images/ports.png)

The back shows the cards you put in. Point at a connector and the game tells you what it is.

| Label | Comes from | Plug in |
|---|---|---|
| Keyboard (DIN-5) | motherboard | keyboard |
| MDA (DE-9) | MDA video card | green monitor |
| CGA (DE-9) | CGA video card | colour monitor |
| COM1, COM2… (DB-25) | each serial card | modems, exchange, another computer |
| LPT1 (DB-25) | printer card | printer |
| Network (BNC) | network card | a T-connector, and into it the cable and a terminator |

- **Several devices on COM?** Add another serial card: one card, one port. Programs take the number of the port at the end, as in `TERM 2`.
- **COM1 and COM3** cannot work at the same time, nor can **COM2 and COM4**. Real computers were like that.

## Taking cables off

| What | How |
|---|---|
| A cable at the case | screwdriver on its connector at the back |
| The cable of a monitor | screwdriver on the monitor |
| Cables of a modem, radio, exchange or box | screwdriver on the device, one at a time |
| Mains cord | Shift + empty hand on the device |
| Keyboard to another computer | Shift + empty hand on the keyboard, then click the case |
