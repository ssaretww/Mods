# Дурак Онлайн (durak.rstgames.com) + Косынка для Galaxy Watch 4 и Android

Единый проект из двух модулей с общим `applicationId` (`com.example.durakklondike`):
- **`:wear`** — приложение для часов (Galaxy Watch 4, 450×450 px, Wear OS 3+):
  - Главное меню из 2 пунктов: **1. Дурак**, **2. Косынка** + кнопка **Выход**.
  - Оптимизация под DPI и круглый экран (`DpiHelper`, безопасные хорды циферблата).
  - Полная блокировка системного свайпа выхода (`windowSwipeToDismiss = false`) и кнопки «Назад» — выход из игры только по кнопке **«Выход»**.
  - Подключён официальный сайт **Дурак Онлайн**: `https://durak.rstgames.com/play/`.
  - Экран входа в «Дурак»: **«Войти через телефон»** (`RemoteActivityHelper` + `MessageClient`/`DataClient`) и **«Войти на часах»** (встроенный адаптированный `WebView`).
  - Игровой экран «Дурак Онлайн»: сверху козырь, остаток колоды и индикатор хода; по центру карты на столе с крупными мастями и номиналами; снизу лента карт в руке с прокруткой **безелем** (`RotaryEncoder`); крупная кнопка действия («Бито», «Взять» или «Пас»); блокировка засыпания экрана и Wi-Fi (`FLAG_KEEP_SCREEN_ON`, `WifiLock`).
- **`:mobile`** — лёгкий компаньон для телефона:
  - Автоматически открывается с часов по `RemoteActivityHelper`.
  - Загружает `https://durak.rstgames.com/play/`, отслеживает завершение входа/регистрации в `WebView` (URL, `CookieManager`, `localStorage`), передаёт сессию на часы по Bluetooth и сам закрывается (`finish()`).

## Сборка готовых APK
1. **Через GitHub Actions (без Android Studio):**
   Загрузите содержимое папки `durak-klondike-watch` в репозиторий на GitHub -> вкладка **Actions** -> **Build Wear & Mobile APKs**.
   Будут собраны два подписанных APK:
   - `wear-release.apk` (для часов)
   - `mobile-release.apk` (для телефона)
2. **Локально через Gradle / Termux:**
   ```bash
   gradle :wear:assembleRelease :mobile:assembleRelease --no-daemon
   ```

## Установка на часы и телефон
```bash
# На телефон:
adb install mobile-release.apk

# На часы (по отладке Wi-Fi):
adb connect <IP_часов>:<порт>
adb install wear-release.apk
```

## Изменения v4 (Дурак теперь — настоящий сайт в WebView, DurakBridge/DurakGameView больше не используются)
- Исправлена ошибка компиляции в `DurakBridge.java` (потерянные `\`), токен и JSON теперь экранируются через `JSONObject.quote`.
- ВАЖНО: `DurakBridge` разбирает условный JSON-протокол (`hand`, `table`, `deckCount`...). Реальный сайт durak.rstgames.com — WebGL2-игра с собственным протоколом, поэтому нативный экран карт без доработки данных получать не будет.
