' CAVES: collect all the coins, keep away from the ghost.
' The numbers behind DATA are the walls: column, row, how long.

PALETTE 1, 7, 23, 39
points = 0: level = 1

again:
CLS
GOSUB cave
x = 16: y = 200: gx = 224: gy = 40
MUSIC ON

DO
  WAIT
  p = PAD(1)
  dx = 0: dy = 0
  IF p AND LEFT THEN dx = -1
  IF p AND RIGHT THEN dx = 1
  IF p AND UP THEN dy = -1
  IF p AND DOWN THEN dy = 1
  IF dx THEN
    a = (x + dx + dx * 3 + 4) / 8
    IF TILE(a, (y + 1) / 8) <> 1 AND TILE(a, (y + 6) / 8) <> 1 THEN x = x + dx
  END IF
  IF dy THEN
    a = (y + dy + dy * 3 + 4) / 8
    IF TILE((x + 1) / 8, a) <> 1 AND TILE((x + 6) / 8, a) <> 1 THEN y = y + dy
  END IF
  look = 0: IF dx < 0 THEN look = 4
  SPRITE 1, x, y, 2 + (TICKS / 8 MOD 2) * ABS(dx + dy), look

  IF TICKS MOD 3 < level THEN
    gx = gx + SGN(x - gx): gy = gy + SGN(y - gy)
  END IF
  SPRITE 2, gx, gy, 4, 1

  cx = (x + 4) / 8: cy = (y + 4) / 8
  IF TILE(cx, cy) = 6 THEN
    TILE cx, cy, 0
    SOUND 3
    points = points + 1
    coins = coins - 1
    GOSUB score
  END IF
LOOP UNTIL coins = 0 OR TOUCH(1, 2)

MUSIC OFF
IF coins = 0 THEN
  SOUND 6
  IF level < 3 THEN level = level + 1
  WAIT 60
  GOTO again
END IF

SOUND 5
IF points > RECORD(1) THEN RECORD 1, points
LOCATE 14, 11: PRINT " GAME OVER "
LOCATE 16, 9: PRINT " PRESS START "
END

cave:
FOR i = 0 TO 31
  TILE i, 3, 1: TILE i, 27, 1
NEXT i
FOR i = 4 TO 26
  TILE 0, i, 1: TILE 31, i, 1
NEXT i
RESTORE walls
FOR n = 1 TO 7
  READ cx, cy, long
  FOR i = cx TO cx + long - 1
    TILE i, cy, 1
  NEXT i
NEXT n
FOR cy = 0 TO 14: FOR cx = 0 TO 15
  PAINT cx * 2, cy * 2, 1
NEXT cx: NEXT cy
coins = 0
WHILE coins < 12
  cx = RND(30): cy = RND(22) + 4
  IF TILE(cx, cy) = 0 THEN
    TILE cx, cy, 6
    coins = coins + 1
  END IF
WEND
LOCATE 2, 2: PRINT "COINS 0"
LOCATE 2, 20: PRINT "BEST "; RECORD(1)
GOSUB score
RETURN

score:
LOCATE 2, 8: PRINT points; " "
RETURN

walls:
DATA 4, 8, 10,  18, 8, 9,  8, 12, 14
DATA 3, 16, 8,  20, 16, 8,  6, 21, 9,  19, 21, 8
