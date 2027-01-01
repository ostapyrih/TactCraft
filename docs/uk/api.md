---
description: "Як іншим модам працювати з TactCraft: дзвінки, SMS, комп'ютери та блоки з портом COM чи мережевими гніздами."
---
Для авторів інших модів. TactCraft каже, **що сталося**: на дзвінок відповіли, комп'ютер увімкнувся. Скільки це коштує і кому дозволено, вирішує твій мод.

Усе лежить у пакеті `tactcraft.api`, версія 1.1.0, у звичайному JAR мода від 0.19.7. Що працювало з 1.0.0, працює й далі. Решта пакетів може змінитися будь-коли.

## Як під'єднати до свого проєкту
Поклади JAR із [релізів](https://github.com/ostapyrih/TactCraft/releases) у `libs`:

```groovy
dependencies {
    compileOnly files('libs/tactcraft-1.21.1-0.19.7.jar')
    localRuntime files('libs/tactcraft-1.21.1-0.19.7.jar')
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

## Блок, з яким розмовляють рядками
Найпростіший спосіб. Твій блок отримує рядок і друкує відповідь, а як людина до нього дісталася, вирішує TactCraft:

| Що на іншому кінці кабелю COM | Як заходить гравець |
|---|---|
| комп'ютер, кишеньковий комп'ютер або термінал | `COMM`, перший Enter |
| телефонний модем | дзвонить на його номер; модем сам знімає слухавку й сам кладе |
| радіомодем | у `CONVERSE` починає рядок із позивного: `SHOP 5 iron` |

```java
public class ShopBlockEntity extends BlockEntity implements SerialHost {
    private final TextSocket text = TextSocket.create(this, "SHOP", new TextSocket.Service() {
        public void arrived() { text.print("Вітаю в магазині\n"); }

        public void line(String line) {
            if (line.equals("bye")) {
                text.close();
            } else {
                text.print("Замовлено: " + line + "\n");
            }
        }
    });

    public SerialSocket serialSocket() { return text; }
}
```

- Водночас говорить хтось один. `arrived()` каже, що він прийшов, `left()`, що пішов сам або його не стало.
- `way()` каже, яким шляхом він прийшов, `caller()` дає позивний у радіо. Позивний **нічого не доводить**: його може поставити собі будь-хто. Для грошей питай пароль або підтвердження гравця.
- У радіо обидва боки чують усі на цій частоті.
- Рядок має до 120 символів, лише латиниця, цифри та знаки. Інше стає знаком питання.
- Хто мовчить п'ять хвилин, має піти. Інший час дає `patience()`.
- Якщо з блоком говоритиме програма, а не людина, вимкни повтор символів: `setEcho(false)`.

## Гнізда
Місце для гнізда вигадувати не треба. TactCraft бере форму твого блока, ставить гнізда рядком посередині задньої стінки й сам їх малює. Якщо в блока є `facing`, вони повертаються разом із ним.

![Бочки з гніздами COM і мережі, які поставив TactCraft](../images/api_sockets.png)

Якщо гніздо вже намальоване на твоїй моделі, дай його місце: `SocketPlace.back(8, 4)` це точка на задній стінці моделі, що дивиться на північ, у пікселях. Тоді TactCraft малює лише кабель.

Блок має передавати далі:

| Звідки | Куди |
|---|---|
| `useItemOn`, сервер | `use(player, stack)`; true, якщо це був кабель або викрутка |
| тикер, сервер | `tick()` |
| `onRemove`, коли блок змінився | `remove()` |
| `saveAdditional`, `loadAdditional` | `save(tag)`, `load(tag)` |

Якщо блок може лишитися без струму, поверни це з `isReady()`.

## Блок із сирим портом COM
Для пристрою зі своїм протоколом: програма на комп'ютері говорить із ним на 9600 біт/с.

```java
private final SerialSocket serial = SerialSocket.create(this, this::received);

private void received(byte[] characters) {
    serial.send("OK\r\n".getBytes(StandardCharsets.US_ASCII));
}
```

Символи приходять шматками, тож збирай їх до кінця рядка. Кабель підійде й до модема, але команди модема тоді теж на тобі.

## Блок із мережевими гніздами
Так само, але з `EthernetHost` і `EthernetSockets`, до восьми гнізд RJ-45:

```java
private final EthernetSockets network = EthernetSockets.create(this, 2, this::received);
```

- Кабель іде до **хаба** чи **комутатора**, як і від кожної мережевої карти.
- `received(socket, frames)` отримує всі кадри в мережі, також чужі. За комутатором приходять лише твої та ті, що для всіх.
- `link(socket)` каже, чи добрий зв'язок, або що не так.
- `bytesSent` і `bytesReceived` рахують окремо для кожного гнізда.
- Блок, що передає кадри між двома гніздами, спершу перевіряє `areJoined(a, b)`. Якщо вони вже в одній мережі, кадри ходили б по колу без кінця.
- Для `use` потрібне ще й місце кліку: `hit.getLocation()`.

Повний блок, який говорить рядками, є в тестах мода: [ForeignShop.java](https://github.com/ostapyrih/TactCraft/blob/main/mod/src/gametest/java/tactcraft/mod/test/ForeignShop.java). Поруч із сирим портом і своїми місцями гнізд: [ForeignDevice.java](https://github.com/ostapyrih/TactCraft/blob/main/mod/src/gametest/java/tactcraft/mod/test/ForeignDevice.java).
