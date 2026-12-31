---
heading: "ASM65"
description: "The assembler for games of the Simeiko console."
floppies: [gamedev]
run: "build snake"
guides: [gamedev]
programs: [try, burn, edit]
---
`BUILD SNAKE` makes `SNAKE.NES` of two texts: `SNAKE.ASM` is the game, `SNAKE.TIL` its pictures of dots `. 1 2 3`.

- An error is shown with the file and the number of the line.
- `LIBRARY.INC` already has a title screen, gamepads, scores, music and sounds.
- `EMPTY.ASM` is there to begin with: a smile that walks. Start with a copy of it.
- `GAMES.TXT` describes the language. It is a part of that of `ca65`, so you can write games on a real computer, too.
