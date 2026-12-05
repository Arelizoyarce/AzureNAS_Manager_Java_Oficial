-- =====================================================================
-- Usuarios y grupo de PRUEBA (QA) para Postman, JMeter y OWASP ZAP.
-- Ejecutar DESPUÉS de importar azure_nas_manager.sql.
-- Se puede ejecutar varias veces sin duplicar datos.
--
--   qa-admin@azurenas.test   / Admin#2026    (ADMINISTRADOR, id 100)
--   qa-usuario@azurenas.test / Usuario#2026  (USUARIO,       id 101)
--   Grupo "QA Postman" (id 100) creado por qa-usuario
--
-- Son credenciales de prueba: NO usarlas en un entorno real.
-- =====================================================================
INSERT INTO usuario (id_usuario, nombres, apellidos, correo, password_hash, fecha_creacion, estado, id_rol) VALUES
  (100, 'QA', 'Administrador', 'qa-admin@azurenas.test',   '$2a$10$OOArjdu1QtxDe3c/phDJROio55a0CvPWvX.aofigrK.mBaubneVGC', NOW(), 1, 1),
  (101, 'QA', 'Usuario',       'qa-usuario@azurenas.test', '$2a$10$cmOP03IzICnadU8aUO4QK.nEsL9.1R0MiBfH96/bfa7eWfB82pMNq', NOW(), 1, 2)
ON DUPLICATE KEY UPDATE password_hash = VALUES(password_hash), estado = 1;

INSERT INTO grupo (id_grupo, nombre, descripcion, creador_id) VALUES
  (100, 'QA Postman', 'Grupo para pruebas automatizadas', 101)
ON DUPLICATE KEY UPDATE creador_id = 101;

INSERT IGNORE INTO grupo_usuario (grupo_id, usuario_id) VALUES (100, 101);
