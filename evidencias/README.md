# Evidencias de la base de datos

Datos reales exportados del servidor (phpMyAdmin, MariaDB) el 15-12-2026 a las 00:43. Las horas están en **hora de Chile**. Se omiten las tablas `usuarios` y `sesiones` porque contienen correo, hash de clave y tokens.

## Archivos

| Archivo | Contenido |
|---|---|
| [`capturas/`](capturas) | Capturas de phpMyAdmin: lista de tablas, `comandos`, `estado`, `lecturas` y `riegos` |
| [`grafico_ultima_sesion.png`](grafico_ultima_sesion.png) | Humedad y temperatura de la última sesión de pruebas, con los riegos marcados |
| `comandos.csv`, `riegos.csv`, `lecturas.csv`, `estado.csv` | Filas de cada tabla, con la hora de Chile |
| `volcado_sin_credenciales.sql` | Volcado de la base sin los datos de `usuarios` ni `sesiones` |

## Lo que muestran

| Tabla | Filas | Qué prueba |
|---|---|---|
| `lecturas` | 1.173 | El ESP32 guarda una lectura cada 65 s (mediana) desde el 2-dic 23:33 hasta el 15-dic 00:43. Los saltos grandes son los días en que estuvo apagado |
| `riegos` | 11 | 3 riegos en modo automático con la tierra seca y 8 manuales, todos de 8 s. El `id` 8 no existe: la base descarta riegos repetidos (clave única por dispositivo y hora) |
| `comandos` | 16 | 15 órdenes ejecutadas por el ESP32 («hecho», resultado «ok») y 1 «expirado» |
| `estado` | 1 | Última foto del dispositivo: humedad 100 (húmeda), 23 °C, 49 % de humedad del aire, modo manual, umbral 25, riego de 8 s, sensores OK |

### Órdenes de riego del 14-dic (última sesión de pruebas)

| Orden | Creada | Ejecutada tras | Estado |
|---|---|---|---|
| 13 | 23:36:05 | 7 s | hecho · ok |
| 14 | 23:37:40 | 1 s | hecho · ok |
| 15 | 23:38:08 | 11 s | hecho · ok |
| 16 | 23:39:23 | 13 s | hecho · ok |

Cada una quedó registrada como riego manual de 8 s (`riegos` 9 a 12, entre las 23:36:20 y las 23:39:44).

### Orden vencida (se descarta)

La orden 12 (cambio de modo) se creó el 3-dic a las 21:28 con el ESP32 apagado. Cuando volvió a conectarse, 2,7 días después, el ESP32 **no la ejecutó** y la dejó en estado `expirado` con resultado «orden vencida». Es la regla de descartar órdenes de más de 5 minutos.

### Cambio de humedad

En el gráfico se ve el sensor pasar de «seca» a «húmeda» a las 23:14 del 14-dic, cuando se metió en tierra mojada.

### Latencia de las primeras pruebas

Las órdenes de los días 2 y 3 de diciembre tardaron entre 7 y 132 s en ejecutarse. Las cuatro del 14-dic tardaron entre 1 y 13 s.

## Qué no cubre

La base de datos no registra qué red usaba el celular ni qué vio en pantalla. El panel «En línea (internet)» con datos móviles, los LED, el monitor serie y la prueba con `curl` se muestran en el video.
