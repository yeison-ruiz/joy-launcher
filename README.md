# Joy Launcher

Pantalla de inicio para la pantalla Android del Chevrolet Joy: Google Maps con tráfico en vivo, control de Spotify, hora, clima y velocidad, todo a la vista.

## Instalar
1. Ve a **Releases** y descarga el último `JoyLauncher-v1.X.apk`.
2. Ábrelo en la pantalla del carro e instálalo (permite "fuentes desconocidas").
3. Presiona el botón **Home** y elige **Joy Launcher → Siempre**.
4. Acepta el permiso de ubicación y toca el panel de música para activar el **Acceso a notificaciones**.

## API key de Google Maps
Settings del repo → Secrets and variables → Actions → New repository secret
- Nombre: `MAPS_API_KEY`
- Valor: tu clave (Google Cloud → Maps SDK for Android)

Cada push a `main` compila una APK nueva automáticamente.
