' The brain of a telephone exchange at COM1.
' Whoever lifts the handset dials two digits of a line, 01 to 24.
' EXCHANGE.TXT has everything that the exchange understands. Make a better one!
DIM number$(24)         ' what a line has dialled
DIM other(24)           ' the line that it calls or talks to
DIM calls(24)           ' 1 while that one rings
OPEN "COM1" AS #1
PRINT #1, "RESET"
PRINT "The exchange works. Esc ends it."
DO
  WHILE LOC(1) > 0
    c$ = INPUT$(1, #1)
    IF c$ >= " " THEN l$ = l$ + c$
    IF c$ = CHR$(13) THEN GOSUB message: l$ = ""
  WEND
LOOP UNTIL INKEY$ = CHR$(27)
CLOSE #1
END

message:                ' such as DIGIT 3 5
IF l$ <> "OK" THEN PRINT l$
p = INSTR(l$, " ")
IF p = 0 THEN RETURN
w$ = LEFT$(l$, p - 1)
r$ = MID$(l$, p + 1)
n = VAL(r$)
IF w$ = "OFFHOOK" THEN GOTO lifted
IF w$ = "DIGIT" THEN GOTO digit
IF w$ = "ONHOOK" THEN GOTO down
RETURN

lifted:
FOR i = 1 TO 24         ' did it ring?
  IF other(i) = n AND calls(i) = 1 THEN
    calls(i) = 0: other(n) = i
    PRINT #1, "CONNECT "; i; " "; n
    RETURN
  END IF
NEXT i
number$(n) = "": other(n) = 0
PRINT #1, "TONE "; n; " DIAL"
RETURN

digit:
IF other(n) > 0 OR LEN(number$(n)) = 2 THEN RETURN
IF number$(n) = "" THEN PRINT #1, "TONE "; n; " OFF"
number$(n) = number$(n) + RIGHT$(r$, 1)
IF LEN(number$(n)) < 2 THEN RETURN
t = VAL(number$(n))
IF t < 1 OR t > 24 OR t = n THEN PRINT #1, "TONE "; n; " ERROR": RETURN
IF other(t) > 0 THEN PRINT #1, "TONE "; n; " BUSY": RETURN
other(n) = t: calls(n) = 1
PRINT #1, "RING "; t
PRINT #1, "TONE "; n; " RINGING"
RETURN

down:
t = other(n)
IF t = 0 THEN RETURN
IF calls(n) = 1 THEN PRINT #1, "STOP "; t ELSE PRINT #1, "TONE "; t; " BUSY"
IF calls(n) = 0 THEN other(t) = 0
other(n) = 0: calls(n) = 0
RETURN
