' The smallest program. Start it with: BASIC HELLO
INPUT "What is your name"; n$
IF n$ = "" THEN n$ = "stranger"
FOR i = 1 TO 5
  PRINT i; ". Hello, "; n$; "!"
NEXT i
