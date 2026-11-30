# Pocket Casino: VIP Story (Godot 4.3, Wear OS)

Офлайн-игра для смарт-часов: сюжетная кампания из 4 уровней, 22 мини-игры, процедурные звуки и графика.
Только виртуальные бесплатные фишки, без реальных денег и микротранзакций.

## Как получить APK (без установки Godot)

1. Создайте на GitHub новый репозиторий (например `PocketCasinoVIP`), пустой.
2. Распакуйте `PocketCasinoVIP_Godot4_WearOS.zip` и загрузите **содержимое папки** в репозиторий
   (в корне должны лежать `project.godot`, `export_presets.cfg`, папка `.github`).
   Через сайт: *Add file → Upload files* (не забудьте скрытую папку `.github`, при необходимости используйте git).
   Через git:
   ```bash
   cd PocketCasinoVIP
   git init && git add . && git commit -m "Pocket Casino VIP"
   git branch -M main
   git remote add origin https://github.com/<ваш-ник>/PocketCasinoVIP.git
   git push -u origin main
   ```
3. Откройте вкладку **Actions**. Сборка стартует сама при push (или запустите вручную: *Build Godot APK → Run workflow*).
4. Через 5-10 минут скачайте `PocketCasinoVIP-wear.apk`:
   - **Actions → нужный запуск → Artifacts → PocketCasinoVIP-wear**, или
   - **Releases** (справа на главной странице репозитория), файл прикреплён к релизу `build-N`.
5. В логе шага *Check APK size* печатается итоговый размер (проверка < 200 МБ; ожидаемо 35-70 МБ).

## Установка на часы

Включите «Отладка по ADB / Wi-Fi» на часах и выполните:

```bash
adb connect <IP_часов>:5555
adb install -r PocketCasinoVIP-wear.apk
```

## Что внутри

| Часть | Файлы |
|---|---|
| Сюжет, баланс, сохранение `user://savegame.dat`, анти-банкротство, доход владельца | `scripts/GameState.gd`, `scripts/story*.gd` |
| Процедурный звук и музыка (AudioStreamGenerator) | `scripts/AudioSynthesizer.gd` (автозагрузка `Sfx`) |
| Адаптация к круглым/квадратным экранам | `scripts/SafeAreaAdapter.gd` + `stretch/mode=canvas_items`, `aspect=expand` |
| Эффекты: частицы, тряска камеры, вибрация | `scripts/Fx.gd` |
| Шейдеры: фон 4 миров, блеск золота, неон, монета 3D, песок | `shaders/*.gdshader` |
| База игр и 22 сцены | `scripts/base_game.gd`, `games/base_game.tscn`, `games/gNN_*.tscn` |

Прогрессия: 1 000 -> 10 000 -> 100 000 -> 1 000 000 фишек. Сюжетные вызовы (Леди Вайолет, Барон)
доступны кнопкой «ВЫЗОВ!» в меню. В меню также переключатель формы экрана (круг/квадрат) и Mute.

## Примечания

- Экспортируется debug-подписанный APK (debug keystore создаётся в CI) для установки через ADB.
- Wear OS Play Store-публикация требует отдельной релизной подписи и watch-манифеста (Gradle-сборка).
- Математика выплат: слоты и мини-игры калиброваны на RTP около 90-97 %.
