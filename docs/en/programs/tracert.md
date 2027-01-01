---
heading: "TRACERT"
description: "Shows every router on the way to a computer, and where the way ends."
floppies: [net]
run: "tracert 10.3.7.5"
guides: [network]
programs: [route, net, ping]
---
```
The way to 10.3.7.5, Esc stops:
 1  10.1.0.1          110 ms
 2  10.2.0.9          220 ms
 3  10.3.7.5          385 ms
That is the computer. Everything works.
```

Start the network with {% include p.html id="net" %} first. Short numbers work, too: `tracert 2.5`.

| The end | What is wrong |
|---|---|
| `KNOWS NO WAY` | the last router misses a line in {% include p.html id="route" %} |
| `CANNOT FIND` | the network is there, but not that computer or the next router. Is it on, and does a network program run on it? |
| `Nothing comes back` | nobody answers from there on. Perhaps the other side does not know the way back |
| `in a circle` | two routers send the packet to each other |

`no answer` in the middle does not matter if somebody answers after it.
