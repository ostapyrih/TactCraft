' A program to begin with. BASIC.TXT explains every word.
' REPO BUILD makes a .COM of it, which needs no BASIC.
INPUT "What is your name"; n$
IF n$ = "" THEN n$ = "stranger"
PRINT "Hello, "; n$; "!"
