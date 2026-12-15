# Verdi en tu servidor (signaltech.app) — PHP + MySQL

Reemplaza a Firebase. El ESP32 y la app hablan con tu API en
`https://signaltech.app/verdi/api.php`.

## 1. Subir los archivos
Sube la carpeta `server/` a tu hosting, por ejemplo en `public_html/verdi/`, de modo que quede:
```
https://signaltech.app/verdi/api.php
https://signaltech.app/verdi/instalar.php
https://signaltech.app/verdi/esquema.sql
https://signaltech.app/verdi/db.php
https://signaltech.app/verdi/config.php
```

## 2. Crear la base de datos
En tu panel (cPanel/phpMyAdmin): crea una base de datos MySQL (ej. `verdi`) y un usuario con permisos sobre ella.

## 3. Configurar
Copia `config.example.php` como **`config.php`** y completa:
- `DB_NAME`, `DB_USER`, `DB_PASS` con los datos de la base del paso 2.
- `ADMIN_EMAIL` y `ADMIN_PASS` (pon tu correo y una clave propia y larga).

## 4. Instalar
Abre en el navegador `https://signaltech.app/verdi/instalar.php`.
Debe decir *"Tablas creadas"*, *"Usuario administrador listo"* y *"Listo"*.
**Luego BORRA `instalar.php`** del servidor (ya no se necesita).

## 5. Probar el API (opcional, desde tu PC)
```
curl -X POST "https://signaltech.app/verdi/api.php?r=login" \
     -H "Content-Type: application/json" \
     -d '{"correo":"admin@ejemplo.cl","clave":"CAMBIA_ESTA_CLAVE"}'
```
Debe devolver `{"ok":true,"token":"...","rol":"admin"}`.

## 6. Firmware y app
- En `firmware/verdi_esp32/secrets.h` ya quedó `SERVER_URL` apuntando a tu API; pon ahí el correo y la clave.
- La app ya apunta a `https://signaltech.app/verdi/` (en `Config.kt`) y el login usa tu servidor.

## Seguridad
- Todo va por HTTPS (TLS), así que el tráfico viaja cifrado.
- La clave del usuario se guarda **hasheada** (`password_hash`) en la base; nunca en texto plano.
- Cada petición (menos el login) exige un token válido que caduca a los 60 días.
- `config.php` está en `.gitignore`: no subas tus claves a GitHub.

## Tablas
`usuarios`, `sesiones`, `estado`, `lecturas`, `riegos`, `comandos` (ver `esquema.sql`).
