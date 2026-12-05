# Pruebas, CI/CD y despliegue — AzureNAS Manager

Este documento explica cómo está cubierta la aplicación en cada nivel de la pirámide de pruebas
y cómo ejecutar cada nivel en local, en GitHub Actions y contra la app publicada.

| Nivel (pirámide) | Herramienta | Dónde está | Qué valida |
|---|---|---|---|
| Unitarias | JUnit 5 + Mockito | `src/test/java/.../unit/` | Lógica de controllers y servicios aislada (permisos de grupo, creación de usuarios, hash de auditoría, carga de usuarios para el login) |
| Integración | Spring Boot Test + MockMvc + H2 | `src/test/java/.../integracion/` | Capas juntas: seguridad por roles, login real con BCrypt, controllers, JPA y disco |
| Sistema / API | Postman + Newman | `tests/postman/` | La app desplegada, servicio por servicio, como caja negra |
| Rendimiento | JMeter | `tests/jmeter/` | Tiempos de respuesta (< 2 s) y errores bajo carga, por servicio |
| Seguridad | OWASP ZAP + colección Postman de seguridad | `tests/postman/AzureNAS-Seguridad...` y pipeline | Vulnerabilidades OWASP Top 10 |

## 1. Requisitos

- JDK 17 (Maven viene incluido con `./mvnw`)
- MySQL/MariaDB (XAMPP) **o** Docker
- Postman (y opcionalmente Newman: `npm i -g newman`)
- Apache JMeter 5.6
- OWASP ZAP 2.17

### Usuarios de prueba

Después de importar `azure_nas_manager.sql`, ejecuta `tests/data/seed-qa.sql`. Crea:

| Usuario | Contraseña | Rol |
|---|---|---|
| `qa-admin@azurenas.test` | `Admin#2026` | ADMINISTRADOR |
| `qa-usuario@azurenas.test` | `Usuario#2026` | USUARIO (creador del grupo "QA Postman", id 100) |

## 2. Pruebas unitarias e integración

No necesitan MySQL: usan una base H2 en memoria (`src/test/resources/application.properties`).

```bash
./mvnw test      # solo unitarias (*Test.java)
./mvnw verify    # unitarias + integración (*IT.java) + reporte de cobertura
```

- Reportes: `target/surefire-reports/` (unitarias) y `target/failsafe-reports/` (integración)
- Cobertura: abre `target/site/jacoco/index.html`

## 3. Levantar la aplicación

**Opción A, XAMPP:** importa `azure_nas_manager.sql` y `tests/data/seed-qa.sql` en phpMyAdmin y luego ejecuta `./mvnw spring-boot:run`.

**Opción B, Docker** (levanta MySQL con los datos y los usuarios QA):

```bash
docker compose up --build
```

En los dos casos la app queda en http://localhost:8080.

## 4. Postman (pruebas de sistema por servicio)

1. En Postman: **Import**, y selecciona los 4 archivos de `tests/postman/`.
2. Elige el entorno **AzureNAS - Local** (o **AzureNAS - Render** para la app publicada).
3. Abre la colección **Pruebas funcionales por servicio**, luego **Run**, y ejecútala **en orden**.
   - Si Postman no encuentra el archivo a subir, selecciónalo en `tests/postman/fixtures/prueba-postman.txt`
     (o en *Settings*, configura *Working directory* con la carpeta del repo).

Carpetas: Autenticación, Dashboard, Transferencias, Explorador, Búsqueda, Grupos, Administración
y Control de acceso (casos negativos con 403).

Por consola (desde la raíz del repo):

```bash
newman run tests/postman/AzureNAS-Funcional.postman_collection.json -e tests/postman/AzureNAS-Local.postman_environment.json
```

**Colección de seguridad.** Cada prueba describe el comportamiento seguro esperado, así que
**falla mientras la vulnerabilidad exista**. Sirve como evidencia del hallazgo (antes) y de la corrección (después):

| ID | Hallazgo | OWASP |
|---|---|---|
| SEG-01 | Path traversal en `/descargar-archivo` (`nombre=../../pom.xml`) | A01 |
| SEG-02/03 | IDOR: subir y descargar archivos de grupos de los que no eres miembro | A01 |
| SEG-04 | Descargar un archivo inexistente crea un archivo en el servidor | A04 |
| SEG-05 | CSRF deshabilitado | A01 |
| SEG-06 | Falta la cabecera Content-Security-Policy | A05 |
| SEG-07 | Inyección SQL en el login (se espera que **pase**: JPA usa consultas parametrizadas) | A03 |
| SEG-08 | XSS reflejado en la búsqueda (se espera que **pase**: Thymeleaf escapa) | A03 |

## 5. JMeter (rendimiento por servicio)

Un plan por servicio y uno que ejecuta todos a la vez:

| Archivo | Servicio |
|---|---|
| `00-carga-completa.jmx` | Todos los servicios en paralelo |
| `01-autenticacion.jmx` | Login / logout |
| `02-dashboard.jmx` | Dashboard |
| `03-explorador-busqueda.jmx` | Explorador y búsqueda |
| `04-transferencias.jmx` | Subir y descargar archivos |
| `05-administracion.jmx` | Panel admin, auditoría, exportación a Excel |

Cada petición valida el código HTTP y el contenido, y que responda en menos de 2000 ms.

**Interfaz gráfica:** abre el `.jmx`, ejecuta y revisa *Summary Report* y *Aggregate Report*.

**Consola** (recomendado para carga real):

```bash
# Local
jmeter -n -t tests/jmeter/00-carga-completa.jmx -Jusers=50 -Jrampup=20 -Jloops=10 -l resultados.jtl -e -o reporte-jmeter

# App publicada en Render
jmeter -n -t tests/jmeter/02-dashboard.jmx -Jprotocol=https -Jhost=azurenas-manager.onrender.com -Jport=443 -Jusers=20 -l resultados.jtl -e -o reporte-jmeter
```

Parámetros disponibles: `protocol`, `host`, `port`, `users`, `rampup`, `loops`, `maxMs`,
`userEmail`, `userPassword`, `adminEmail`, `adminPassword`.

## 6. CI/CD (GitHub Actions)

`.github/workflows/ci-cd.yml` se ejecuta en cada push a `main` o a `feature/**` y en cada pull request:

1. **Unitarias e integración:** `./mvnw verify`, con resumen de cobertura JaCoCo.
2. **Sistema, rendimiento y seguridad:** levanta MySQL y la app y luego ejecuta:
   - Postman funcional con Newman (si falla, el pipeline falla)
   - Postman de seguridad (documenta hallazgos, no bloquea)
   - JMeter en modo humo (5 usuarios); falla si más del 5% de las peticiones tienen error
   - OWASP ZAP baseline (escaneo pasivo)
3. **Despliegue:** solo en `main` y solo si todo lo anterior pasó; llama al deploy hook de Render.

Los reportes (JUnit, cobertura, Newman HTML, JMeter HTML y ZAP) quedan como **Artifacts** en cada ejecución.

## 7. Despliegue en Render

> Vercel no ejecuta aplicaciones Java/Spring Boot. Por eso se usa Render con Docker, que también despliega desde GitHub.

1. **Base de datos MySQL** (Render no ofrece MySQL). Por ejemplo, [Aiven for MySQL](https://aiven.io/mysql) en plan gratuito:
   - Crea el servicio, entra en *Advanced configuration* y desactiva `mysql.sql_require_primary_key`
     (el script crea las tablas antes de agregar las llaves primarias).
   - Importa `azure_nas_manager.sql` y `tests/data/seed-qa.sql` en la base `defaultdb` (con MySQL Workbench o `mysql`).
2. **Web service:** en Render, ve a **New**, luego **Blueprint**, y elige este repositorio (usa `render.yaml`). Configura:
   - `DB_URL` = `jdbc:mysql://HOST:PUERTO/defaultdb?sslMode=REQUIRED&serverTimezone=UTC`
   - `DB_USERNAME` / `DB_PASSWORD` = los de Aiven
3. **CD:** en Render, entra en *Settings*, copia el **Deploy Hook** y guárdalo en GitHub
   (*Settings* > *Secrets and variables* > *Actions*) como `RENDER_DEPLOY_HOOK_URL`.
4. Actualiza `baseUrl` en `tests/postman/AzureNAS-Render.postman_environment.json` con la URL que te dé Render.

El plan gratuito de Render apaga la app tras unos minutos sin uso. La primera petición puede tardar entre 30 y 60 s:
abre la URL en el navegador antes de lanzar JMeter.

## 8. OWASP ZAP (pruebas de seguridad)

**Escaneo automatizado (como en clase):** abre ZAP, ve a *Escaneo Automatizado*, pon como URL a atacar
`http://localhost:8080` o la URL de Render y presiona **Atacar**.

**Escaneo autenticado** (para llegar a dashboard, explorador, etc.):

1. Navega la app a través del proxy de ZAP (botón *Explorador manual* con Firefox o Chrome) e inicia sesión con `qa-usuario@azurenas.test`.
2. En *Sitios*, haz clic derecho en el sitio, luego *Incluir en contexto* y *Nuevo contexto*.
3. En el contexto, entra en *Authentication*, elige *Form-based*, con URL de login `/login` y parámetros `username` y `password`.
   Como indicador de sesión cerrada usa el texto `Bienvenido`.
4. Agrega el usuario QA en *Users* y ejecuta *Spider* y *Active Scan* como ese usuario.
5. Exporta el reporte en *Informe*, luego *Generar informe* (HTML).

Escanea solo aplicaciones propias o con autorización.
