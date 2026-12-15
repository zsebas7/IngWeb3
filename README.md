# GasLogix

Backend para gestionar la carga de camiones cisterna con GLP en una planta de despacho. El sistema recibe las órdenes de carga desde el sistema externo de gestión (SAP), registra los pesajes en balanza, recibe en tiempo real los datos del caudalímetro durante la carga y, al finalizar, calcula la conciliación entre lo que marcó la balanza y lo que registró el caudalímetro.

Trabajo práctico de la materia **Ingeniería Web 3**.

## Circuito de una orden

Cada orden pasa por cuatro estados. Cada cambio de estado queda registrado en `orden_estado_log`, con la fecha y el usuario que lo hizo.

| Paso | Qué ocurre | Estado resultante |
| --- | --- | --- |
| 1. Recepción | Llega la orden desde SAP con el camión, el chofer, el cliente, el producto, la fecha de carga prevista y el preset (kg a cargar). Las entidades se crean o se actualizan según su código externo. | 1 · Pendiente de pesaje inicial |
| 2. Pesaje inicial | La balanza registra la tara del camión vacío y el sistema genera una contraseña de activación de 5 dígitos. | 2 · Con pesaje inicial |
| 3.a Validación de contraseña | En el surtidor se ingresa la contraseña y el sistema devuelve el preset. | 2 |
| 3.b Datos de carga | El caudalímetro envía lecturas de masa acumulada, densidad, temperatura y caudal. Se descartan las lecturas inválidas y el resto se guarda con una frecuencia configurable. | 2 |
| 4. Cierre | Termina la carga y la orden ya no acepta lecturas. | 3 · Cerrada para carga |
| 5. Pesaje final | La balanza registra el peso del camión cargado y el sistema devuelve la conciliación. | 4 · Finalizada |

La **conciliación** compara el peso neto de balanza (pesaje final − tara) con la masa que registró el caudalímetro. También informa la diferencia entre ambos y los promedios de temperatura, densidad y caudal durante la carga.

## Stack tecnológico

| Área | Tecnología |
| --- | --- |
| Lenguaje | Java 21 |
| Framework | Spring Boot 4.1.1 (Spring Web MVC, Tomcat embebido) |
| Persistencia | Spring Data JPA (Hibernate) sobre MySQL 8.4 |
| Seguridad | Spring Security con autenticación JWT (`com.auth0:java-jwt`) y contraseñas con hash BCrypt |
| Documentación de la API | springdoc-openapi (Swagger UI) |
| Utilidades | Lombok, Apache Commons Lang |
| Build | Maven, empaquetado como JAR ejecutable |
| Entorno | Docker y Docker Compose |
| Pruebas de la API | Postman |

## Estructura del repositorio

```
├── backend/          Proyecto Maven (Spring Boot)
│   ├── db/           schema.sql (esquema de la base) y data.sql (roles y usuarios iniciales)
│   └── src/          Código fuente, en el paquete ar.com.gaslogix
├── infra/            docker-compose.yml y .env.example para levantar la base y el backend
├── postman/          Colección y entorno para probar la API
└── docs/             Decisiones de diseño (decisiones.md)
```

El backend está organizado en capas:

- **controllers:** endpoints REST.
- **business:** lógica de negocio y máquina de estados de la orden.
- **model:** entidades JPA, repositorios y deserializador del JSON de SAP.
- **auth / security:** login, JWT y control de acceso por rol.
- **websocket:** tiempo real con STOMP (configuración, seguridad de la conexión y publicación de órdenes).

## Cómo levantarlo

Se necesita Docker con el plugin `compose`. Java y Maven no hacen falta.

```bash
cd infra
cp .env.example .env
docker compose up -d --build
```

- Backend: http://localhost:8080
- Swagger UI: http://localhost:8080/swagger-ui.html
- MySQL: `localhost:3306`, base `gaslogix`

La primera vez, MySQL ejecuta `backend/db/schema.sql` y `backend/db/data.sql`. En [infra/README.md](infra/README.md) están los comandos para cambiar los puertos, recrear la base y correr el backend desde el IDE.

## Usuarios de prueba

| Usuario | Contraseña | Rol | Uso |
| --- | --- | --- | --- |
| `admin` | `Admin.2026` | `ROLE_ADMIN` | Acceso a todos los endpoints |
| `operador` | `Operador.2026` | `ROLE_OPERADOR` | Recepción, pesajes, validación de contraseña y cierre |
| `caudalimetro` | `Caudal.2026` | `ROLE_INTEGRATION` | Envío de datos de carga |

Son credenciales de desarrollo y se cambian en el despliegue.

## Endpoints

Todos, salvo el login, requieren el header `Authorization: Bearer <token>`.

| Método | Ruta | Descripción | Roles |
| --- | --- | --- | --- |
| POST | `/api/v1/login` | Inicia sesión y devuelve el token JWT (dura 8 horas) | Público |
| POST | `/api/v1/ordenes` | Recepción de la orden | OPERADOR, ADMIN |
| POST | `/api/v1/ordenes/{numeroOrden}/pesaje-inicial` | Registra la tara y genera la contraseña | OPERADOR, ADMIN |
| POST | `/api/v1/ordenes/{numeroOrden}/validar-password` | Valida la contraseña y devuelve el preset | OPERADOR, ADMIN |
| POST | `/api/v1/ordenes/{numeroOrden}/datos-carga` | Recibe una lectura del caudalímetro | INTEGRATION, ADMIN |
| POST | `/api/v1/ordenes/{numeroOrden}/cierre` | Cierra la orden para carga | OPERADOR, ADMIN |
| POST | `/api/v1/ordenes/{numeroOrden}/pesaje-final` | Registra el pesaje final y devuelve la conciliación | OPERADOR, ADMIN |
| GET | `/api/v1/ordenes/{numeroOrden}/conciliacion` | Consulta la conciliación de una orden finalizada | OPERADOR, ADMIN |
| GET | `/api/v1/alarmas` | Lista las alarmas de temperatura (filtros `estado` y `numeroOrden`, paginado) | OPERADOR, ADMIN |
| POST | `/api/v1/alarmas/{id}/aceptar` | Acepta una alarma pendiente, con una observación opcional | OPERADOR, ADMIN |

Los ejemplos de cada request y sus respuestas están en Swagger UI.

### Códigos de respuesta

| Código | Significado |
| --- | --- |
| 400 | Datos inválidos o lectura descartada |
| 401 | Sin token, token inválido o vencido, credenciales incorrectas o contraseña de activación incorrecta |
| 403 | El rol del usuario no tiene permiso |
| 404 | Orden o alarma inexistente |
| 409 | La orden no está en el estado requerido, hay un dato duplicado o la alarma ya fue aceptada |

Todas las respuestas de error usan el mismo formato JSON, con el código y un mensaje.

## Alarma de temperatura y mail

Si una lectura válida supera el umbral, se registra una alarma para la orden y se manda un mail a los destinatarios configurados con el número de orden, la fecha, la temperatura y los valores del momento. Mientras la alarma esté pendiente no se crea otra ni se manda otro mail; un OPERADOR o ADMIN la acepta desde `/api/v1/alarmas/{id}/aceptar`.

El mail se manda en otro hilo y después de guardar la lectura: si el SMTP falla o tarda, la lectura se guarda igual y responde enseguida (el error queda en el log).

Se configura con variables de entorno en `infra/.env` (ver `infra/.env.example`):

| Variable | Uso | Por defecto |
| --- | --- | --- |
| `ALARMA_TEMPERATURA_UMBRAL` | Temperatura (°C) por encima de la cual se dispara la alarma | `50` |
| `ALARMA_MAIL_DESTINATARIOS` | Mails que reciben la alarma, separados por comas. Vacío: no se manda mail | vacío |
| `MAIL_HOST` / `MAIL_PORT` | Servidor SMTP. Host vacío: no se manda mail | vacío / `587` |
| `MAIL_USERNAME` | Cuenta que envía (también es el remitente) | vacío |
| `MAIL_PASSWORD` | Contraseña SMTP (con Gmail, una contraseña de aplicación). **Solo en `.env`, nunca en el repo** | vacío |

## Tiempo real (WebSocket)

El monitoreo se actualiza en vivo con WebSocket y STOMP, en lugar de consultar la API cada cierto tiempo (polling): el backend avisa solo cuando algo cambia, sin pedidos vacíos y sin demora entre una lectura y la pantalla.

- **Conexión:** `ws://<host>/api/v1/ws`. El token va en el header `Authorization: Bearer <token>` del frame `CONNECT` (el navegador no puede mandarlo al abrir el WebSocket). Solo se conectan OPERADOR y ADMIN; los clientes no pueden publicar.
- **`/topic/ordenes`:** cada vez que una orden recibe una lectura válida o cambia de estado, se publica su fila del monitor (mismo JSON que `GET /api/v1/ordenes`). Se publica después de confirmar la transacción: un rollback no genera avisos.
- **`/topic/alarmas`:** cada alarma de temperatura que se crea (`PENDIENTE`) o se acepta (`ACEPTADA`, con usuario, fecha y observación), con el mismo JSON que `GET /api/v1/alarmas`. También después del commit.

## Pruebas con Postman

En `postman/` están la colección y el entorno local, y hay que importar los dos en Postman. La colección tiene un request por endpoint, en el orden del circuito.

- **Tokens automáticos:** antes de cada request, si falta algún token, venció o es de otro servidor, el script de la colección loguea a los tres usuarios de prueba y guarda sus tokens en el entorno: `{{token}}` (operador, el que usa la colección por defecto), `{{tokenCaudalimetro}}` y `{{tokenAdmin}}`. La carpeta **0 · Login** queda para mostrar el login.
- **Datos encadenados:** **1 Recepción** crea una orden nueva en cada envío y los demás requests de **1 · Orden**, **2 · Consultas** y **3 · Alarmas** usan esa orden; el pesaje inicial guarda la contraseña, cada lectura suma 500 kg y el pesaje final se calcula solo. Se mandan con Send sin editar nada. Para probar otros casos se cambian el body, la URL o el token de la pestaña Auth.

La carpeta **4 · Demo** corre el circuito completo de una orden nueva con una carga simulada de 60 lecturas (1 minuto) (`postman/simulacion-carga.json`): la preparación de la orden con **Run** desde la app y la carga con Newman, o todo con Newman en un solo comando. El paso a paso está en [docs/demo.md](docs/demo.md).

## Integrantes

- Beas, Valentina
- Bubica, Mirko
- Caparroz, Sebastián
- Ruiz Notari, Leonel
