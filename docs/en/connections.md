---
description: "All ports, cables and lengths in TactCraft: what connects to what."
---
One rule for everything: **click the first device with the cable, then the second.** The order does not matter. When there is no port, first put the card that has it into the case.

## Typical setups

**Computer**

{% include chain.html c="monitor_mono|video_cable:4|pc_case_xt|:3|keyboard_xt" %}

**Two computers side by side**

{% include chain.html c="pc_case_xt|serial_cable:12|pc_case_xt" %}

**Computer on the radio**

{% include chain.html c="pc_case_xt|serial_cable:12|radio_modem|coax_cable:32|antenna_yagi" %}

**Network:** terminators at both ends

{% include chain.html c="bnc_terminator||pc_case_xt|network_coax_cable:32|pc_case_xt|network_coax_cable:32|pc_case_xt||bnc_terminator" %}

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

**[Television](tv.html)**

{% include chain.html c="tv_color|av_cable:8|pc_case_xt" %}

**[Speakers](sound.html)**

{% include chain.html c="speakers|audio_cable:4|pc_case_xt" %}

**Printer**

{% include chain.html c="pc_case_xt|parallel_cable:4|printer_dot_matrix" %}

## To a computer

| What | With | Blocks, up to | Needed in the case |
|---|---|---|---|
| {% include i.html id="monitor_mono" %} | {% include i.html id="video_cable" %} | 4 | {% include i.html id="card_mda" %} |
| {% include i.html id="monitor_color" %} | {% include i.html id="video_cable" %} | 4 | {% include i.html id="card_cga" %} |
| {% include i.html id="tv_color" %} | {% include i.html id="av_cable" %} | 8 | {% include i.html id="card_cga" %} |
| {% include i.html id="speakers" %} | {% include i.html id="audio_cable" %} | 4 | {% include i.html id="card_sound" %} |
| {% include i.html id="tv_color" %}, sound | {% include i.html id="audio_rca_cable" %} | 4 | {% include i.html id="card_sound" %} |
| {% include i.html id="monitor_ega" %} | {% include i.html id="video_cable" %} | 4 | {% include i.html id="card_ega" %} |
| {% include i.html id="monitor_vga" %} | {% include i.html id="vga_cable" %} | 4 | {% include i.html id="card_vga" %} |
| {% include i.html id="keyboard_xt" %}, {% include i.html id="keyboard_at" %}, {% include i.html id="keyboard_ps2" %} | its own cord, by itself | 3 | nothing |
| {% include i.html id="mouse_ps2" %} | its own cord, Shift + empty hand | 3 | nothing |
| {% include i.html id="mouse_serial" %} | its own cord, Shift + empty hand | 3 | {% include i.html id="card_serial_at" %} |
| {% include i.html id="printer_dot_matrix" %} | {% include i.html id="parallel_cable" %} | 4 | {% include i.html id="card_parallel" %} |
| {% include i.html id="memory_card_512k" %} | by hand |  | {% include i.html id="card_memory_reader" %} |
| {% include i.html id="kvm_switch" %} | {% include i.html id="kvm_cable" %} | 4 | VGA and PS/2 sockets: a 386 or a server |

Keyboards and mice belong to their generation: [which fits where](newer-computers.html#what-fits-what).

## To a television

| What | With | Blocks, up to | Choose on the television |
|---|---|---|---|
| {% include i.html id="console_8bit" %} | {% include i.html id="tv_antenna_cable" %} | 32 | channel **3** |
| {% include i.html id="console_8bit" %} | {% include i.html id="av_cable" %} | 8 | input **AV**, colour set only |
| A PC with {% include i.html id="card_cga" %} | {% include i.html id="av_cable" %} | 8 | input **AV**, colour set only |

## To a COM port

The {% include i.html id="serial_cable" %} connects all of this, up to **12 blocks**. The computer needs a {% include i.html id="card_serial" %}; a 286 or 386 may have a {% include i.html id="card_serial_at" %} instead.

| Device | What the computer does for it |
|---|---|
| Another computer | [send files](files.html), both need a card |
| {% include i.html id="radio_modem" %} | [talk by radio](files.html#by-radio) |
| {% include i.html id="phone_modem" %} | [calls](modem.html) |
| {% include i.html id="phone_exchange" %} | **does not work without a program**, [Telephones](telephones.html) |
| {% include i.html id="msc_rack" %} | **does not work without a program**, [Mobile network](mobile.html) |
| {% include i.html id="hlr_rack" %}, {% include i.html id="bts_cabinet" %}, {% include i.html id="repeater" %} | only to set it up |
| {% include i.html id="spectrum_analyzer" %} | if you like, for your own programs |
| {% include i.html id="ender_archive" %} | [get programs](archive.html) |
| {% include i.html id="serial_terminal" %} | a second place at the same computer |
| {% include i.html id="palmtop_dos" %}, {% include i.html id="portable_floppy_drive" %} | [share drives](palmtop.html) |
| {% include i.html id="phone_charger" %} with a telephone | [telephone as a modem](palmtop.html#a-telephone-as-a-modem), but this one takes a {% include i.html id="phone_data_cable" %} |

## Network, radio and telephones

| Connect | To | With | Blocks, up to |
|---|---|---|---|
| Computer with {% include i.html id="card_ne1000" %} and {% include i.html id="bnc_tee" %} | the next computer | {% include i.html id="network_coax_cable" %} | 32 |
| Computer with {% include i.html id="card_ne2000" %}, {% include i.html id="ender_archive" %}, {% include i.html id="server_rack" %} | {% include i.html id="network_hub" %}, {% include i.html id="network_switch" %} | {% include i.html id="network_utp_cable" %} | 100 |
| Computer with {% include i.html id="card_wavelan" %} | {% include i.html id="cell_antenna_omni" %}, {% include i.html id="cell_antenna_sector" %}, if you like | {% include i.html id="coax_cable" %} | 32 |
| Antenna or its mast | radio modem, base station, repeater, analyser, jammer | {% include i.html id="coax_cable" %} | 32 |
| Telephone, payphone, telephone modem | {% include i.html id="phone_exchange" %} | {% include i.html id="phone_cable" %} | 64 per span |
| {% include i.html id="phone_distribution_box" %} | {% include i.html id="phone_exchange" %} | {% include i.html id="phone_cable_multi" %} | 64 per span |
| Second exchange | {% include i.html id="phone_exchange" %} | {% include i.html id="trunk_cable" %} | 64 per span |
| {% include i.html id="hlr_rack" %}, {% include i.html id="bts_cabinet" %}, {% include i.html id="phone_exchange" %} | {% include i.html id="msc_rack" %} | {% include i.html id="trunk_cable" %} | 64 per span |
| {% include i.html id="cell_antenna_omni" %}, {% include i.html id="cell_antenna_sector" %} | {% include i.html id="bts_cabinet" %} | {% include i.html id="coax_cable" %} | 32 |

## To a socket

With VoltCraft, plug everything that needs power in with a [mains cord](power.html), small devices through an [adapter](power.html#small-devices-and-adapters), up to **3 blocks**. Without VoltCraft there is no need.

## Connectors at the back

![Cards and cables at the back](../images/ports.png)

The back shows the cards you put in. Point at a connector and the game tells you what it is.

| Label | Comes from | Plug in |
|---|---|---|
| Keyboard (DIN-5) | motherboard | keyboard |
| MDA (DE-9) | MDA video card | green monitor |
| CGA, EGA (DE-9) | CGA or EGA video card | colour monitor of the same kind |
| VGA (DE-15) | VGA video card | VGA monitor |
| PS/2 | 386 motherboard | keyboard and mouse |
| COM1, COM2… (DB-25) | each serial card | modems, exchange, another computer |
| LPT1 (DB-25) | printer card | printer |
| Network (BNC) | network card | a T-connector, and into it the cable and a terminator |
| Network (RJ-45) | NE2000 card | twisted pair from a hub |

- **Several devices on COM?** Add another serial card: one card, one port. For a BBS with many callers there is the {% include i.html id="card_multi_serial" %}. Programs take the number of the port at the end, as in `TERM 2`.
- **COM1 and COM3** cannot work at the same time, nor can **COM2 and COM4**. Real computers were like that.

## Taking cables off

| What | How |
|---|---|
| A cable at the case | screwdriver on its connector at the back |
| The cable of a monitor | screwdriver on the monitor |
| Cables of a modem, radio, exchange or box | screwdriver on the device, one at a time |
| Mains cord | Shift + empty hand on the device |
| Keyboard to another computer | Shift + empty hand on the keyboard, then click the case |
