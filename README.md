# TactCraft

Мод для Minecraft (NeoForge 1.21.1), який симулює комп'ютери та зв'язок 1981–1993 років.

- [PLAN.md](PLAN.md): план і стан
- [ASSETS.md](ASSETS.md): список текстур, моделей і звуків

## Розробка

Потрібна Java 21.

```
./gradlew test                      # тести
./gradlew :emulator:freedosFloppy   # зібрати дискету FreeDOS; без неї тест встановлення пропускається
./gradlew :emulator:benchmark       # швидкість процесора
emulator/tools/build_bios.sh        # перезібрати BIOS після змін, потрібен NASM
```
