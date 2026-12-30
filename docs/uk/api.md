---
description: "Як іншим модам працювати з TactCraft: дзвінки, SMS, комп'ютери та блоки з портом COM чи мережевими гніздами."
---
Для авторів інших модів. TactCraft каже, **що сталося**: на дзвінок відповіли, комп'ютер увімкнувся. Скільки це коштує і кому дозволено, вирішує твій мод.

Усе лежить у пакеті `tactcraft.api`, версія 1.0.0, у звичайному JAR мода від 0.16.0. Решта пакетів може змінитися будь-коли.

## Як під'єднати до свого проєкту
Поклади JAR із [релізів](https://github.com/ostapyrih/TactCraft/releases) у `libs`:

```groovy
dependencies {
    compileOnly files('libs/tactcraft-1.21.1-0.16.0.jar')
    localRuntime files('libs/tactcraft-1.21.1-0.16.0.jar')
}
```

Якщо TactCraft для твого мода необов'язковий, звертайся до цих класів лише тоді, коли `ModList.get().isLoaded("tactcraft")`.

## Події
Приходять у `NeoForge.EVENT_BUS`, лише на сервері. Слухай саме ті, що названі тут, а не їхніх абстрактних предків.

| Подія | Коли | Що можна зробити |
|---|---|---|
| `CallEvent.Connected` | на дзвінок відповіли | відмовити |
| `CallEvent.Continues` | щосекунди розмови | обірвати |
| `CallEvent.Ended` | розмову закінчено, є її тривалість | |
| `SmsEvent` | SMS ось-ось прийде | притримати, вона спробує пізніше |
| `PayphoneEvent` | з таксофона зняли трубку | дозволити дзвонити без монет |
| `ComputerEvent.Started`, `Stopped` | комп'ютер працює або вже ні; також коли його чанк вантажиться й вивантажується | |
| `ComputerEvent.Seated`, `Left` | гравець відкрив або закрив екран комп'ютера | |

На кожен дзвінок є одна низка подій, з боку того, **хто дзвонить**. У `caller()` є лінія, гравець і вид: стаціонарний, таксофон, модем чи мобільний.

```java
NeoForge.EVENT_BUS.addListener((CallEvent.Continues call) -> {
    if (call.seconds() % 60 == 1 && !bank.pay(call.caller().line(), 1)) {
        call.refuse(Component.literal("На рахунку порожньо"));
    }
});
```

`TactCraftApi.line(level, pos)` дає ID лінії біля телефону, а `TactCraftApi.subscriber(stack)` ID SIM-картки чи мобільного. Лінія має той самий ID, поки стоїть блок, SIM-картка завжди. Номери телефонів можуть змінюватися.

## Блок із портом COM
Гравець з'єднує його з комп'ютером звичайним кабелем COM. Програма на комп'ютері говорить із ним на 9600 біт/с.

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

`SocketPlace.back(8, 4)` це місце на задній стінці моделі, що дивиться на північ, у пікселях. Звідти малюється кабель.

Далі блок має передавати:

| Звідки | Куди |
|---|---|
| `useItemOn`, сервер | `serial.use(player, stack)`; true, якщо це був кабель або викрутка |
| тикер, сервер | `serial.tick()` |
| `onRemove`, коли блок змінився | `serial.remove()` |
| `saveAdditional`, `loadAdditional` | `serial.save(tag)`, `serial.load(tag)` |

Символи приходять шматками, тож збирай їх до кінця рядка. Якщо блок може лишитися без струму, зроби повний `SerialSocket.Device` зі своїм `isReady()`.

## Блок із мережевими гніздами
Так само, але з `EthernetHost` і `EthernetSockets`, до восьми гнізд RJ-45:

```java
private final EthernetSockets network = EthernetSockets.create(this,
        List.of(SocketPlace.back(4, 4), SocketPlace.back(12, 4)), this::received);
```

- Кабель іде до **хаба** чи **комутатора**, як і від кожної мережевої карти.
- `received(socket, frames)` отримує всі кадри в мережі, також чужі. За комутатором приходять лише твої та ті, що для всіх.
- `link(socket)` каже, чи добрий зв'язок, або що не так.
- `bytesSent` і `bytesReceived` рахують окремо для кожного гнізда.
- Блок, що передає кадри між двома гніздами, спершу перевіряє `areJoined(a, b)`. Якщо вони вже в одній мережі, кадри ходили б по колу без кінця.
- Для `use` потрібне ще й місце кліку: `hit.getLocation()`.

Повний блок, який користується всім цим, є в тестах мода: [ForeignDevice.java](https://github.com/ostapyrih/TactCraft/blob/main/mod/src/gametest/java/tactcraft/mod/test/ForeignDevice.java).
