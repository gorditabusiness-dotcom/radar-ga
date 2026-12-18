# Radar GA

Radar de oportunidades de compra para Gordita Ancha. App Android que lee las notificaciones de WhatsApp
(sin conectarse a WhatsApp) y avisa cuando aparece una marca o prenda interesante.

## Archivos que lee la app

- `rules.json`: palabras clave y umbrales. La app lo revisa cada ~20 minutos y aplica los cambios sola.
  Subí `version` en 1 cada vez que lo cambies; si no, la app lo ignora.
- `update.json`: última versión de la app. Si `versionCode` es mayor que la instalada, aparece el botón "Actualizar".
- `apk/RadarGA.apk`: la última versión de la app.

## Código

`app-src/` tiene el código de la app (Kotlin). La clave de firma NO está acá: se guarda aparte.
