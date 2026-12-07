#!/usr/bin/env bash
# Elimina logs comprimidos con más de N días y respaldos temporales.
DIAS="${DIAS:-30}"
LOG_DIR="${LOG_DIR:-./logs}"
N=$(find "$LOG_DIR" -type f -name '*.gz' -mtime +"$DIAS" -print -delete | wc -l)
echo "fecha=$(date -Iseconds) tarea=limpiar-logs nivel=INFO | ${N} archivos eliminados (>${DIAS} días)" >> "$LOG_DIR/mantenimiento.log"
