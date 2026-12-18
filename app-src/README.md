# Radar GA (Gordita Ancha)

App Android que lee las notificaciones de WhatsApp, detecta oportunidades de compra y avisa.

- `engine/`: motor puro en Kotlin (normalización, palabras clave, puntaje, deduplicación, marcas nuevas). Se prueba en la compu.
- `service/`: lector de notificaciones (`WhatsAppListener`) y el flujo (`Radar.process`).
- `data/`: SQLite local y ajustes.
- `alert/`: notificación local y copia opcional a Telegram.
- `ui/`: pantallas.

Compilar: `ANDROID_HOME=... gradle :app:assembleDebug`. Pruebas: `gradle :app:testDebugUnitTest -i`.
