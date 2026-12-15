# Verdi – Riego automático IoT con ESP32 y app Android

Sistema IoT que mide la **humedad de la tierra** y la **temperatura**, muestra el estado con **tres LED** y permite monitorearlo y controlarlo desde una **app Android** (Kotlin), **desde cualquier red**.

- **Autor:** Sergio Campos Ortega · Sección TI3V42 · Aplicaciones Móviles para IoT · INACAP
- **Profesor:** César Lisandro Varela Monsalve
- **Video explicativo:** https://youtu.be/Rq6jWTt_12Y
- **Informe:** [`docs/Informe_Verdi_TI3V42.docx`](docs/Informe_Verdi_TI3V42.docx)
- **Mockup (Figma):** https://www.figma.com/design/lWNkur4b9nUO2hFHK1HPDN/mackoup-app-android?node-id=0-1&t=k4I3dvN8CGWcQy9k-1
- **APK de prueba:** [`release/Verdi-debug.apk`](release/Verdi-debug.apk) (Android 8.0 o superior)

> Los LED son los actuadores, con autorización del profesor (no hay bomba de agua). El riego es **simulado**: el LED amarillo parpadea mientras dura.

## Cómo funciona

![Arquitectura](docs/arquitectura.png)

1. El **ESP32** inicia sesión en la API propia (PHP + MySQL, HTTPS) y recibe un token.
2. Cada 10 s publica su estado (3 s mientras riega), cada minuto guarda una lectura y cada riego queda registrado.
3. La **app** pide el estado al servidor cada 5 s, por eso funciona aunque el celular esté en otra red.
4. Para regar, la app crea una **orden** en el servidor; el ESP32 la recoge cada 5 s, la marca como hecha **antes** de ejecutarla (no se repite) y descarta las de más de 5 minutos.
5. Si el celular está en la **misma red WiFi**, la app habla directo con el ESP32 (HTTP firmado con HMAC-SHA256 y nonce); si no responde, cambia sola al servidor.

![Flujo](docs/flujo.png)

| LED | Se enciende cuando |
|---|---|
| Rojo | La tierra está seca |
| Verde | La tierra está húmeda y la temperatura está entre 10 y 30 °C |
| Amarillo | Parpadea durante el riego simulado |

## Montaje

![Montaje real](docs/foto_montaje.png)

Esquema de conexiones (Cirkit Designer): [`docs/esquema_cirkit.png`](docs/esquema_cirkit.png)

## Contenido

| Carpeta | Qué hay |
|---|---|
| `app/` | App Android (Kotlin, MVVM, Retrofit/OkHttp, Material 3) |
| `firmware/verdi_esp32/` | Código del ESP32 (Arduino IDE). Copia `secrets.example.h` como `secrets.h` |
| `server/` | API REST en PHP, esquema MySQL, instalador y guía ([`GUIA_SERVIDOR.md`](server/GUIA_SERVIDOR.md)) |
| `evidencias/` | Datos reales de la base de datos, capturas y gráfico de las pruebas ([ver](evidencias/README.md)) |
| `docs/` | Informe y diagramas |
| `release/` | APK de prueba |

## Puesta en marcha

**1. Servidor.** Sube `server/` a tu hosting, copia `config.example.php` como `config.php`, completa los datos de MySQL y de la cuenta de administrador, abre `instalar.php` una vez y **bórralo del servidor**. Detalle en [`server/GUIA_SERVIDOR.md`](server/GUIA_SERVIDOR.md).

**2. ESP32.** Conexión (solo pines del lado derecho):

| Componente | Pin |
|---|---|
| Higrómetro de suelo (DO, digital) | GPIO 16 |
| DHT11 | GPIO 4 |
| LED verde / rojo / amarillo | GPIO 23 / 19 / 18 |
| Zumbador | GPIO 17 |
| OLED SSD1306 (SDA / SCL) | GPIO 21 / 22 |

Copia `firmware/verdi_esp32/secrets.example.h` como `secrets.h`, completa WiFi, clave del dispositivo, URL de la API y la cuenta, y carga `verdi_esp32.ino` desde el Arduino IDE. El higrómetro entrega solo «seca» o «húmeda» porque se usa su salida digital.

**3. App.** Abre la carpeta en Android Studio (JDK 17), sincroniza Gradle y ejecuta en un celular con Android 8.0+. La dirección del servidor está en `app/src/main/java/cl/bastidev/verdi/data/Config.kt`. Pruebas unitarias: `./gradlew test` (firma HMAC).

## Evidencias

Los datos de [`evidencias/`](evidencias/README.md) salen de la base de datos real del servidor tras las pruebas del 2, 3 y 14 de diciembre de 2026: 1.173 lecturas, 11 riegos y 16 órdenes (15 ejecutadas y 1 expirada por vieja).

## Seguridad y límites

Está detallado en la sección 8 y 12 del informe. Lo principal:

- Claves guardadas con `password_hash`, consultas preparadas (PDO), HTTPS hacia el servidor y firma HMAC con nonce en la red local.
- **No se suben** `secrets.h`, `config.php` ni `local.properties` (están en `.gitignore`). Los datos de ejemplo de este repositorio son placeholders.
- Límites conocidos: el ESP32 no valida el certificado del servidor (`setInsecure`), la API no valida el rol del usuario, el token queda guardado sin cifrar en el celular, el tráfico local es HTTP firmado (no cifrado) y la página de diagnóstico del puerto 8080 no tiene clave.
- El APK de `release/` es de depuración y se generó antes del último ajuste de mensajes de error de la app; para tener ese ajuste hay que volver a compilar.
