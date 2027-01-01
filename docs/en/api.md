---
description: "How other mods work with TactCraft: calls, text messages, computers, and blocks with a serial port or network sockets."
---
For authors of other mods. TactCraft says **what happened**: a call was answered, a computer started. What it costs and who may do it is up to your mod.

Everything is in the package `tactcraft.api`, version 1.1.0, in the normal JAR of the mod since 0.19.7. What worked with 1.0.0 still does. Other packages can change at any time.

## Adding it to your project
Take the JAR from the [releases](https://github.com/ostapyrih/TactCraft/releases) into `libs`:

```groovy
dependencies {
    compileOnly files('libs/tactcraft-1.21.1-0.19.7.jar')
    localRuntime files('libs/tactcraft-1.21.1-0.19.7.jar')
}
```

If TactCraft is optional for your mod, touch these classes only when `ModList.get().isLoaded("tactcraft")`.

## Events
They come on `NeoForge.EVENT_BUS`, on the server only. Listen to the ones named here, not to their abstract parents.

| Event | When | What you can do |
|---|---|---|
| `CallEvent.Connected` | somebody answered | refuse the call |
| `CallEvent.Continues` | each second of the call | end it |
| `CallEvent.Ended` | the call is over, with its length | |
| `SmsEvent` | a text message is about to arrive | hold it back; it tries again later |
| `PayphoneEvent` | a payphone was picked up | let it work without coins |
| `ComputerEvent.Started`, `Stopped` | a computer runs, or does not any more; also when its chunk loads and unloads | |
| `ComputerEvent.Seated`, `Left` | a player opened or closed the screen of a computer | |

There is one series of call events for each call, from the side **that calls**. `caller()` has the line, the player and the kind: landline, payphone, modem or mobile.

```java
NeoForge.EVENT_BUS.addListener((CallEvent.Continues call) -> {
    if (call.seconds() % 60 == 1 && !bank.pay(call.caller().line(), 1)) {
        call.refuse(Component.literal("Your account is empty"));
    }
});
```

`TactCraftApi.line(level, pos)` gives the ID of the line at a telephone, and `TactCraftApi.subscriber(stack)` that of a SIM card or mobile telephone. A line keeps its ID while the block stands, a SIM card always. Telephone numbers can change.

## A block that talks in lines
The easiest way. Your block gets a line and prints an answer, and how somebody reached it is up to TactCraft:

| At the other end of the serial cable | How players get in |
|---|---|
| a computer, palmtop or terminal | `COMM`, and the first Enter |
| a telephone modem | they dial its number; the modem answers and hangs up by itself |
| a radio modem | in `CONVERSE` they begin a line with the call sign: `SHOP 5 iron` |

```java
public class ShopBlockEntity extends BlockEntity implements SerialHost {
    private final TextSocket text = TextSocket.create(this, "SHOP", new TextSocket.Service() {
        public void arrived() { text.print("Welcome to the shop\n"); }

        public void line(String line) {
            if (line.equals("bye")) {
                text.close();
            } else {
                text.print("Ordered: " + line + "\n");
            }
        }
    });

    public SerialSocket serialSocket() { return text; }
}
```

- One at a time. `arrived()` says that somebody came, `left()` that they went or are gone.
- `way()` says how they came, `caller()` gives the call sign on the radio. A call sign **proves nothing**: anybody can set any. Ask for a password or for a confirmation of the player where money is concerned.
- On the radio everybody on that frequency hears both sides.
- A line has up to 120 characters: Latin letters, digits and signs. Anything else becomes a question mark.
- Who says nothing for five minutes has to go. `patience()` changes that.
- When a program and not a person talks to the block, turn the repeated characters off: `setEcho(false)`.

## Sockets
You need not find a place for a socket. TactCraft takes the shape of your block, puts the sockets in a row in the middle of its back, and draws them. They turn with the `facing` of the block, if it has one.

![Barrels with serial and network sockets that TactCraft has put there](../images/api_sockets.png)

When your model already shows a socket, say where: `SocketPlace.back(8, 4)` is a place on the back of a model that faces north, in pixels. TactCraft then draws only the cable.

Your block has to pass on:

| From | To |
|---|---|
| `useItemOn`, server | `use(player, stack)`; true when it was a cable or screwdriver |
| the ticker, server | `tick()` |
| `onRemove`, when the block changes | `remove()` |
| `saveAdditional`, `loadAdditional` | `save(tag)`, `load(tag)` |

Return from `isReady()` whether the block has power, when it can be without.

## A block with a raw serial port
For a device with a protocol of its own: a program on the computer talks to it at 9600 baud.

```java
private final SerialSocket serial = SerialSocket.create(this, this::received);

private void received(byte[] characters) {
    serial.send("OK\r\n".getBytes(StandardCharsets.US_ASCII));
}
```

Characters come in pieces, so collect them until the end of a line. The cable fits a modem too, but then the commands for the modem are up to you.

## A block with network sockets
The same with `EthernetHost` and `EthernetSockets`, for up to eight RJ-45 sockets:

```java
private final EthernetSockets network = EthernetSockets.create(this, 2, this::received);
```

- The cable goes to a **hub** or a **switch**, as with every network card.
- `received(socket, frames)` gets all frames on that network, also those for others. Behind a switch come only yours and those for everybody.
- `link(socket)` says whether the cable is good, or what is wrong.
- `bytesSent` and `bytesReceived` count for each socket.
- A block that passes frames between two sockets has to check `areJoined(a, b)` first. If they are on one network already, frames would go round for ever.
- `use` also needs the place that was clicked: `hit.getLocation()`.

A complete block that talks in lines is in the tests of the mod: [ForeignShop.java](https://github.com/ostapyrih/TactCraft/blob/main/mod/src/gametest/java/tactcraft/mod/test/ForeignShop.java). Next to it is one with a raw port and its own places for sockets: [ForeignDevice.java](https://github.com/ostapyrih/TactCraft/blob/main/mod/src/gametest/java/tactcraft/mod/test/ForeignDevice.java).
