<?php

require_once __DIR__ . '/db.php';
header('Content-Type: text/plain; charset=utf-8');

try {
    $sql = file_get_contents(__DIR__ . '/esquema.sql');

    $sql = preg_replace('/^\s*--.*$/m', '', $sql);
    foreach (array_filter(array_map('trim', explode(';', $sql))) as $stmt) {
        if ($stmt !== '' && stripos($stmt, 'SET NAMES') !== 0) {
            db()->exec($stmt);
        }
    }
    echo "Tablas creadas.\n";

    $hash = password_hash(ADMIN_PASS, PASSWORD_DEFAULT);
    $st = db()->prepare(
        'INSERT INTO usuarios (correo, clave_hash, rol, creado_en) VALUES (?, ?, "admin", ?)
         ON DUPLICATE KEY UPDATE clave_hash = VALUES(clave_hash), rol = "admin"'
    );
    $st->execute([ADMIN_EMAIL, $hash, time()]);
    echo "Usuario administrador listo: " . ADMIN_EMAIL . "\n";

    echo "\nListo. AHORA BORRA este archivo instalar.php del servidor.\n";
} catch (Throwable $e) {
    http_response_code(500);
    echo "ERROR: " . $e->getMessage() . "\n";
}
