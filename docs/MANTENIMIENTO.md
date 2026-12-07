# Manual de mantenimiento – AzureNAS Manager

**Curso:** Integrador I: Sistemas Software · **Grupo 2**

## 1. Tareas automatizadas

| Tarea | Frecuencia | Script | Dónde corre |
|---|---|---|---|
| Respaldo de la base de datos y de `uploads/` | Diaria, 02:00 (Lima) | `scripts/backup.sh` | Cron del servidor **o** GitHub Actions (`backup-programado.yml`) |
| Chequeo de salud de la aplicación | Cada 5 min (cron) / 30 min (Actions) | `scripts/healthcheck.sh` (3 reintentos: Render tarda 1-2 min en despertar) | Cron o GitHub Actions |
| Limpieza de logs antiguos | Domingos, 03:30 | `scripts/limpiar-logs.sh` | Cron |
| Rotación de logs de la aplicación | Diaria, 14 días | Logback (automático) | Dentro de la app |

Todas escriben en `logs/mantenimiento.log` con el mismo formato estructurado de la app.

## 2. Respaldos
- El script usa `mysqldump --single-transaction`, por lo que no bloquea la base mientras respalda.
- Genera `azure_nas_manager_FECHA.sql.gz` con su `.sha256` y `uploads_FECHA.tar.gz`.
- Valida que el gzip sea íntegro y que el volcado termine con `-- Dump completed` (un volcado vacío o
  cortado se rechaza con código 2 y se borra).
- Retención de 14 días (`RETENTION_DAYS`). En GitHub Actions el respaldo queda 30 días como artefacto.
- **En GitHub Actions el respaldo se cifra (AES-256) antes de subirse**, porque el repositorio es público
  y cualquier usuario de GitHub podría descargar un artefacto sin cifrar (contiene correos y hashes).
- La clave de MySQL se pasa por variable de entorno (`MYSQL_PWD`) y nunca en la línea de comandos.

### Instalación del cron
```bash
chmod +x scripts/*.sh
crontab scripts/crontab.txt
crontab -l          # verificar
```

### GitHub Actions (alternativa para Render)
Render no ofrece cron en el plan gratuito, por eso el respaldo se programa desde GitHub.
Crear en *Settings → Secrets and variables → Actions* los secretos `DB_HOST`, `DB_PORT`,
`DB_USERNAME`, `DB_PASSWORD`, `DB_NAME` y `BACKUP_PASSPHRASE` (la clave con la que se cifra el respaldo;
guardarla en un lugar seguro, sin ella el respaldo no se puede leer). Para la demo se puede lanzar
manualmente con *Actions → Backup programado y chequeo de salud → Run workflow*.

Notas importantes:
- GitHub **solo ejecuta los horarios (`schedule`) del workflow que está en la rama por defecto (`main`)**.
  Hasta que se haga el merge, solo funciona el botón *Run workflow*.
- En repositorios sin actividad por 60 días GitHub pausa los workflows programados.
- Si el chequeo de salud falla, el workflow queda en rojo y GitHub envía un correo: esa es la alerta.

## 3. Restauración
Si el respaldo viene de GitHub Actions, primero se descifra:
```bash
export BACKUP_PASSPHRASE='la-clave-guardada'
openssl enc -d -aes-256-cbc -pbkdf2 -pass env:BACKUP_PASSPHRASE \
  -in azure_nas_manager_20261207_020000.sql.gz.enc -out azure_nas_manager_20261207_020000.sql.gz
```
Luego se restaura:
```bash
./scripts/restore.sh backups/azure_nas_manager_20261207_020000.sql.gz
```
Verifica el checksum, valida el gzip y pide confirmación antes de sobrescribir la base.
Los archivos se recuperan con `tar -xzf backups/uploads_FECHA.tar.gz`.

**Prueba de restauración:** una vez al mes restaurar el último respaldo en una base de prueba
y comprobar que se puede iniciar sesión con `qa-admin@azurenas.test`.

## 4. Mantenimiento preventivo
- **Semanal:** revisar `azurenas-errores.log`, espacio en disco y que existan respaldos recientes.
- **Mensual:** probar la restauración, actualizar dependencias (`./mvnw versions:display-dependency-updates`) y correr las pruebas (`./mvnw verify`, Postman, JMeter).
- **Antes de cada despliegue:** ejecutar el respaldo manualmente y esperar el pipeline en verde.

## 5. Problemas frecuentes
| Síntoma | Causa probable | Acción |
|---|---|---|
| `backup.sh` termina con código 1 | Credenciales o host incorrectos | Revisar variables `DB_*` y conectividad |
| Código 2 | Respaldo vacío o corrupto | Repetir y revisar permisos del usuario MySQL |
| Healthcheck devuelve 503 | Base de datos caída | Revisar el servicio MySQL y los logs de la app |
| Render "dormido" tras inactividad | Plan gratuito | El primer chequeo lo despierta; esperar ~1-2 min (el script reintenta solo) |
| Falla el paso "Cifrar respaldo" | Falta el secreto `BACKUP_PASSPHRASE` | Crearlo en *Settings → Secrets* |

## 6. Limitaciones conocidas
- En Render (plan gratuito) el disco no es persistente: la carpeta `uploads/` se borra en cada despliegue.
  El respaldo de **la base de datos** (Aiven) sí es completo; el de archivos solo incluye lo que exista en el momento.
- Aiven también hace sus propios respaldos automáticos; el script es un respaldo adicional bajo nuestro control.
