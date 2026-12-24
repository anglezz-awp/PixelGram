<p align="center">
  <img src="docs/assets/pixelgram_hero.png" alt="PixelGram Android" width="100%" />
</p>

# PixelGram Android

Открытый неофициальный клиент Telegram для Android с дизайном **Material You**, расширенной приватностью, зашифрованным режимом шпиона, настраиваемыми звуками интерфейса и системой плагинов **как в exteraGram** (Elyx / Chaquopy).

> Не является официальным приложением Telegram. Исходный код открыт для проверки; официальные сборки подписываются единым ключом `CN=PixelGram` (`SHA-256: f9463e06d2b6f2256fbb35692fca4fa0af7258bd521661acf1b7f498554883e1`).

---

## Темы и акценты

<p align="center">
  <img src="docs/assets/pixelgram_themes.png" alt="PixelGram Themes and Accent Presets" width="100%" />
</p>

- Темы **OLED**, **Vibrant**, **TonalSpot**, **Expressive**, **Monochrome** и светлый режим.
- **12 готовых пресетов цвета акцента** с живым предпросмотром («Кнопка / Ссылка / Чат ✓✓»).
- Полная **своя палитра (HEX / HSV)** для точной настройки цвета.
- Тактильные мягкие звуки интерфейса (`SoundPool`) и адаптивная анимация снежинок (`~30 FPS`, автоматическое замедление в энергосбережении).

---

## Возможности и безопасность

<p align="center">
  <img src="docs/assets/pixelgram_features.png" alt="PixelGram Features" width="100%" />
</p>

- **Система плагинов как в exteraGram / Elyx / Chaquopy**: каталог плагинов, локальная установка `.plugin` / `.elyx` / `.eaf` через кнопку `+`, безопасный режим и отключаемый раздел «Встроенные».
- **Изолированный анализатор плагинов (`extera_analyzer`)**: проверка перед установкой для `arm64-v8a` и `armeabi-v7a`, обязательное подтверждение отчёта для `CRITICAL` (даже для доверенных) и `DANGER` (для недоверенных), автоматическое снятие галочки «Включить после установки» для опасных плагинов.
- **Призрак и Анти-удаление (Spy Mode)**: сохранение удалённых сообщений, истории правок (с корректным отображением своих сообщений справа и собеседника слева), архив исчезающих медиа и гибкие исключения по чатам.
- **Локальное шифрование**: тексты удалённых сообщений и ревизий в `pixelgram_ghost.db` шифруются через **Android Keystore (`AES-256-GCM`)**.
- **Защита официальной сборки**: `AppIntegrityGuard` (Java + нативный C++, проверка подписи, пакета, `FLAG_DEBUGGABLE` и запрет `hasMultipleSigners()`), `network_security_config` (только HTTPS), запрет резервного копирования приватных данных.
- **Уведомления**: поддержка **Firebase Cloud Messaging (FCM)** и оптимизированное восстановление соединения при мигании сети.

---

## Актуальный релиз

Скачать подписанный APK можно в разделе [Releases](https://github.com/anglezz-awp/PixelGram/releases/tag/v13.5.0-plugins.2).

- **Версия:** `13.5.0 (Plugins, rev.2)`
- **APK SHA-256:** `DCCEA351E3A1E3E8FAA1D914654E9D0EEB9084C74847B1E08301694DA8BB4167`

---

## Сборка из исходников

Секреты подписи и Firebase-конфиг не хранятся в репозитории.

1. Создайте `local.properties` (или `signing.properties` / переменные окружения):
   ```properties
   RELEASE_STORE_FILE=../TMessagesProj/config/your_release.jks
   RELEASE_STORE_PASSWORD=your_store_password
   RELEASE_KEY_ALIAS=your_alias
   RELEASE_KEY_PASSWORD=your_key_password
   ```
2. (Опционально для своего FCM) Положите клиентский `google-services.json` в `~/.pixelgram/google-services.json`.
3. Соберите release APK:
   ```powershell
   .\gradlew.bat :TMessagesProj_App:assembleAfatRelease
   ```

---

## Лицензия и атрибуция

- Базируется на исходном коде [Telegram for Android](https://github.com/DrKLO/Telegram) (GNU GPL v2+).
- Совместимая система плагинов и анализатор адаптированы на основе открытых наработок [exteraGram](https://github.com/exteraSquad/exteraGram) (GNU GPL v3+ с дополнительными условиями).
