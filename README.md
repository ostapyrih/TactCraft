# TactCraft

Мод для Minecraft (NeoForge 1.21.1), який симулює комп'ютери та зв'язок 1981–1993 років.

- [PLAN.md](PLAN.md): план і стан
- [ASSETS.md](ASSETS.md): список текстур, моделей і звуків

## Як зібрати комп'ютер

1. Постав корпус, монітор на нього або поруч, клавіатуру теж поруч.
2. Викруткою відкрий корпус і встав деталі: плату, процесор, BIOS, пам'ять, відеокарту, блок живлення. Для
   дискет і диска потрібні ще контролери. MDA працює з монохромним монітором, CGA з кольоровим.
3. Клацни корпус дискетою, щоб вставити її; Shift і порожня рука виймають.
4. Клацни корпус порожньою рукою, щоб увімкнути. Клацни монітор або клавіатуру, щоб сісти за комп'ютер;
   Shift+Esc виходить.

## Розробка

Потрібна Java 21.

```
./gradlew test                      # тести емулятора й ефіру
./gradlew :mod:runGameTestServer    # тести в грі
./gradlew :mod:runClient            # запустити гру з модом
./gradlew :mod:build                # jar у mod/build/libs; спершу збери дискету FreeDOS
./gradlew :emulator:freedosFloppy   # зібрати дискету FreeDOS; без неї тест встановлення пропускається
./gradlew :emulator:benchmark       # швидкість процесора
./gradlew :radio:benchmark          # навантаження від ефіру
./gradlew :radio:waterfall          # картинка спектра в radio/build/waterfall.png
emulator/tools/build_bios.sh        # перезібрати BIOS після змін, потрібен NASM
```

Щоб випустити версію, зміни `mod_version` у `gradle.properties` і додай опис у `docs/releases/<версія>.md`. Після
push у `main` GitHub Actions прожене тести й опублікує реліз.
