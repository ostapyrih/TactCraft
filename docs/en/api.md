---
description: "How other mods work with TactCraft: calls, text messages, computers, and blocks with a serial port or network sockets."
---
For authors of other mods. TactCraft says **what happened**: a call was answered, a computer started. What it costs and who may do it is up to your mod.

Everything is in the package `tactcraft.api`, version 1.0.0, in the normal JAR of the mod since 0.16.0. Other packages can change at any time.

## Adding it to your project
Take the JAR from the [releases](https://github.com/ostapyrih/TactCraft/releases) into `libs`:

```groovy
dependencies {
    compileOnly files('libs/tactcraft-1.21.1-0.16.0.jar')
    localRuntime files('libs/tactcraft-1.21.1-0.16.0.jar')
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

## A block with a serial port
Players connect it to a computer with the usual serial cable. A program on the computer talks to it at 9600 baud.

```java
public class GateBlockEntity extends BlockEntity implements SerialHost {
    private final SerialSocket serial =
            SerialSocket.create(this, SocketPlace.back(8, 4), this::received);

    public SerialSocket serialSocket() { return serial; }

    private void received(byte[] characters) {
        serial.send("OK\r\n".getBytes(StandardCharsets.US_ASCII));
    }
}
```

`SocketPlace.back(8, 4)` is a place on the back of a model that faces north, in pixels. The cable is drawn from there.

Your block then has to pass on:

| From | To |
|---|---|
| `useItemOn`, server | `serial.use(player, stack)`; true when it was a cable or screwdriver |
| the ticker, server | `serial.tick()` |
| `onRemove`, when the block changes | `serial.remove()` |
| `saveAdditional`, `loadAdditional` | `serial.save(tag)`, `serial.load(tag)` |

Characters come in pieces, so collect them until the end of a line. Override `isReady()` in a full `SerialSocket.Device` when your block can be without power.

## A block with network sockets
The same with `EthernetHost` and `EthernetSockets`, for up to eight RJ-45 sockets:

```java
private final EthernetSockets network = EthernetSockets.create(this,
        List.of(SocketPlace.back(4, 4), SocketPlace.back(12, 4)), this::received);
```

- The cable goes to a **hub** or a **switch**, as with every network card.
- `received(socket, frames)` gets all frames on that network, also those for others. Behind a switch come only yours and those for everybody.
- `link(socket)` says whether the cable is good, or what is wrong.
- `bytesSent` and `bytesReceived` count for each socket.
- A block that passes frames between two sockets has to check `areJoined(a, b)` first. If they are on one network already, frames would go round for ever.
- `use` also needs the place that was clicked: `hit.getLocation()`.

A complete block that uses all this is in the tests of the mod: [ForeignDevice.java](https://github.com/ostapyrih/TactCraft/blob/main/mod/src/gametest/java/tactcraft/mod/test/ForeignDevice.java).
