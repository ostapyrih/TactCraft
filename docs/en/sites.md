---
description: "Your own web site in the network of TactCraft: pages, links, a guest book and orders."
---
Write a page, and every computer of the network can see it: the prices of a shop, a notice board or a guest book.

![A guest book in Mozaika](../images/mozaika.png)

## Look at a site

1. [Start the network](network.html#start-the-network): the Network floppy and `NET 5`.
2. Type `mozaika 192.168.1.10`. The last number is that of the computer with the site.
3. Choose a link with the arrows; <kbd>Enter</kbd> opens it, <kbd>Backspace</kbd> goes back.

All keys: {% include p.html id="mozaika" %}.

## Make your own

1. After `INSTALL` from the Network floppy there is an example in `C:\WEB`. Open it: `edit c:\web\index.htm`.
2. See what it looks like: `mozaika c:\web\index.htm`.
3. Show it to everybody: {% include p.html id="websrv" %}.

A page is plain text with tags:

| Tag | What it does |
|---|---|
| `<TITLE>Shop</TITLE>` | the name at the top of the window |
| `<H1>…</H1>`, `<H2>…</H2>` | headings |
| `<P>`, `<BR>`, `<HR>` | paragraph, new line, a rule |
| `<B>…</B>` | stands out |
| `<A HREF="prices.htm">Prices</A>` | a link to a page of yours |
| `<A HREF="http://192.168.1.7/">Neighbour</A>` | a link to another computer |
| `<UL><LI>…<LI>…</UL>`, `<OL>` | a list, a list with numbers |
| `<PRE>…</PRE>` | text exactly as you typed it, good for prices |

## A site that is always there

`WEBSRV` takes the whole computer and serves one visitor at a time. For a real shop [a Novak server](novak.html) is better: it shows pages and keeps drive `F:` at the same time. Type on the server:

```
load tcpip addr=192.168.1.10
load httpd
startup add load tcpip addr=192.168.1.10
startup add load httpd
```

Nobody else may have that address. The last two lines start the site together with the server; `STARTUP` shows the whole list.

| What | Where it is | Address |
|---|---|---|
| The first page | `F:\SYS\WEB\INDEX.HTM` | `192.168.1.10` |
| Pages of the user IVAN | `F:\SYS\USERS\IVAN\WEB\INDEX.HTM` | `192.168.1.10/~ivan/` |

Users make their directory `WEB` themselves: `md web` in their own directory on `F:`. `GRANT RW IVAN SYS:WEB` lets somebody change the main site.

## A guest book and orders

A Novak server brings a guest book: `GUEST.HTM` with the fields, and `GUEST.FRM`, which says what happens to what people type:

```
ADD GUEST.HTM
NEED NAME
NEED TEXT
SHOW guest.htm
<DT><B>%NAME%</B>, %DATE% %TIME%<DD>%TEXT%
```

- `ADD` names the file that gets longer, `NEED` a field that may not be empty, `SHOW` the page that comes next.
- The rest is what to add. `%NAME%` is a field of the form; `%DATE%`, `%TIME%` and `%FROM%`, the address of the computer, are there always.
- Tags that somebody types into a field become plain text, so nobody can break the page.

**Orders for a shop** work the same with `ADD _ORDERS.TXT`: nobody sees files through the site whose name begins with `_`. Read them on drive `F:`.

> Pages have no passwords. Everybody in the network sees the site, so keep secrets out of it.
{: .warn}

## Not working?

- **"does not answer":** is `WEBSRV` or `HTTPD` running there? Does the computer answer `PING`?
- **"The network is not running":** `NET 5` first.
- **"There is no such page":** names have up to 8 letters and `.HTM`; the first page must be called `INDEX.HTM`.
