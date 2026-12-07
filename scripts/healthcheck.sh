#!/usr/bin/env bash
# Verifica que la app responda. Sale con 1 si está caída (sirve para cron o alertas).
# Render (plan gratuito) duerme la app tras 15 min sin tráfico y tarda ~1-2 min en despertar,
# por eso se reintenta antes de dar la app por caída.
# Variables: APP_URL, REINTENTOS (3), ESPERA (45 s entre intentos), TIMEOUT (40 s por intento)
URL="${APP_URL:-http://localhost:8080}/actuator/health"
LOG_FILE="${LOG_FILE:-./logs/mantenimiento.log}"
REINTENTOS="${REINTENTOS:-3}"; ESPERA="${ESPERA:-45}"; TIMEOUT="${TIMEOUT:-40}"
mkdir -p "$(dirname "$LOG_FILE")"

for i in $(seq 1 "$REINTENTOS"); do
  CODE=$(curl -s -o /dev/null -w '%{http_code}' --max-time "$TIMEOUT" "$URL" || true)
  [ -z "$CODE" ] && CODE=000
  if [ "$CODE" = "200" ]; then
    echo "fecha=$(date -Iseconds) tarea=healthcheck nivel=INFO | $URL respondió 200 (intento $i)" >> "$LOG_FILE"
    exit 0
  fi
  echo "fecha=$(date -Iseconds) tarea=healthcheck nivel=WARN | $URL respondió $CODE (intento $i de $REINTENTOS)" | tee -a "$LOG_FILE"
  [ "$i" -lt "$REINTENTOS" ] && sleep "$ESPERA"
done
echo "fecha=$(date -Iseconds) tarea=healthcheck nivel=ERROR | $URL no respondió tras $REINTENTOS intentos" | tee -a "$LOG_FILE"
exit 1
