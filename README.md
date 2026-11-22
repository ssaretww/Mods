# Realistic FX (Fabric 1.21.4, Mojang mappings, Java 21)

Клиентский мод: атмосферы (зима/Новый год, осень, Хэллоуин), погода (дождь/гроза/ясно),
частицы вокруг игрока (пыль, светлячки, снег, листья, угли, души), салюты, цветокор.
Меню: клавиша **O** (меняется в Управлении). Конфиг: `config/realisticfx.json`.

## Сборка
    ./gradlew build        (Windows: gradlew.bat build)
Готовый jar: `build/libs/realisticfx-1.0.0.jar` -> в папку `mods`.
Нужны: Fabric Loader, Fabric API. Для шейдеров: Sodium + Iris.

## Шейдерпак
Папку/zip `RealisticFX_Shaders` положить в `shaderpacks`, включить в Iris.
Мод не трогает рендер, поэтому совместим с любыми шейдерами (MakeUp Ultra Fast и т.д.).
Если включён шейдерпак со своим цветокором - выключи "Цветокоррекция" в меню мода.
