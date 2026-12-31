' A house in four colours. It needs a CGA, EGA or VGA card.
SCREEN 1
LINE (0, 140)-(319, 199), 1, BF
LINE (100, 80)-(220, 160), 3, BF
LINE (100, 80)-(160, 40), 2
LINE (160, 40)-(220, 80), 2
LINE (115, 100)-(140, 125), 0, BF
LINE (175, 110)-(200, 160), 2, BF
CIRCLE (270, 35), 20, 3
FOR i = 1 TO 60
  PSET (RND(319), RND(35)), RND(3)
NEXT i
LOCATE 25, 9: PRINT "Any key ends this.";
