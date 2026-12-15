<?php

require_once __DIR__ . '/db.php';

if (($_SERVER['REQUEST_METHOD'] ?? '') === 'OPTIONS') responder(200, ['ok' => true]);

$r      = $_GET['r'] ?? '';
$metodo = $_SERVER['REQUEST_METHOD'] ?? 'GET';
$device = $_GET['device'] ?? DEVICE_ID;

try {
    switch ($r) {

        case 'login': {
            if ($metodo !== 'POST') error(405, 'usa POST');
            $b = cuerpo();
            $correo = trim($b['correo'] ?? '');
            $clave  = (string)($b['clave'] ?? '');
            $st = db()->prepare('SELECT id, clave_hash, rol FROM usuarios WHERE correo = ?');
            $st->execute([$correo]);
            $u = $st->fetch();
            if (!$u || !password_verify($clave, $u['clave_hash'])) error(401, 'correo o clave incorrectos');
            $token = bin2hex(random_bytes(24));
            $exp = time() + 60 * 60 * 24 * 60;
            db()->prepare('INSERT INTO sesiones (token, usuario_id, expira_en) VALUES (?, ?, ?)')
                ->execute([$token, $u['id'], $exp]);
            responder(200, ['ok' => true, 'token' => $token, 'correo' => $correo, 'rol' => $u['rol']]);
        }

        case 'estado': {
            exigirSesion();
            if ($metodo === 'GET') {
                $st = db()->prepare('SELECT * FROM estado WHERE device_id = ?');
                $st->execute([$device]);
                $e = $st->fetch();
                if (!$e) responder(200, ['ok' => true, 'estado' => null]);
                responder(200, ['ok' => true, 'estado' => [
                    'deviceId'     => $e['device_id'],
                    'humedadSuelo' => (int)$e['humedad_suelo'],
                    'temperatura'  => (float)$e['temperatura'],
                    'humedadAire'  => (float)$e['humedad_aire'],
                    'bomba'        => (bool)$e['bomba'],
                    'restanteS'    => (int)$e['restante_s'],
                    'modo'         => $e['modo'],
                    'umbral'       => (int)$e['umbral'],
                    'duracion'     => (int)$e['duracion'],
                    'alarma'       => (bool)$e['alarma'],
                    'sensorOk'     => (bool)$e['sensor_ok'],
                    'tempOk'       => (bool)$e['temp_ok'],
                    'modoSensor'   => $e['modo_sensor'],
                    'actualizadoEn' => (int)$e['actualizado_en'],
                ]]);
            }

            $b = cuerpo();
            $st = db()->prepare(
                'INSERT INTO estado
                   (device_id, humedad_suelo, temperatura, humedad_aire, bomba, restante_s,
                    modo, umbral, duracion, alarma, sensor_ok, temp_ok, modo_sensor, actualizado_en)
                 VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                 ON DUPLICATE KEY UPDATE
                   humedad_suelo=VALUES(humedad_suelo), temperatura=VALUES(temperatura),
                   humedad_aire=VALUES(humedad_aire), bomba=VALUES(bomba), restante_s=VALUES(restante_s),
                   modo=VALUES(modo), umbral=VALUES(umbral), duracion=VALUES(duracion), alarma=VALUES(alarma),
                   sensor_ok=VALUES(sensor_ok), temp_ok=VALUES(temp_ok), modo_sensor=VALUES(modo_sensor),
                   actualizado_en=VALUES(actualizado_en)'
            );
            $st->execute([
                $device,
                (int)($b['humedadSuelo'] ?? 0), (float)($b['temperatura'] ?? 0), (float)($b['humedadAire'] ?? 0),
                !empty($b['bomba']) ? 1 : 0, (int)($b['restanteS'] ?? 0),
                $b['modo'] ?? 'auto', (int)($b['umbral'] ?? 35), (int)($b['duracion'] ?? 8),
                !empty($b['alarma']) ? 1 : 0, !empty($b['sensorOk']) ? 1 : 0, !empty($b['tempOk']) ? 1 : 0,
                $b['modoSensor'] ?? 'digital', time(),
            ]);
            responder(200, ['ok' => true]);
        }

        case 'lecturas': {
            exigirSesion();
            if ($metodo === 'GET') {
                $desde = (int)($_GET['desde'] ?? 0);
                $st = db()->prepare(
                    'SELECT humedad_suelo, temperatura, humedad_aire, medido_en
                     FROM lecturas WHERE device_id = ? AND medido_en >= ?
                     ORDER BY medido_en ASC LIMIT 2000'
                );
                $st->execute([$device, $desde]);
                $out = [];
                foreach ($st as $l) {
                    $out[] = [
                        'humedadSuelo' => (int)$l['humedad_suelo'],
                        'temperatura'  => (float)$l['temperatura'],
                        'humedadAire'  => (float)$l['humedad_aire'],
                        'medidoEn'     => (int)$l['medido_en'],
                    ];
                }
                responder(200, ['ok' => true, 'lecturas' => $out]);
            }
            $b = cuerpo();
            db()->prepare(
                'INSERT INTO lecturas (device_id, humedad_suelo, temperatura, humedad_aire, medido_en)
                 VALUES (?,?,?,?,?)'
            )->execute([
                $device, (int)($b['humedadSuelo'] ?? 0), (float)($b['temperatura'] ?? 0),
                (float)($b['humedadAire'] ?? 0), (int)($b['medidoEn'] ?? time()),
            ]);
            responder(200, ['ok' => true]);
        }

        case 'riegos': {
            exigirSesion();
            if ($metodo === 'GET') {
                $st = db()->prepare(
                    'SELECT modo, duracion_s, hum_antes, hum_despues, regado_en, uid
                     FROM riegos WHERE device_id = ? ORDER BY regado_en DESC LIMIT 50'
                );
                $st->execute([$device]);
                $out = [];
                foreach ($st as $x) {
                    $out[] = [
                        'modo'        => $x['modo'],
                        'duracionS'   => (int)$x['duracion_s'],
                        'humAntes'    => (int)$x['hum_antes'],
                        'humDespues'  => (int)$x['hum_despues'],
                        'regadoEn'    => (int)$x['regado_en'],
                        'uid'         => $x['uid'],
                    ];
                }
                responder(200, ['ok' => true, 'riegos' => $out]);
            }
            $b = cuerpo();

            db()->prepare(
                'INSERT INTO riegos (device_id, modo, duracion_s, hum_antes, hum_despues, regado_en, uid)
                 VALUES (?,?,?,?,?,?,?)
                 ON DUPLICATE KEY UPDATE hum_despues = VALUES(hum_despues)'
            )->execute([
                $device, $b['modo'] ?? 'auto', (int)($b['duracionS'] ?? 0),
                (int)($b['humAntes'] ?? 0), (int)($b['humDespues'] ?? 0),
                (int)($b['regadoEn'] ?? time()), $b['uid'] ?? 'esp32',
            ]);
            responder(200, ['ok' => true]);
        }

        case 'comandos': {
            $u = exigirSesion();
            if ($metodo === 'GET') {

                $st = db()->prepare(
                    'SELECT id, tipo, segundos, modo, umbral, duracion, alarma, creado_en
                     FROM comandos WHERE device_id = ? AND estado = "pendiente"
                     ORDER BY creado_en ASC LIMIT 5'
                );
                $st->execute([$device]);
                $out = [];
                foreach ($st as $c) {
                    $out[] = [
                        'id'       => (int)$c['id'],
                        'tipo'     => $c['tipo'],
                        'segundos' => $c['segundos'] !== null ? (int)$c['segundos'] : null,
                        'modo'     => $c['modo'],
                        'umbral'   => $c['umbral'] !== null ? (int)$c['umbral'] : null,
                        'duracion' => $c['duracion'] !== null ? (int)$c['duracion'] : null,
                        'alarma'   => $c['alarma'] !== null ? (bool)$c['alarma'] : null,
                        'creadoEn' => (int)$c['creado_en'],
                    ];
                }
                responder(200, ['ok' => true, 'comandos' => $out]);
            }

            $b = cuerpo();
            $tipo = $b['tipo'] ?? '';
            if (!in_array($tipo, ['riego', 'modo', 'config'], true)) error(400, 'tipo invalido');
            db()->prepare(
                'INSERT INTO comandos (device_id, tipo, estado, segundos, modo, umbral, duracion, alarma, uid, creado_en)
                 VALUES (?,?,"pendiente",?,?,?,?,?,?,?)'
            )->execute([
                $device, $tipo,
                isset($b['segundos']) ? (int)$b['segundos'] : null,
                $b['modo'] ?? null,
                isset($b['umbral']) ? (int)$b['umbral'] : null,
                isset($b['duracion']) ? (int)$b['duracion'] : null,
                isset($b['alarma']) ? (!empty($b['alarma']) ? 1 : 0) : null,
                (string)$u['id'], time(),
            ]);
            responder(200, ['ok' => true, 'id' => (int)db()->lastInsertId()]);
        }

        case 'comando_hecho': {
            exigirSesion();
            if ($metodo !== 'POST') error(405, 'usa POST');
            $b = cuerpo();
            db()->prepare(
                'UPDATE comandos SET estado = ?, resultado = ?, atendido_en = ? WHERE id = ? AND device_id = ?'
            )->execute([
                $b['estado'] ?? 'hecho', $b['resultado'] ?? 'ok', time(),
                (int)($b['id'] ?? 0), $device,
            ]);
            responder(200, ['ok' => true]);
        }

        default:
            error(404, 'ruta desconocida');
    }
} catch (Throwable $e) {
    error(500, 'error del servidor: ' . $e->getMessage());
}
