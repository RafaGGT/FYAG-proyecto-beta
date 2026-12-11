# FYAG Obras

[![Java](https://img.shields.io/badge/Java-17-ED8B00?logo=openjdk&logoColor=white)](https://www.oracle.com/java/) [![Spring Boot](https://img.shields.io/badge/Spring_Boot-4.1.1-6DB33F?logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot) [![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-4169E1?logo=postgresql&logoColor=white)](https://www.postgresql.org/) [![MongoDB](https://img.shields.io/badge/MongoDB-7-47A248?logo=mongodb&logoColor=white)](https://www.mongodb.com/) [![License](https://img.shields.io/badge/license-MIT-blue)](LICENSE)

API REST para la gestión de obras y servicios. El sistema reúne clientes, presupuestos, aprobación, ejecución y seguimiento de obras, costos reales, facturación, notificaciones, usuarios y auditoría.

## Funcionalidades

- Autenticación stateless con JWT y renovación de tokens.
- Gestión de usuarios, cuentas, roles y técnicos.
- Administración de clientes y tipos de servicio.
- Creación, modificación, aprobación, rechazo y seguimiento de presupuestos; generación de PDF.
- Gestión de obras, asignación de técnicos y transiciones de estado.
- Registro de incidencias y costos reales, con cálculo de rentabilidad.
- Emisión de facturas, registro y anulación de pagos, y consulta de saldos pendientes.
- Dashboard, reportes de obras y cobranzas.
- Notificaciones para usuarios y registro de auditoría.
- Control de intentos de inicio de sesión y limitación de solicitudes al endpoint de login.
- Validaciones de negocio, permisos por rol y migraciones de base de datos versionadas.

## Tecnologías

- Java 17 y Spring Boot 4.1.1
- Spring Web MVC, Spring Security, Spring Data JPA y Bean Validation
- PostgreSQL 16 para los datos de negocio
- MongoDB 7 para auditoría
- Flyway para migraciones SQL
- Maven Wrapper para compilar y ejecutar pruebas
- JWT (Auth0 java-jwt), Bucket4j, OpenPDF y Apache POI
- Docker y Docker Compose para levantar la aplicación y sus bases de datos

## Requisitos

Para levantar el stack completo:

- Docker Engine y Docker Compose

Para compilar o ejecutar desde Java:

- JDK 17
- Maven (o utilizar el wrapper incluido: `./mvnw`)
- PostgreSQL y MongoDB accesibles desde la aplicación

## Inicio rápido con Docker Compose

1. Clona el repositorio y entra al directorio:

   ```bash
   git clone https://github.com/RafaGGT/FYAG-proyecto-beta.git
   cd FYAG-proyecto-beta
   ```

2. Crea el archivo local de variables de entorno y reemplaza los valores de ejemplo por valores adecuados para tu entorno:

   ```bash
   cp env.example .env
   ```

   Define un `JWT_SECRET` aleatorio y de alta entropía (mínimo 32 caracteres), además de una contraseña segura para PostgreSQL. Por ejemplo, puedes generar un secreto con `openssl rand -base64 48`. No reutilices los valores de ejemplo en producción.

3. Construye y levanta los servicios:

   ```bash
   docker compose up --build
   ```

La API queda disponible en `http://localhost:8082`. Docker Compose inicia PostgreSQL en `localhost:5432` y MongoDB en `localhost:27017`; los datos de PostgreSQL persisten en un volumen Docker. Para detener los servicios, pulsa `Ctrl+C` y ejecuta `docker compose down`. Esto conserva el volumen de datos; `docker compose down -v` lo elimina.

## Configuración

Docker Compose carga automáticamente las variables del archivo `.env`. La aplicación también puede configurarse mediante variables de entorno del proceso:

| Variable | Uso | Valor local predeterminado |
| --- | --- | --- |
| `DB_HOST` | Host de PostgreSQL | `localhost` (Compose: `db`) |
| `DB_PORT` | Puerto de PostgreSQL | `5432` |
| `DB_NAME` | Nombre de la base de datos | `fyag_obras` |
| `DB_USER` | Usuario de PostgreSQL | `fyag` |
| `DB_PASSWORD` | Contraseña de PostgreSQL | Configúrala localmente; no uses valores de ejemplo en producción |
| `JWT_SECRET` | Clave para firmar y validar JWT | Debe configurarse con un secreto seguro; Compose exige esta variable |
| `MONGODB_URI` | URI de MongoDB para auditoría | `mongodb://localhost:27017/fyag_auditoria` (Compose usa `mongo`) |
| `SERVER_PORT` | Puerto HTTP de la API | `8082` |
| `LOGIN_MAX_INTENTOS` | Intentos fallidos antes del bloqueo | `5` |
| `LOGIN_BLOQUEO_MINUTOS` | Duración del bloqueo por intentos fallidos | `15` |
| `UMBRAL_APROBACION` | Umbral de aprobación de presupuestos, en CLP | `5000000` |

`FRONTEND_URL` aparece en `env.example` para el origen del frontend. La lista CORS está configurada en `SecurityConfigurations`; antes de desplegar, revisa y configura allí el origen público permitido para tu entorno.

> No publiques `.env`, credenciales, tokens ni claves privadas. El archivo `.gitignore` excluye `.env`; conserva esa protección y rota cualquier secreto que se haya expuesto.

## Ejecución y desarrollo local

Con PostgreSQL y MongoDB ya disponibles, define las variables de entorno necesarias para la aplicación y ejecuta:

```bash
./mvnw spring-boot:run
```

La aplicación aplica automáticamente las migraciones de Flyway al iniciar. Para compilar y ejecutar las pruebas:

```bash
./mvnw test
```

Para generar el artefacto de producción:

```bash
./mvnw clean package
```

El JAR se genera en `target/`. El `Dockerfile` construye la aplicación en una etapa Maven y la ejecuta en una imagen JRE 17 como usuario sin privilegios.

## API

La API escucha en el puerto `8082`. El inicio de sesión y la renovación de tokens son públicos; el resto de rutas requieren un token `Bearer`, salvo las solicitudes CORS `OPTIONS`.

| Área | Rutas principales | Operaciones |
| --- | --- | --- |
| Autenticación | `/login`, `/login/actualizar-token` | Iniciar sesión y renovar access/refresh tokens. |
| Usuarios | `/usuarios` | Administración de cuentas, perfil, técnicos y contraseñas. |
| Clientes | `/clientes` | Crear, listar, consultar y modificar clientes. |
| Presupuestos | `/presupuestos` | Crear, consultar, modificar, aprobar, rechazar y descargar PDF. |
| Seguimiento | `/presupuestos/{id}/seguimiento` | Consultar el paso actual del presupuesto y quién debe actuar. |
| Tipos de servicio | `/tipos-servicio` | Consultar y administrar tipos de servicio. |
| Obras | `/obras` | Crear, consultar, actualizar estado y asignar técnico. |
| Seguimiento de obra | `/obras/{id}/seguimiento` | Consultar el avance de una obra. |
| Costos | `/obras/{obraId}/costos`, `/obras/{obraId}/rentabilidad` | Registrar y consultar costos; consultar rentabilidad según permisos. |
| Incidencias | `/obras/{obraId}/incidencias` | Registrar y consultar incidencias de una obra. |
| Facturas | `/facturas` | Emitir facturas, consultar cobros, registrar/anular pagos. |
| Dashboard | `/dashboard` | Consultar indicadores según permisos. |
| Reportes | `/reportes/obras`, `/reportes/cobranzas` | Consultar reportes de obras y cobranzas. |
| Notificaciones | `/notificaciones` | Consultar notificaciones y marcarlas como leídas. |
| Auditoría | `/auditoria` | Consultar registros de auditoría según permisos. |

La autorización se valida en el backend por endpoint. Los roles definidos son `ADMIN`, `GERENCIA`, `FINANZAS`, `SUPERVISOR` y `TECNICO`; las acciones permitidas varían según la operación. Para conocer el contrato exacto de una ruta, revisa el controlador correspondiente en `src/main/java/com/inacap/fyagobras/controller/`.

## Estructura del código

```text
src/
├── main/
│   ├── java/com/inacap/fyagobras/
│   │   ├── controller/       # Controladores REST
│   │   ├── domain/           # Entidades, servicios, DTOs y repositorios por dominio
│   │   └── infra/            # Seguridad, JWT y manejo de excepciones
│   └── resources/
│       ├── db/migration/     # Migraciones Flyway y datos de prueba
│       └── application.properties
└── test/java/                # Pruebas automatizadas
```

Los dominios principales incluyen usuarios, clientes, presupuestos, obras, costos, facturas, notificaciones, incidencias, auditoría, reportes y dashboard.

## Base de datos y migraciones

Flyway administra el esquema relacional mediante scripts en `src/main/resources/db/migration/`. Las migraciones se ejecutan automáticamente al iniciar la aplicación. PostgreSQL contiene los datos de negocio y MongoDB se utiliza para eventos de auditoría.

La migración `V8__datos_prueba.sql` agrega información de muestra para desarrollo. Revisa las migraciones y elimina o adapta cualquier dato de prueba antes de usar el sistema con información real. Realiza respaldos antes de aplicar cambios de esquema en ambientes persistentes.

## Seguridad y despliegue

- Protege la API con JWT y roles comprobados en el servidor.
- Configura un `JWT_SECRET` único, aleatorio y distinto por ambiente; no dependas de valores de desarrollo.
- Cambia las credenciales de base de datos y restringe el acceso de red a PostgreSQL y MongoDB.
- Revisa la configuración CORS para permitir únicamente los orígenes frontend esperados.
- Usa HTTPS en producción y guarda secretos en el gestor de secretos de tu plataforma.
- El login tiene límites de intentos y bloqueo configurables mediante `LOGIN_MAX_INTENTOS` y `LOGIN_BLOQUEO_MINUTOS`.
- Evalúa las migraciones y los datos de ejemplo antes del despliegue productivo.

## Contribuir

1. Crea una rama para tu cambio.
2. Mantén la organización por dominios y agrega pruebas para la lógica nueva.
3. Ejecuta `./mvnw test` y `./mvnw clean package`.
4. Abre un pull request describiendo los cambios y cómo verificarlos.

## Licencia

Este proyecto se distribuye bajo la licencia [MIT](LICENSE).

## Proyecto

Desarrollado como proyecto integrado para INACAP. Repositorio: [RafaGGT/FYAG-proyecto-beta](https://github.com/RafaGGT/FYAG-proyecto-beta).
