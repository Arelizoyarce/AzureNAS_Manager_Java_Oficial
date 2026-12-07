#!/usr/bin/env bash
# Respaldo de la base de datos MySQL y de la carpeta uploads/.
# Variables: DB_HOST DB_PORT DB_USERNAME DB_PASSWORD DB_NAME BACKUP_DIR UPLOADS_DIR RETENTION_DAYS
set -euo pipefail

DB_HOST="${DB_HOST:-localhost}"
DB_PORT="${DB_PORT:-3306}"
DB_USERNAME="${DB_USERNAME:-root}"
DB_NAME="${DB_NAME:-azure_nas_manager}"
BACKUP_DIR="${BACKUP_DIR:-./backups}"
UPLOADS_DIR="${UPLOADS_DIR:-./uploads}"
RETENTION_DAYS="${RETENTION_DAYS:-14}"
LOG_FILE="${LOG_FILE:-./logs/mantenimiento.log}"
FECHA="$(date +%Y%m%d_%H%M%S)"

mkdir -p "$BACKUP_DIR" "$(dirname "$LOG_FILE")"
log() { echo "fecha=$(date -Iseconds) tarea=backup nivel=$1 | $2" | tee -a "$LOG_FILE"; }

export MYSQL_PWD="${DB_PASSWORD:-}"   # evita pasar la clave en la línea de comandos
SQL="$BACKUP_DIR/${DB_NAME}_${FECHA}.sql.gz"

log INFO "Inicio de respaldo de ${DB_NAME} en ${DB_HOST}:${DB_PORT}"
if ! mysqldump -h "$DB_HOST" -P "$DB_PORT" -u "$DB_USERNAME" \
      --single-transaction --routines --triggers --no-tablespaces "$DB_NAME" | gzip > "$SQL"; then
  log ERROR "Falló mysqldump"; rm -f "$SQL"; exit 1
fi
# Verifica que sea un gzip válido y que el volcado esté completo: mysqldump termina siempre con
# "-- Dump completed". (Un gzip de un volcado vacío igual pesa unos bytes, por eso no basta con -s.)
if ! gzip -t "$SQL" || ! gzip -dc "$SQL" | tail -n 5 | grep -q "Dump completed"; then
  log ERROR "El respaldo SQL está vacío, incompleto o corrupto"; rm -f "$SQL"; exit 2
fi
sha256sum "$SQL" > "$SQL.sha256"
log INFO "Base de datos respaldada: $(basename "$SQL") ($(du -h "$SQL" | cut -f1))"

if [ -d "$UPLOADS_DIR" ]; then
  FILES="$BACKUP_DIR/uploads_${FECHA}.tar.gz"
  tar -czf "$FILES" -C "$(dirname "$UPLOADS_DIR")" "$(basename "$UPLOADS_DIR")"
  log INFO "Archivos respaldados: $(basename "$FILES") ($(du -h "$FILES" | cut -f1))"
else
  log WARN "No existe $UPLOADS_DIR; se omite el respaldo de archivos"
fi

# Retención: borra respaldos más antiguos que RETENTION_DAYS
BORRADOS=$(find "$BACKUP_DIR" -type f \( -name '*.sql.gz*' -o -name 'uploads_*.tar.gz' \) -mtime +"$RETENTION_DAYS" -print -delete | wc -l)
log INFO "Retención ${RETENTION_DAYS} días: ${BORRADOS} archivos antiguos eliminados"
log INFO "Respaldo finalizado correctamente"
