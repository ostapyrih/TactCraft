' A game to begin with: a ball that rolls and eats stars.
' GBASIC.TXT explains every word. P in GAME shows the pictures: 1 is a ball.

CLS
LOCATE 2, 2: PRINT "MY GAME"
x = 120: y = 110
points = 0
GOSUB star

DO
  WAIT                        ' sixty times a second
  p = PAD(1)
  IF p AND LEFT THEN x = x - 1
  IF p AND RIGHT THEN x = x + 1
  IF p AND UP THEN y = y - 1
  IF p AND DOWN THEN y = y + 1
  SPRITE 1, x, y, 1           ' the thing number 1 has picture 1
  SPRITE 2, cx, cy, 6, 2      ' the thing number 2 has picture 6, colours 2
  IF TOUCH(1, 2) THEN
    SOUND 3
    points = points + 1
    LOCATE 2, 20: PRINT "POINTS "; points
    GOSUB star
  END IF
LOOP

star:                         ' somewhere on the screen
cx = RND(30) * 8
cy = RND(24) * 8 + 16
RETURN
