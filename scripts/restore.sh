#!/usr/bin/env bash
# Restaura un respaldo: ./scripts/restore.sh backups/azure_nas_manager_YYYYMMDD_HHMMSS.sql.gz
set -euo pipefail
ARCHIVO="${1:?Uso: restore.sh <archivo.sql.gz>}"
DB_HOST="${DB_HOST:-localhost}"; DB_PORT="${DB_PORT:-3306}"
DB_USERNAME="${DB_USERNAME:-root}"; DB_NAME="${DB_NAME:-azure_nas_manager}"
export MYSQL_PWD="${DB_PASSWORD:-}"

[ -f "$ARCHIVO.sha256" ] && sha256sum -c "$ARCHIVO.sha256"
gzip -t "$ARCHIVO"
read -r -p "Se sobrescribirá la base ${DB_NAME}. ¿Continuar? (si/no) " R
[ "$R" = "si" ] || { echo "Cancelado"; exit 1; }
gunzip -c "$ARCHIVO" | mysql -h "$DB_HOST" -P "$DB_PORT" -u "$DB_USERNAME" "$DB_NAME"
echo "Restauración completada"
