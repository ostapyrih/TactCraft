---
heading: "PLAY"
description: "Plays music and recordings on the sound card."
floppies: [sound]
run: "play"
with: [card_sound, speakers]
guides: [sound]
programs: [vikna, edit]
---
Shows every tune and recording in the folder. In Vikna `VPLAY` does the same; its icon is **Music**.

| Key or command | What it does |
|---|---|
| arrows, <kbd>Enter</kbd> | choose, play |
| <kbd>Space</kbd> | stop |
| <kbd>Esc</kbd> | leave |
| `play minuet.tun` | play one file and return to DOS |

- It knows `.TUN` (tunes that you write as text), `.IMF` and `.WAV`: mono, 8 bits, up to 23 kHz.
- `SONG.TXT` on the floppy and the page [Sound](../sound.html) tell how to write tunes.
- `install` on the floppy puts the player on drive C: and the tunes into `C:\SOUND`.
