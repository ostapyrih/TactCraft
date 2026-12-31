---
heading: "TUNES"
description: "Writes music and sounds for games of the console."
floppies: [gamedev]
run: "tunes my"
guides: [gamedev, sound]
programs: [game, gbasic, tiles, play]
---
`TUNES MY` opens `MY.SNG`: two voices, melody and bass. The letters are a piano: the lower row `Z X C V B N M` is C, D, E and so on, `S D G H J` are the black keys. `Q` to `U` are the same an octave higher.

| Key | What it does |
|---|---|
| Space, Del | silence; empty, the note goes on |
| Tab | melody or bass |
| `-`, `+` | octave |
| F3, F4 | slower, faster |
| F5, F6 | play all, play from here |
| F7 | the song ends here and begins again |
| F9, F10 | copy 16 steps, put them |
| F8 | your own sounds: a shot, a jump, an explosion |
| F2, Esc | save, exit |

- **You hear** only the melody on the speaker of the PC, and both voices with a {% include i.html id="card_sound" text="sound card" %}.
- **Your own sounds** are `SOUND 8` to `SOUND 15` in the game. The speaker is only roughly right, so listen on the console, too.
