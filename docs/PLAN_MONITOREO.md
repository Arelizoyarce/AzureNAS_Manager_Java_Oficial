# Plan de monitoreo – AzureNAS Manager

**Curso:** Integrador I: Sistemas Software · **Grupo 2**
**Aplicación:** AzureNAS Manager (Java 17, Spring Boot, MySQL, Docker + Tomcat en Render)

## 1. Objetivo
Saber en todo momento si la aplicación está disponible, qué tan rápido responde y qué
errores o intentos sospechosos ocurren, para actuar antes de que los usuarios lo noten.

## 2. Qué se monitorea y con qué herramienta

| Capa | Herramienta | Qué entrega |
|---|---|---|
| Logs de la aplicación | Logback (`logback-spring.xml`) | Archivos rotativos `azurenas.log` y `azurenas-errores.log`, y salida por consola (visible en los logs de Render) |
| Salud del sistema | Spring Boot Actuator (`/actuator/health`) | Estado de la app, la base de datos y el disco |
| Rendimiento | Micrometer + Prometheus (`/actuator/prometheus`) | Latencia, peticiones por segundo, memoria de la JVM, conexiones a MySQL |
| Visualización | Grafana (dashboards 4701 y 11378) | Paneles en tiempo real |
| Disponibilidad externa | Workflow de GitHub Actions cada 30 min (y opcionalmente UptimeRobot) | Alerta si Render no responde |

## 3. Logs estructurados
Cada línea sigue el formato `clave=valor`:

```
fecha=2026-12-07T10:15:02.114-05:00 nivel=INFO hilo=http-nio-8080-exec-3 logger=http.access requestId=a1b2c3d4 usuario=qa-admin@azurenas.test | metodo=GET ruta=/dashboard estado=200 duracion_ms=48 ip=10.0.0.5
```

Niveles usados:
- **ERROR**: respuestas 5xx y fallos que requieren atención inmediata.
- **WARN**: respuestas 4xx, intentos de inicio de sesión fallidos (`security.auth`).
- **INFO**: peticiones normales e inicios de sesión correctos.
- **DEBUG**: detalle para desarrollo (se activa con `LOG_LEVEL=DEBUG`).

Cada petición lleva un `requestId` (también se devuelve en la cabecera `X-Request-Id`) para
seguir un mismo caso de principio a fin. Nunca se registran contraseñas ni contenido de archivos.

El registro de peticiones (`RequestLogFilter`) se ejecuta **antes** de Spring Security, así que
también quedan en el log las peticiones que la seguridad rechaza (redirección al login, 403 por
falta de token CSRF). La IP se toma de `X-Forwarded-For`, porque Render atiende detrás de un proxy.
Los sondeos de `/actuator/**` no se registran para no llenar el log (Prometheus consulta cada 15 s).

## 4. Métricas clave y umbrales

| Métrica | Fuente | Umbral de alerta |
|---|---|---|
| Disponibilidad | `up` / `/actuator/health` | Caída por más de 1 minuto |
| Errores 5xx | `http_server_requests_seconds_count{status=~"5.."}` | > 0.1 por segundo durante 5 min |
| Latencia p95 | `http_server_requests_seconds_bucket` | > 2 s durante 5 min (RNF: búsquedas < 5 s) |
| Memoria heap JVM | `jvm_memory_used_bytes` | > 85 % durante 5 min |
| Pool de conexiones MySQL | `hikaricp_connections_active` | > 80 % durante 3 min |
| Inicios de sesión fallidos | log `security.auth` (`evento=LOGIN_FALLIDO ... ip=`) | Más de 10 en 5 min desde una misma IP; se revisa con `grep` en los logs (no tiene regla automática en Prometheus) |
| Espacio en disco | `diskspace` en `/actuator/health` | Estado `DOWN` (por defecto, menos de 10 MB libres) |

Las reglas están en `monitoring/alertas.yml`.

## 5. Cómo levantar el monitoreo
La aplicación ya incluye Actuator, Micrometer y el logging estructurado (`pom.xml`,
`application.properties`, `logback-spring.xml`). Solo falta:
1. En Render definir `MONITOR_USER` (por defecto `monitor`) y `MONITOR_PASSWORD`. Sin la clave,
   `/actuator/prometheus` queda bloqueado; `/actuator/health` es público.
2. Poner esa misma clave en `monitoring/prometheus.yml` (`password`) **solo en tu copia local**;
   en el repositorio queda el marcador `CAMBIAR_POR_MONITOR_PASSWORD`. Para apuntar a Render,
   cambiar `scheme: https` y el target a `azurenas-manager.onrender.com:443`.
3. Ejecutar `docker compose -f monitoring/docker-compose.monitoring.yml up -d`.
4. Abrir Grafana en `http://localhost:3000`, importar los dashboards 4701 y 11378.

La seguridad de Actuator (`ActuatorSecurityConfig`) y los logs están cubiertos por pruebas
automáticas (`MonitoreoIT`) que se ejecutan en el pipeline.

## 6. Responsables y respuesta ante incidentes
- Revisión diaria de `azurenas-errores.log` y del panel de Grafana: integrante de turno.
- Si la app cae: revisar logs en Render, reiniciar el servicio y registrar la causa.
- Si hay muchos 401/403 desde una IP: bloquearla y revisar los logs de `security.auth`.

## 7. Evidencias para el informe
Capturas de: `/actuator/health`, un fragmento de `azurenas.log`, el dashboard de Grafana con
tráfico generado desde JMeter, y una alerta disparada en Prometheus.
