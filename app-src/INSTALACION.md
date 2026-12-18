# Radar GA: instalación en tu Moto G14

Te va a llevar unos 10 minutos. Todo se hace desde el celular.

## 1. Instalar la app

1. En el celular, descargá el archivo **RadarGA-v0.2.apk** (está adjunto en el hilo).
2. Tocá el archivo descargado. Android te va a decir que no se pueden instalar apps de esa fuente.
3. Tocá **Configuración** y activá **Permitir de esta fuente**. Volvé atrás.
4. Tocá **Instalar**. Si aparece un aviso de Play Protect ("app desconocida"), tocá **Más detalles** y después **Instalar de todas formas**.
   El aviso sale porque la app no está en Play Store. La hicimos nosotros y no manda nada a ningún servidor.

## 2. Darle los permisos

1. Abrí **Radar GA**. Te va a pedir permiso para mostrar notificaciones: tocá **Permitir**.
2. Arriba vas a ver "⚠️ Falta darle acceso a las notificaciones". Tocá **Dar acceso a notificaciones**.
3. En la lista, buscá **Radar GA** y activalo. Android te avisa que la app va a poder leer tus notificaciones: tocá **Permitir**.
   - En Android 14 a veces el interruptor aparece gris ("configuración restringida"). En ese caso:
     Ajustes → Apps → Radar GA → tocá los **tres puntitos** arriba a la derecha → **Permitir configuración restringida**. Después volvé al paso 3.
4. Volvé a la app. Tiene que decir **● Radar activo**.
5. Entrá a **Ajustes** → **Quitar ahorro de batería** → **Permitir**. Así Android no cierra el radar.

## 3. Preparar WhatsApp

Un grupo silenciado no genera notificación, y entonces el radar no lo ve.

1. En WhatsApp, entrá a cada grupo que quieras vigilar → nombre del grupo → **Silenciar notificaciones** → desactivalo.
2. Para que no te vuelvan loco, silencialos desde Android, que es otra cosa:
   Ajustes del celu → **Apps** → **WhatsApp** → **Notificaciones** → **Notificaciones de grupo** → elegí **Silencioso**.
   Así los grupos no suenan, pero el radar los sigue leyendo.
3. No deslices las notificaciones de WhatsApp para borrarlas apenas llegan. No pasa nada si lo hacés, pero el radar las lee al instante, así que no hace falta.

## 4. Comprobar que funciona

1. En la app, tocá **Probar un mensaje**, pegá "Liquido dos baggy JNCO originales talle 34" y tocá **Analizar**. Tiene que decir **ALTA**.
2. En **Ajustes**, tocá **Probar una alerta**. Te tiene que sonar una notificación 🔴.
3. Prueba real: pedile a alguien que mande "vendo buzo Ecko talle L" a un grupo de prueba. A los segundos te tiene que llegar la alerta. Tocala y se abre el grupo.

## 5. Telegram (opcional)

Sirve para tener una copia de las alertas y verlas desde la compu.

1. En Telegram buscá **@BotFather**, mandale `/newbot`, elegí un nombre y un usuario que termine en "bot".
2. Te da un **token** (un texto largo con dos puntos). Copialo.
3. En Radar GA → Ajustes → pegalo en "Token del bot".
4. Abrí tu bot nuevo en Telegram y mandale `/start`.
5. En la app tocá **Vincular** y después **Mandar prueba**.

El token es como una contraseña del bot: no lo compartas con nadie (tampoco en este chat).

## Qué hace y qué no hace

- Lee solo las notificaciones de WhatsApp y WhatsApp Business. No se conecta a WhatsApp, así que no hay riesgo de ban.
- Nunca escribe ni le responde a nadie.
- Guarda solo los mensajes que marcó como oportunidad. El resto no se guarda.
- Las fotos sin texto no se pueden analizar: solo el texto que las acompaña.
- Si apagás o reiniciás el celu, el radar vuelve solo. Si tocás una alerta vieja después de reiniciar, se abre WhatsApp en vez del grupo.

## Actualizaciones

- **Palabras clave y reglas:** se actualizan solas cada unos 20 minutos (y cada vez que abrís la app). No tenés que hacer nada.
  Lo que agregues o borres a mano desde la app se respeta.
- **App nueva:** cuando haya una versión nueva te llega un aviso y aparece arriba un botón dorado **Actualizar**.
  Tocalo, y la primera vez Android te va a pedir **Permitir de esta fuente** para Radar GA (activalo y volvé atrás).
  Después tocá **Actualizar** en la ventana de Android. Tu historial y tus palabras no se pierden.
- En **Ajustes → Actualizaciones** ves la versión de la app, la de las reglas y cuándo revisó por última vez.
