---
description: "Music and recorded sound: the sound card, speakers, the player and tunes of your own."
---
> The sound card and speakers arrive in version 0.19.0.
{: .warn}

Without a sound card a computer only beeps. With one it plays music and recordings, and everyone nearby hears them.

## What you need

{% include chain.html c="pc_case_xt|audio_cable:4|speakers" %}

- a {% include i.html id="card_sound" %} in a free slot of an XT, 286 or 386;
- {% include i.html id="speakers" %} and an {% include i.html id="audio_cable" %};
- a {% include i.html id="floppy_360k_sound" %} with the player, sold by a programmer of Blinchyk Labs.

## Connecting

{% include steps.html a="sound_cable_speakers|The cable: first the speakers;sound_cable_case|Then the sound card, the upper socket;sound_knob|The knob switches on and makes louder;sound_play|The player: arrows and Enter" %}

1. Click the speakers with the cable, then the sound card at the back of the computer.
2. With VoltCraft, plug the speakers [into an outlet](power.html).
3. Click the knob on the right speaker: volume 1 to 5, then off.
4. Put the sound floppy into a drive and type `a:`, then `play`. Choose a tune with the arrows, <kbd>Enter</kbd> plays it.

To have the player on drive C:, type `install` on the floppy. In Vikna it is called **Music**.

## Sound from a television

{% include chain.html c="pc_case_xt|audio_rca_cable:4|tv_color" %}

A {% include i.html id="tv_color" %} will do instead of speakers, but with another cable: {% include i.html id="audio_rca_cable" %}. The [remote control](tv.html) changes the volume. The input has to be **AV**.

The card has one socket: either speakers or a television.

## A tune of your own

A tune is an ordinary text file, `.TUN`. Write it with `EDIT`:

```
TITLE My first song
TEMPO 120
1 PIANO O4 L4 CDEF G2 G2
2 BASS  O2 L2 C G C G
```

Then `play mysong.tun`. The letters are notes, and the number in front is the voice, up to nine of them. The rest is in the file `SONG.TXT` on the floppy.

Your own `.IMF` and `.WAV` files (mono, 8 bits, up to 23 kHz) play, too. In a batch file `play dingdong.wav` makes a fine doorbell.

## Silent?

| What you see | What to do |
|---|---|
| `play` says there is no card | put a {% include i.html id="card_sound" %} into a free slot |
| "The speakers are off" | click the knob on the right one |
| "The speakers have no power" | they need a power cord to an outlet |
| "Nothing is connected to the speakers" | connect them to the card with the cable |
| It plays, but you hear nothing | come within 16 blocks and check the volume of blocks in Minecraft |
