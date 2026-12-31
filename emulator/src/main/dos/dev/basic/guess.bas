' A game: find a number from 1 to 99
again:
secret = RND(99)
tries = 0
PRINT "I have a number from 1 to 99."
DO
  INPUT "Your guess"; g
  tries = tries + 1
  IF g < secret THEN PRINT "It is bigger."
  IF g > secret THEN PRINT "It is smaller."
LOOP UNTIL g = secret
PRINT "Yes! You needed"; " "; tries; " guesses."
INPUT "Another one (y/n)"; a$
IF UCASE$(a$) = "Y" THEN GOTO again
