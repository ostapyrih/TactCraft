' Snake. The arrow keys steer, Esc ends it.
DIM x(500), y(500)
start:
COLOR 7, 0: CLS
COLOR 0, 2: PRINT SPACE$(80);
LOCATE 1, 2: PRINT "SNAKE     Arrows steer, Esc ends";
length = 5: head = 5: points = 0: dx = 1: dy = 0
FOR i = 1 TO 5
  x(i) = 30 + i: y(i) = 12
NEXT i
GOSUB apple
DO
  k$ = INKEY$
  IF k$ = CHR$(27) THEN EXIT DO
  IF LEN(k$) = 2 THEN
    k = ASC(RIGHT$(k$, 1))
    IF k = 72 AND dy = 0 THEN dx = 0: dy = -1
    IF k = 80 AND dy = 0 THEN dx = 0: dy = 1
    IF k = 75 AND dx = 0 THEN dx = -1: dy = 0
    IF k = 77 AND dx = 0 THEN dx = 1: dy = 0
  END IF
  nx = x(head) + dx: ny = y(head) + dy
  IF nx < 1 OR nx > 80 OR ny < 2 OR ny > 24 THEN EXIT DO
  hit = 0
  FOR i = 0 TO length - 2
    j = (head - i + 500) MOD 500
    IF x(j) = nx AND y(j) = ny THEN hit = 1
  NEXT i
  IF hit THEN EXIT DO
  IF nx = ax AND ny = ay THEN
    points = points + 1: length = length + 4: grow = grow + 4
    LOCATE 1, 60: COLOR 0, 2: PRINT "Points: "; points;
    SOUND 900, 1
    GOSUB apple
  END IF
  IF grow > 0 THEN
    grow = grow - 1
  ELSE
    t = (head - length + 1 + 500) MOD 500
    LOCATE y(t), x(t): COLOR 7, 0: PRINT " ";
  END IF
  head = (head + 1) MOD 500
  x(head) = nx: y(head) = ny
  LOCATE ny, nx: COLOR 10, 0: PRINT CHR$(219);
  PAUSE 2
LOOP
SOUND 200, 5
COLOR 7, 0
LOCATE 12, 30: PRINT " Points: "; points; ". Again (y/n)? "
DO
  k$ = UCASE$(INKEY$)
LOOP UNTIL k$ = "Y" OR k$ = "N" OR k$ = CHR$(27)
grow = 0
IF k$ = "Y" THEN GOTO start
CLS
END

apple:
ax = RND(80): ay = RND(23) + 1
LOCATE ay, ax: COLOR 12, 0: PRINT CHR$(4);
RETURN
