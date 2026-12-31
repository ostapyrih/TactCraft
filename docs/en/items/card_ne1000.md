---
description: "The network card of an XT: shared files and chat between computers on one cable."
guides: [network]
with: [bnc_tee, network_coax_cable, bnc_terminator, floppy_360k_net]
---
{% include chain.html c="bnc_terminator||pc_case_xt|network_coax_cable:32|pc_case_xt||bnc_terminator" %}

1. Put a card into each computer.
2. Put a {% include i.html id="bnc_tee" text="T-connector" %} on its port at the back, and the cable on that.
3. Put {% include i.html id="bnc_terminator" text="terminators" %} on both ends of the line.
4. Install the programs from the {% include i.html id="floppy_360k_net" %}.

A short card, it fits a 286 and 386 too. Takes 5 W.
