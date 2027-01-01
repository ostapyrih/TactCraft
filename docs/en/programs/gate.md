---
heading: "GATE"
description: "Joins two networks through a radio modem or a COM cable."
floppies: [net]
run: "gate 1"
with: [radio_modem, serial_cable, antenna_yagi]
guides: [network, files]
programs: [net, term]
---
{% include chain.html c="pc_case_xt|serial_cable:12|radio_modem|coax_cable:32|antenna_yagi" %}

Do this on one computer of **each** network:

1. Connect a radio modem to COM1 and type `BAUD 9600` in `TERM`.
2. Start the network: `net` with a number.
3. Type `gate 1`, where 1 is the COM port.

- Now it is one network, so **no number may be used twice**.
- Somebody else on the same frequency? Add the number of a link, the same at both ends: `gate 1 7`.
- Never join the same two networks twice.
- [Computers without a network card](../network.html#a-computer-without-a-card-by-radio-modem) come in through it, too, a palmtop for example.
- <kbd>Esc</kbd> stops it. Files take long by radio.
