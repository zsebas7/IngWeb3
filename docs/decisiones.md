# Decisiones de diseño – GasLogix

Registro de las decisiones tomadas antes de implementar. Si alguna cambia, actualizar este archivo.

## Proyecto

| Tema | Decisión |
| --- | --- |
| Ubicación | Proyecto Maven en `backend/` |
| Paquete base | `ar.com.gaslogix` |
| Stack | Java 21, Spring Boot 4.1.1, Maven, Spring Data JPA (Hibernate), MySQL 8, Lombok, springdoc-openapi (Swagger), Spring Security + JWT (`com.auth0:java-jwt`) |
| Empaquetado | JAR ejecutable (`java -jar`, Tomcat embebido) |
| Esquema | `backend/db/schema.sql` es la fuente de verdad. drawSQL se actualiza a partir de él |
| Datos iniciales | `backend/db/data.sql` (roles y usuarios de prueba) |
| `ddl-auto` | `validate`: Hibernate no crea ni modifica tablas, solo verifica que las entidades coincidan con el esquema |
| Tipos | Columnas `DECIMAL` → `BigDecimal`; `estado TINYINT` → `int` con `columnDefinition = "TINYINT"` |
| Frecuencia de almacenamiento del detalle | Propiedad `carga.detalle.frecuencia-segundos` en `application.properties`. No se guarda en BD; cambiarla requiere reiniciar |

## Estructura de paquetes

```
ar.com.gaslogix
├── GaslogixApplication
├── auth/                 Usuario, Rol, UsuarioRepository, UsuarioBusiness, JwtService, DTOs de login,
│   ├── custom/           CustomAuthenticationManager
│   └── filters/          JWTAuthorizationFilter
├── security/             SecurityConfiguration, JsonSecurityErrorHandler (401/403)
├── config/               OpenApiConfig, AsyncConfig (@EnableAsync y pool del mail)
├── mail/                 MailAlarmas (mail de alarma de temperatura)
├── controllers/          Constants, BaseRestController, AuthRestController,
│                         OrdenRestController   (1 recepción, 2 pesaje inicial, 3.a contraseña, 4 cierre,
│                                                5 pesaje final y conciliación)
│                         CargaRestController   (3.b datos de carga)
│                         AlarmaRestController  (alarmas de temperatura: listado y aceptación)
├── business/             Interfaces IXxxBusiness + implementaciones (lógica y máquina de estados)
│   ├── event/            Eventos de negocio (AlarmaCreadaEvent)
│   └── exception/        BusinessException, NotFoundException, FoundException, ...
├── model/                Entidades JPA
│   ├── deserializer/     OrdenJsonDeserializer (JSON de SAP)
│   ├── dto/              Requests y responses de la API (objetos no persistidos)
│   └── persistence/      Repositorios Spring Data
└── util/                 StandartResponse, JsonUtiles
```

Se toma como referencia https://github.com/magm3333/iw3_2026 (capas, excepciones con `@Builder`, `StandartResponse`, `Constants`, deserializador con `JsonUtiles`). No se usa la herencia de entidades por cliente (`ProductCli1 extends Product`) porque cada tabla ya tiene `codigo_externo`.

## Flujo de trabajo con Git

- `main`: versión estable. Solo se actualiza desde `develop`.
- `develop`: rama de integración, creada desde `main`.
- Una rama por ticket, creada desde `develop`, con el nombre `ticket-NN-descripcion` (por ejemplo, `ticket-01-base-comun`).
- Al terminar un ticket se abre un Pull Request de la rama del ticket hacia `develop`.

## Tickets

- Los tickets del segundo parcial están en `.scratch/segundo-parcial/issues/`, uno por archivo.
- Se generaron con la skill `to-tickets`, que no se versiona.
  
  | Integrante | Tickets |
  | --- | --- |
  | Leonel Ruiz Notari | 01, 02 |
  | Valentina Beas | 07, 09 |
  | Mirko Bubica | 03, 05, 06 |
  | Sebastián Caparroz | 04, 08, 10 |

## Manejo de errores

- Cada controller captura las excepciones de negocio con `try/catch` y arma la respuesta con `StandartResponse`. No se usa un handler global (`@RestControllerAdvice`).
- Excepciones (en inglés), cada una con un único `@Builder (message, ex)`:

  | Excepción | Código HTTP | Uso |
  | --- | --- | --- |
  | `BusinessException` | 500 | Error inesperado de lógica o de acceso a la BD |
  | `NotFoundException` | 404 | Entidad inexistente |
  | `FoundException` | 409 | Entidad duplicada |
  | `InvalidStateException` | 409 | La orden no está en el estado requerido |
  | `BadRequestException` | 400 | Datos inválidos o incompletos |
  | `BadPasswordException` | 401 | Contraseña de activación incorrecta |

## Estados de la orden

Constantes `int` en `Constants.java`: `ESTADO_PENDIENTE_PESAJE_INICIAL = 1`, `ESTADO_CON_PESAJE_INICIAL = 2`, `ESTADO_CERRADA_PARA_CARGA = 3`, `ESTADO_FINALIZADA = 4`.
Cada transición se registra en `orden_estado_log`, en la misma transacción.

## Seguridad

- Login con JWT.
- Tablas `usuario`, `rol` y `usuario_rol` (N:M). Los flags de cuenta (`enabled`, `account_non_expired`, ...) mantienen los nombres de `UserDetails` de Spring Security.
- Roles: `ROLE_ADMIN`, `ROLE_OPERADOR` y `ROLE_INTEGRATION` (sistemas externos que se conectan por API; hoy, solo el caudalímetro).
- Usuarios precargados: `admin` (ADMIN), `operador` (OPERADOR) y `caudalimetro` (solo INTEGRATION, usuario técnico del sistema de carga).
- Todas las acciones las realiza un **operador logueado**: recepción de la orden de SAP, pesajes, validación de contraseña (3.a) y cierre. Su id queda en `orden_estado_log.id_usuario`. Estos endpoints usan `@PreAuthorize("hasRole('OPERADOR') or hasRole('ADMIN')")`, así que el caudalímetro recibe **403**.
- El caudalímetro solo usa el endpoint de lecturas (3.b), protegido con `@PreAuthorize("hasRole('INTEGRATION') or hasRole('ADMIN')")`: un operador que intente mandar lecturas recibe **403**. Como las lecturas no cambian el estado, no aparece en el log.

### Login y token (ticket 02)

- `POST /api/v1/login` (público) recibe JSON `{"username", "password"}`. Solo se inicia sesión con username, no con email.
- Respuesta exitosa: `{"token", "username", "roles"}`. Credenciales faltantes → **400**; incorrectas, usuario inexistente o cuenta deshabilitada/bloqueada/vencida → **401**.
- Para no revelar qué usuarios existen, "usuario inexistente" y "contraseña incorrecta" devuelven el mismo mensaje. El estado de la cuenta se informa solo si la contraseña es correcta.
- El token (HMAC-SHA256) lleva el username (`sub`), el `id`, los `roles` y vence a las **8 horas** (`jwt.expiracion-horas`).
- La clave de firma se lee de la variable de entorno `JWT_SECRET`, con un valor de desarrollo por defecto en `application.properties`. Con Docker es obligatoria en `infra/.env`: **quien tenga un `.env` anterior debe copiar la línea `JWT_SECRET` de `.env.example`**.
- Cada request trae `Authorization: Bearer <token>`. El filtro JWT valida el token y recarga el usuario de la BD, así un usuario deshabilitado pierde el acceso en el siguiente request.
- Los 401 y 403 de Spring Security también responden con `StandartResponse`. El 401 indica el motivo (falta el token, token inválido, token vencido).
- Rutas públicas: el login, Swagger (`/swagger-ui.html`, `/v3/api-docs/**`) y `/error`. Todo lo demás requiere token.
- Los endpoints se restringen por rol con `@PreAuthorize("hasRole('OPERADOR')")` (Spring agrega el prefijo `ROLE_`).
- Los controllers heredan de `BaseRestController` y obtienen el usuario logueado con `getUserLogged()`.
- El endpoint temporal `/api/v1/prueba-auth` se eliminó en el ticket 10: los roles se prueban con los endpoints reales (carpeta "3 · Roles" de la colección de Postman).

## 1. Recepción de la orden

- El JSON se parsea con un `StdDeserializer` + `JsonUtiles`, como el endpoint `/b2b` del repo de referencia.
- Sincronización de entidades: se busca primero por código externo y, si no viene, por un identificador alternativo:

  | Entidad | Identificador alternativo |
  | --- | --- |
  | Camión | patente |
  | Chofer | documento (único) |
  | Cliente | ninguno: el código externo es obligatorio (la razón social no es única) |
  | Producto | ninguno: el código externo es obligatorio (el nombre no es único) |

  Si faltan el código externo y el identificador alternativo → **400**.
- Si la patente recibida pertenece a otro camión → **409** (venga o no el código externo). Lo mismo con el documento del chofer.
- **Camión con código externo o patente:** `camion.patente` admite NULL (igual que el código externo), pero tiene que venir al menos uno de los dos (→ **400**). Un texto vacío se toma como dato faltante y se guarda NULL. MySQL permite varios NULL en un `UNIQUE`.
  - Sin patente no se busca por patente: `findByPatente(null)` genera `patente IS NULL` y encontraría cualquier otro camión sin patente (falso 409).
  - No se vinculan registros distintos: si el código externo no existe y la patente es de otro camión → **409**, aunque ese camión no tenga código.
  - Al actualizar, la patente **no se pisa con NULL**: si la orden trae solo el código externo, el camión conserva su patente.
- Cisternas: se reemplaza la lista completa del camión por la recibida.
- `orden.codigo_externo` es un código opcional del cliente, distinto de `numero_orden`; queda NULL si el cliente solo usa el número.
- Orden duplicada → **409** si se repite `numero_orden`, o `codigo_externo` cuando no es NULL.
- La fecha de carga prevista debe ser futura; si no → **400**.

## 2. Pesaje inicial

- Solo en estado 1. La tara debe ser > 0 (si no → **400**).
- Genera una contraseña aleatoria de 5 dígitos (10000–99999). No necesita ser única entre órdenes, porque siempre se valida junto con el número de orden.

## 3.a Validación de contraseña

- Recibe número de orden + contraseña. La orden debe estar en estado 2.
- Responde `{"preset": n}`.
- Puede validarse más de una vez mientras la orden siga en estado 2.

## 3.b Datos de carga

- La orden se identifica solo por número de orden (no se envía la contraseña).
- El timestamp de cada lectura lo asigna el servidor al recibirla.
- Se descarta con **400** y mensaje si: caudal ≤ 0, masa acumulada ≤ 0 o masa acumulada < último valor.
- Densidad y temperatura no se validan (solo deben venir).
- Se aceptan lecturas con masa mayor al preset (el corte lo hace la bomba).
- Cada lectura válida sobrescribe los últimos valores de la orden.
- El primer dato válido se guarda siempre en `detalle_carga`; los siguientes solo si pasó la frecuencia desde el último detalle guardado.

## 4. Cierre

- Solo en estado 2. Si la orden nunca recibió datos de carga → **409**.

## 5. Pesaje final y conciliación

- Solo en estado 3. El pesaje final debe ser mayor que la tara (si no → **400**).
- La conciliación se calcula y se guarda una sola vez al registrar el pesaje final (entidad `Conciliacion`, ver "Correcciones de la entrega"), se devuelve en ese momento y puede consultarse luego, solo en estado 4.

## Códigos HTTP

| Código | Uso |
| --- | --- |
| 400 | Datos inválidos o lectura descartada |
| 401 | Contraseña de activación incorrecta / no autenticado |
| 403 | Rol sin permiso |
| 404 | Orden inexistente |
| 409 | Estado inválido o duplicado |

---

# Decisiones por ticket

Cada ticket agrega acá las decisiones que tomó durante el desarrollo y cuáles afectan a tickets futuros.

## Ticket 03 · Recepción de orden con entidades nuevas (Mirko Bubica)

### Decisiones

- **Entidades** en `model/`: `Camion`, `Cisterna`, `Chofer`, `Cliente`, `Producto`, `Orden`, `OrdenEstadoLog`, mapeadas columna por columna contra `schema.sql` (`ddl-auto=validate`).
  - Fechas con `LocalDateTime`; montos y medidas con `BigDecimal` (`precision`/`scale` iguales al `DECIMAL` del esquema).
  - `estado`, `estado_anterior` y `estado_nuevo` con `columnDefinition = "TINYINT"`. `estadoAnterior` es `Integer` porque es NULL al crear la orden.
  - `Camion` → `Cisterna`: `@OneToMany(mappedBy = "camion", cascade = CascadeType.ALL)`; al guardar el camión se guardan sus cisternas. `Cisterna.camion` lleva `@JsonIgnore` para evitar un bucle al convertir a JSON.
  - `Orden` → camión, chofer, cliente y producto: `@ManyToOne` con `@JoinColumn` (`id_camion`, etc.).
  - `OrdenEstadoLog.usuario` es `@ManyToOne` a `auth.Usuario` (el usuario logueado de `getUserLogged()`).
- **Endpoint** `POST /api/v1/ordenes` (`Constants.URL_ORDENES`), solo `ROLE_OPERADOR` o `ROLE_ADMIN`. Recibe el JSON crudo (`HttpEntity<String>`) y responde **201** con `Location: /api/v1/ordenes/{numeroOrden}`.
- **JSON de SAP** en camelCase: `numeroOrden`, `codigoExterno`, `camion` (con `cisternas[]`), `chofer`, `cliente`, `producto`, `fechaCargaPrevista` (`yyyy-MM-ddTHH:mm:ss`, hora de Argentina) y `preset`. `OrdenJsonDeserializer` + `JsonUtiles` aceptan nombres alternativos.
  - Nombres alternativos aceptados (por ejemplo `numero_orden`/`orderNumber`, `truck`, `driver`, `customer`, `product`, `dominio`/`plate`, `tanks`): la lista completa está en las constantes de `OrdenJsonDeserializer`.
  - **Formato de fecha:** solo ISO-8601 **sin zona horaria** (`2026-11-05T08:00:00`, hora de Argentina), con `LocalDateTime.parse`. **Pendiente para cuando haya frontend:** JavaScript manda las fechas con `toISOString()` en UTC (`2026-11-05T11:00:00.000Z`), que hoy da 400. En ese momento hay que aceptar también fechas con zona (`Z` o `-03:00`) y convertirlas a la hora de Argentina; el cambio va solo en `OrdenJsonDeserializer`.
  - El deserializador **solo arma los objetos** (no consulta la BD): si falta un dato lo deja en `null` y `OrdenBusiness` decide el 400. Números con decimales se leen como `BigDecimal`; `numeroOrden` solo se acepta si es entero.
- `numeroOrden` es **obligatorio** (aclaración del profe); el `codigoExterno` de la orden es opcional.
- **Validaciones:** 400 si falta `numeroOrden`, `preset`, `fechaCargaPrevista` o alguna entidad, si el `preset` no es mayor a 0, si la fecha de carga prevista es pasada o si el JSON es inválido. 409 si se repite `numeroOrden`, o el `codigoExterno` de la orden cuando no es NULL.
  - Al **crear** una entidad nueva también es 400 si le falta un dato `NOT NULL` del esquema: patente del camión, nombre y capacidad de cada cisterna, nombre y apellido del chofer, razón social del cliente y nombre del producto. Si la entidad se reutiliza por código externo, no se exigen.
- **Entidades existentes:** si vienen con un código externo que ya está en la BD, se **reutilizan sin actualizar**; si no existen (o no traen código externo), se crean. Cada entidad se resuelve en su propio método de `OrdenBusiness` (`obtenerOCrearCamion`, `obtenerOCrearChofer`, `obtenerOCrearCliente`, `obtenerOCrearProducto`).
- **Se busca primero por código externo** porque es el identificador de integración que garantiza SAP (único y estable); razón social y nombre no son únicos en el esquema y el documento es opcional. La búsqueda por **identificador alternativo** cuando no viene el código externo (patente, documento, razón social, nombre) **queda para el ticket 04** (acordado en grupo, opción A).
- **Hueco conocido hasta el ticket 04:** si llega dos veces una entidad con un `UNIQUE` propio (por ejemplo, la patente del camión) **sin** código externo, la segunda vez se intenta crear y falla con 500.
- **Transacción única** (`@Transactional(rollbackFor = Exception.class)`): entidades + orden en estado 1 con fecha de recepción + log NULL → 1 con el usuario logueado. El `rollbackFor` es necesario porque nuestras excepciones son *checked* (`extends Exception`) y Spring, por defecto, solo hace rollback con `RuntimeException`.

### Impacto en otros tickets

- **04 (sincronización):** la sincronización completa va dentro de los métodos `obtenerOCrear...` de `OrdenBusiness` (actualizar datos, buscar por identificador alternativo, reemplazar cisternas). Para reemplazar las cisternas conviene agregar `orphanRemoval = true` en `Camion.cisternas`. Hoy un choque de `unique` (por ejemplo, una patente repetida) termina en 500; el 04 lo convierte en 409/400.
- **05, 06, 07, 08, 09:** buscar la orden con `OrdenRepository.findByNumeroOrden` (los endpoints usan el número de orden, no el id interno). Registrar cada transición en `orden_estado_log` igual que en el 03 (estado anterior, nuevo, fecha, usuario logueado) y dentro de la misma transacción, con `@Transactional(rollbackFor = Exception.class)`. La entidad `Orden` ya tiene todas las columnas de los puntos 2 a 5.
- **10 (Postman):** el request de Postman del punto 1 se arma en el 10 (acordado en grupo); el JSON de ejemplo está en Swagger (`OrdenRestController.EJEMPLO_ORDEN`). En el 10 también va la prueba de roles: un usuario sin rol OPERADOR ni ADMIN recibe 403 en `POST /api/v1/ordenes`.

## Ticket 04 · Sincronización de entidades existentes (Sebastián Caparroz)

### Decisiones

- La sincronización está en los métodos `obtenerOCrear...` de `OrdenBusiness`. Reemplaza el comportamiento del ticket 03 ("se reutilizan sin actualizar"): ahora una entidad existente **se actualiza con los datos recibidos**.
- **Búsqueda** (acordado en grupo):
  - Camión: por código externo; si no viene, por patente (`CamionRepository.findByPatente`).
  - Chofer: por código externo; si no viene, por documento (`ChoferRepository.findByDocumento`). Sin ninguno de los dos → **400**.
  - Cliente y producto: **código externo obligatorio** (→ **400** si falta), porque razón social y nombre no son únicos.
- **`chofer.documento` pasa a ser único** (`chofer_documento_unique` en `schema.sql` y `unique = true` en `Chofer`). MySQL permite varios NULL en un `UNIQUE`. La restricción se aplica al recrear la base (`docker compose down -v`); la lógica no depende de ella porque el conflicto se controla antes de guardar.
- **Conflictos → 409** (`FoundException`), controlados en el negocio antes del `save` para no depender del error de la BD (que daría 500):
  - la patente recibida pertenece a otro camión: tanto si el camión se encontró por código externo como si el código externo es nuevo;
  - el documento recibido pertenece a otro chofer (mismo criterio).
- **Actualización:** se pisan los datos con lo recibido, incluso con `null` en los opcionales (descripción, contacto, documento si el chofer tiene código externo). Los obligatorios del esquema se exigen siempre, al crear y al actualizar (→ **400**). El código externo de una entidad existente no se modifica.
- **Cisternas:** se reemplazan por completo con `getCisternas().clear()` + `orphanRemoval = true` en `Camion.cisternas`. No se usa `setCisternas(otraLista)`: con `orphanRemoval` Hibernate exige conservar la misma colección. Un camión sin cisternas → **400** (al crear y al actualizar).
- `recibirOrden` relanza `FoundException` en su `catch`; antes cualquier excepción que no fuera `BadRequestException` terminaba en 500.
- Sigue siendo **una sola transacción** (`@Transactional(rollbackFor = Exception.class)` del ticket 03): ante un 400/409 no queda guardada ninguna entidad sincronizada ni la orden.

### Impacto en otros tickets

- **10 (Postman):** requests de sincronización: entidad existente actualizada, entidad sin identificador (400) y conflicto de patente (409). Todos los clientes y productos del JSON deben traer `codigoExterno`.

## Ticket 05 · Pesaje inicial (Mirko Bubica)

### Decisiones

- **Endpoint** `POST /api/v1/ordenes/{numeroOrden}/pesaje-inicial`, solo `ROLE_OPERADOR` o `ROLE_ADMIN`. Body `{"tara": 8500}` (`PesajeInicialRequest`).
- Responde **200** con `PesajeInicialResponse`: `numeroOrden`, `tara`, `fechaPesajeInicial` y `passwordActivacion`.
- **Validaciones:** tara faltante o ≤ 0 → **400**; orden inexistente → **404**; orden que no está en estado 1 → **409** (`InvalidStateException`).
- Contraseña de activación de 5 dígitos (10000 a 99999) generada con `SecureRandom`. No es única entre órdenes, porque siempre se valida junto con el número de orden.
- Tara, fecha, contraseña, estado 2 y log 1 → 2 en una sola transacción.
- `cargarPorNumeroOrden` queda público en `IOrdenBusiness` (404 si no existe).
- `registrarCambioEstado` recibe las observaciones como parámetro.
- Los DTOs van en `model/dto`.

### Impacto en otros tickets

- **06 a 09:** usar `ordenBusiness.cargarPorNumeroOrden` para buscar la orden y `registrarCambioEstado(orden, anterior, nuevo, fecha, usuario, observaciones)` para el log.
- **06:** la contraseña está en `orden.passwordActivacion`.
- **10 (Postman):** guardar `passwordActivacion` de la respuesta en una variable para el request del 06.

## Ticket 06 · Validación de contraseña de activación (Mirko Bubica)

### Decisiones

- **Endpoint** `POST /api/v1/ordenes/{numeroOrden}/validar-password`, solo `ROLE_OPERADOR` o `ROLE_ADMIN`. Body `{"password": 13439}` (`ValidacionPasswordRequest`). Es POST para que la contraseña viaje en el body y no en la URL.
- Responde **200** con `{"preset": n}` (`ValidacionPasswordResponse`).
- **Validaciones:** contraseña faltante → **400**; orden inexistente → **404**; orden que no está en estado 2 → **409**; contraseña incorrecta → **401** (`BadPasswordException`).
- No cambia el estado ni escribe en el log, así que se puede validar varias veces mientras la orden siga en estado 2.

### Impacto en otros tickets

- **07:** la carga empieza después de esta validación; la orden sigue en estado 2.
- **10 (Postman):** usar la variable con la contraseña guardada en el request del pesaje inicial.

## Ticket 07 · Recepción de datos de carga en tiempo real (Valentina Beas)

### Decisiones

- **Endpoint** `POST /api/v1/ordenes/{numeroOrden}/datos-carga`, en un controller propio (`CargaRestController`) con su negocio (`ICargaBusiness` / `CargaBusiness`). Body `{"masaAcumulada": 1500.5, "densidad": 0.5432, "temperatura": 18.3, "caudal": 3200}` (`DatoCargaRequest`). La validación de contraseña (3.a) quedó en `OrdenRestController` (ticket 06).
- **Rol `ROLE_INTEGRATION`** (acordado en grupo): el endpoint usa `@PreAuthorize("hasRole('INTEGRATION') or hasRole('ADMIN')")`. En `data.sql` se agrega el rol (id 3) y `caudalimetro` pasa a tener solo ese rol. Así hay un 403 real en los dos sentidos: operador → lecturas, y caudalímetro → cualquier otro endpoint.
- Responde **200** con `DatoCargaResponse`: `numeroOrden`, los últimos valores, `fechaUltimoDato` y `guardadoEnDetalle` (si la lectura además se guardó en `detalle_carga`).
- **Validaciones, en este orden:** falta algún dato, caudal ≤ 0 o masa ≤ 0 → **400**; orden inexistente → **404** (`cargarPorNumeroOrden`); orden que no está en estado 2 → **409** (incluye la orden cerrada del ticket 08); masa menor a la última recibida → **400**. Una masa igual a la última se acepta.
- Cada lectura válida sobrescribe `ultimaMasaAcumulada`, `ultimaDensidad`, `ultimaTemperatura`, `ultimoCaudal` y `fechaUltimoDato`. La primera fija `fechaInicioCarga`; todas actualizan `fechaFinCarga`.
- **Detalle de carga:** entidad `DetalleCarga` + `DetalleCargaRepository`. La primera lectura se guarda siempre; las siguientes, solo cuando pasaron `carga.detalle.frecuencia-segundos` (≥) desde el último detalle guardado. Esa fecha se guarda en `orden.fecha_ultimo_detalle` (ver "Correcciones de la entrega").
- El timestamp lo pone el servidor **sin milisegundos** (`truncatedTo(SECONDS)`): las columnas `DATETIME` guardan segundos y así la comparación con la frecuencia no depende del redondeo de MySQL.
- Actualización de la orden + detalle en una transacción (`@Transactional(rollbackFor = Exception.class)`). No escribe en `orden_estado_log` porque no cambia el estado.

### Impacto en otros tickets

- **08 (cierre):** "al menos una lectura recibida" se puede ver con `orden.fechaInicioCarga != null` (o `ultimaMasaAcumulada`). Una lectura a una orden cerrada ya da **409** por el control de estado de este ticket.
- **09 (conciliación):** los promedios salen de `detalle_carga` (`DetalleCargaRepository`); el producto cargado es `orden.ultimaMasaAcumulada`.
- **10 (Postman):** las lecturas se mandan con el token de `caudalimetro`. La prueba de roles se hace con él: `POST /api/v1/ordenes` → 403, y con el token de `operador` el endpoint de lecturas → 403. También van los requests de lectura válida y de cada descarte (400).
- **Base de datos:** como cambia `data.sql`, después de mergear este ticket hay que recrear la base desde `infra/` con `docker compose down -v` y `docker compose up -d --build` (borra los datos de prueba) y volver a hacer login.

## Ticket 08 · Cierre de orden (Sebastián Caparroz)

### Decisiones

- **Endpoint** `POST /api/v1/ordenes/{numeroOrden}/cierre` en `OrdenRestController`, solo `ROLE_OPERADOR` o `ROLE_ADMIN` (el caudalímetro recibe **403**). Sin body. Es POST con un sustantivo en la URL, como `pesaje-inicial` y `validar-password`.
- Responde **200** con `CierreOrdenResponse`: `numeroOrden`, `estado` (3), `ultimaMasaAcumulada` y `fechaFinCarga`. No hay columna de fecha de cierre: la fecha queda en `orden_estado_log`.
- **Validaciones** en `OrdenBusiness.cerrarOrden`, en este orden: orden inexistente → **404** (`cargarPorNumeroOrden`); orden que no está en estado 2 → **409**; orden en estado 2 que nunca recibió lecturas (`fechaInicioCarga == null`) → **409**. Las dos son `InvalidStateException`.
- Estado 3 + log 2 → 3 con el usuario logueado ("Orden cerrada para carga") en una transacción (`@Transactional(rollbackFor = Exception.class)`).
- **Lecturas después del cierre:** no hizo falta código nuevo; `CargaBusiness` (ticket 07) ya responde **409** a cualquier orden que no esté en estado 2.
- **Hueco conocido (concurrencia):** si una lectura llega mientras se cierra la orden, el `ordenDAO.save` de `CargaBusiness` guarda la orden completa con el estado que leyó (2) y podría pisar el estado 3. Resolverlo requiere bloqueo optimista (`@Version`, con columna nueva) o pesimista (`@Lock`), que no se vieron en la materia; queda anotado.

### Impacto en otros tickets

- **09 (pesaje final):** la orden llega en estado 3 con `ultimaMasaAcumulada` (producto cargado) y `fechaFinCarga` definitivas, porque ya no entran lecturas.
- **10 (Postman):** circuito → cierre **200**; cerrar de nuevo → **409**; lectura después del cierre → **409**; orden sin lecturas → **409**; orden inexistente → **404**; cierre con el token de `caudalimetro` → **403**.

## Ticket 09 · Pesaje final y conciliación (Valentina Beas)

### Decisiones

- **Endpoints** en `OrdenRestController`, solo `ROLE_OPERADOR` o `ROLE_ADMIN` (el caudalímetro recibe **403**):
  - `POST /api/v1/ordenes/{numeroOrden}/pesaje-final` con body `{"pesajeFinal": 18500}` (`PesajeFinalRequest`) → **200** con la conciliación.
  - `GET /api/v1/ordenes/{numeroOrden}/conciliacion` → **200** con la conciliación. Es GET porque solo consulta.
- No se creó `PesajeRestController`: el pesaje inicial (ticket 05) ya estaba en `OrdenRestController` y los dos pesajes quedan juntos.
- **Conciliación** (`ConciliacionResponse`; desde la corrección de la entrega se guarda en la tabla `conciliacion`, ver "Correcciones de la entrega"): `numeroOrden`, `pesajeInicial` (tara), `pesajeFinal`, `productoCargado` (`ultimaMasaAcumulada`), `netoPorBalanza` (final − tara), `diferenciaBalanzaCaudalimetro` (neto − producto cargado, puede ser negativa) y `promedioTemperatura`, `promedioDensidad`, `promedioCaudal`.
- **Promedios** con `AVG` en MySQL: tres `@Query` en `DetalleCargaRepository` (`promedioTemperatura`, `promedioDensidad`, `promedioCaudal`). JPQL devuelve `Double`; se pasa a `BigDecimal` con los decimales de la columna (2; densidad 4), redondeo `HALF_UP`. Se descartó traer todos los detalles y promediar en Java: más código y más datos viajando.
- Toda orden en estado 3 tiene al menos un detalle (el cierre exige lecturas y la primera siempre se guarda), así que los promedios no quedan vacíos.
- **Validaciones del pesaje final** en `OrdenBusiness.registrarPesajeFinal`, en este orden: pesaje faltante o ≤ 0 → **400**; orden inexistente → **404**; orden que no está en estado 3 → **409**; pesaje ≤ tara → **400**.
- Pesaje final, fecha, estado 4 y log 3 → 4 con el usuario logueado ("Pesaje final registrado") en una transacción (`@Transactional(rollbackFor = Exception.class)`).
- **Consulta** en `OrdenBusiness.obtenerConciliacion`: orden inexistente → **404**; orden que no está en estado 4 → **409**. Solo lectura, sin `@Transactional`.

### Impacto en otros tickets

- **10 (Postman):** circuito → pesaje final **200** con la conciliación (guardar los valores para comparar) → consulta de conciliación **200** con los mismos valores. Errores: pesaje ≤ tara → **400**; orden en estado 2 → **409**; consulta de una orden que no está en estado 4 → **409**; orden inexistente → **404**; pesaje final con el token de `caudalimetro` → **403**.

## Ticket 10 · Circuito completo en Postman (Sebastián Caparroz)

### Decisiones

- **Archivos** en `postman/`: `GasLogix.postman_collection.json` (colección) y `GasLogix-local.postman_environment.json` (entorno "GasLogix local"). Se importan los dos en Postman (**Import**) y se elige el entorno arriba a la derecha.
- **Entorno:** `urlBase` (`http://localhost:8080`; para la VM se duplica el entorno y se cambia solo esa variable), usuarios y contraseñas de prueba de `data.sql`, y variables que llenan los scripts: `token`, `tokenCaudalimetro`, `numeroOrden`, `fechaCargaPrevista`, `sufijo`, `numeroOrdenCircuito`, `passwordActivacion`, `conciliacion`, `numeroOrdenErrores`.
- **Auth:** la colección usa Bearer `{{token}}` (operador) y todos los requests la heredan; las lecturas y las pruebas de rol del caudalímetro usan `{{tokenCaudalimetro}}` en su propia pestaña Authorization.
- **Script de la colección** (corre antes de cada request): `numeroOrden` = `Date.now()` y `fechaCargaPrevista` = mañana a las 08:00, así la colección se puede repetir sin choques ni fechas pasadas. Cada request que crea una orden guarda su número en otra variable (`numeroOrdenCircuito`, `numeroOrdenErrores`) porque `numeroOrden` cambia en cada request.
- **Carpetas** (se corren en orden con **Run collection**):
  - `0 · Login`: operador y caudalímetro.
  - `1 · Circuito completo`: recepción 201 → pesaje inicial 200 → validar contraseña 200 → 5 lecturas 200 → cierre 200 → pesaje final 200 → consulta de conciliación 200 (igual a la del pesaje final).
  - `2 · Errores por etapa`: otra orden que avanza estado por estado y en cada uno prueba lo que no se puede hacer (duplicada, estados inválidos, tara 0, contraseña incorrecta, lecturas descartadas, pesaje ≤ tara, inexistente).
  - `3 · Roles`: 403 del caudalímetro en recepción, cierre y pesaje final; 403 del operador en lecturas; 401 sin token.
  - `4 · Sincronización de entidades`: los casos del ticket 04.
- **Tests de la conciliación:** pesaje inicial = tara, producto cargado = última masa, neto = final − tara, diferencia = neto − producto. Los promedios solo se controlan dentro del rango de las lecturas enviadas: cuántas se guardan en `detalle_carga` depende de la frecuencia (10 s) y de lo que tarde el Runner.
- **`/api/v1/prueba-auth` eliminado** (`PruebaAuthRestController`): era temporal y los roles ahora se prueban con los endpoints reales.

### Impacto en otros tickets

- **Final:** los endpoints nuevos (usuarios, alarmas) se agregan como carpetas nuevas de esta colección, con sus tests.
- **Despliegue en la VM:** duplicar el entorno, cambiar `urlBase` y las contraseñas si se cambian en el despliegue.

## Correcciones de la entrega

### Frecuencia del detalle de carga sin consultar `detalle_carga`

- **Corrección del profe:** para saber si corresponde guardar una lectura en el detalle, se buscaba el último detalle con `findTopByOrdenOrderByFechaDesc` (un `ORDER BY fecha DESC LIMIT 1` sobre `detalle_carga` en cada lectura). Con muchos datos, consultar y ordenar esa tabla es costoso.
- **Solución:** la orden guarda la fecha del último detalle guardado en `fecha_ultimo_detalle` (`DATETIME NULL`, en `schema.sql` y `Orden`). `correspondeGuardarDetalle` compara contra ese campo: `null` → se guarda (primera lectura); si no, solo cuando pasó la frecuencia. No hay consultas extra, porque la orden ya se carga y se guarda en cada lectura.
- Se descartó guardar la fecha en memoria (se pierde al reiniciar el backend) y usar `MAX(fecha)` (sigue consultando `detalle_carga` en cada lectura).
- En `recibirDatoCarga` el detalle se decide **antes** del `save` de la orden: si corresponde, se anota `fechaUltimoDetalle` y se inserta el detalle, y el `save` guarda los últimos valores y esa fecha en un solo UPDATE. Todo sigue en la misma transacción.
- `fecha_ultimo_dato` es otra cosa: la fecha de la última lectura **recibida**, que cambia en cada lectura. `fecha_ultimo_detalle` cambia solo cuando la lectura se guarda en el detalle.
- `findTopByOrdenOrderByFechaDesc` se eliminó del repositorio. El índice `(id_orden, fecha)` de `detalle_carga` se mantiene para los promedios de la conciliación.
- **Base de datos:** como cambia `schema.sql`, hay que recrear la base desde `infra/` con `docker compose down -v` y `docker compose up -d --build` (borra los datos de prueba).

### Conciliación guardada como entidad

- **Corrección del profe:** la conciliación se calculaba en cada consulta (`armarConciliacion`), con tres `AVG` sobre `detalle_carga` cada vez. Es costoso, y el resultado siempre era el mismo.
- **Solución:** entidad `Conciliacion` (tabla `conciliacion`, `@OneToOne` con la orden, `id_orden` `UNIQUE`). Se calcula **una sola vez**, en `registrarPesajeFinal`, y se guarda en la misma transacción que el pesaje final, el estado 4 y el log 3 → 4: no puede quedar una orden finalizada sin conciliación. `obtenerConciliacion` la lee con `conciliacionDAO.findByOrden`, sin `AVG` ni cálculos.
- **Por qué guardarla no rompe la regla "los valores calculados no se guardan":** esa regla existe porque un valor guardado hay que mantenerlo actualizado si cambian sus datos. En estado 4 la orden ya no cambia (no se aceptan lecturas y los estados no retroceden), así que la conciliación nunca queda desactualizada.
- **Qué guarda:** solo lo calculado: `neto_por_balanza`, `diferencia_balanza_caudalimetro`, los tres promedios (con los decimales de `detalle_carga`) y la `fecha`. La tara, el pesaje final y el producto cargado no se copian: se leen de la orden por la relación.
- Los promedios se siguen calculando con los `AVG` de `DetalleCargaRepository`, pero una vez por orden. Se descartó acumular sumas durante la carga: agrega columnas y lógica en cada lectura, la parte más usada del sistema.
- `@OneToOne` no se vio en la materia (sí `@ManyToOne`): se eligió porque expresa el modelo ("una orden tiene una conciliación"), con la misma sintaxis que `@ManyToOne` y el `UNIQUE` en la base.
- La API no cambia: se sigue respondiendo `ConciliacionResponse`, armado con `armarRespuesta` a partir de la entidad y de su orden. Si una orden en estado 4 no tiene conciliación (no debería pasar), la consulta responde **404**.
- **Base de datos:** tabla nueva en `schema.sql`; hay que recrear la base.

## Final 03 · Monitor de órdenes (Sebastián Caparroz)

### Decisiones

- **Endpoint** `GET /api/v1/ordenes` (`Constants.URL_ORDENES`), solo `ROLE_OPERADOR` o `ROLE_ADMIN`. Filtros opcionales que se combinan: `estado` (1 a 4), `numeroOrden` (parte del número, solo dígitos) y `desde`/`hasta` (días de la carga prevista, `yyyy-MM-dd`, los dos incluidos). Parámetros de página de Spring: `page` (desde 0), `size` (por defecto 20, máximo 100) y `sort=campo,asc|desc` (se puede repetir). Por defecto ordena por `fechaRecepcion,desc` (`@PageableDefault`).
- **Respuesta 200:** `{"content": [...], "page": {"size", "number", "totalElements", "totalPages"}}`. Cada elemento es `OrdenListadoResponse` (record en `model/dto`): `numeroOrden`, `estado`, `patente`, `preset`, `ultimaMasaAcumulada`, `ultimaTemperatura`, `ultimaDensidad`, `ultimoCaudal`, `fechaInicioCarga`, `fechaUltimoDato`, `fechaRecepcion`, `fechaCargaPrevista`. `patente` puede ser `null` (camión identificado solo por código externo) y los últimos valores son `null` mientras no llegó ninguna lectura.
- **Formato de la página:** `spring.data.web.pageable.serialization-mode=via-dto` en `application.properties`. Así el JSON de `Page` es estable (sin los detalles internos de `PageImpl`) y es el formato que recomienda Spring Data. Se descartó un record de página propio: hace lo mismo con una clase más.
- **Consulta:** `@Query` JPQL en `OrdenRepository.listar` que arma el DTO directamente (`SELECT new ...OrdenListadoResponse(...) FROM Orden o JOIN o.camion c WHERE ...`), con `countQuery` para el total. El `WHERE` es la constante `FILTRO_LISTADO` (la usan las dos consultas): cada filtro tiene la forma `(:param IS NULL OR condición)`, así un filtro que no viene no restringe nada. Es **una sola consulta**, con solo las columnas del listado (verificado en el log de MySQL). Se descartó `findAll(Pageable)` + mapear: carga la orden completa y, como camión, chofer, cliente y producto son `@ManyToOne` (EAGER), hace una consulta por cada entidad relacionada (N+1). También se descartó la proyección por interfaz: la patente está en otra tabla y el DTO no se podría reutilizar en el WebSocket.
- **Validaciones** en `OrdenBusiness.listar`: `estado` fuera de 1 a 4 → **400**; `sort` por un campo que no sea `estado`, `numeroOrden`, `fechaRecepcion` o `fechaCargaPrevista` → **400** (lista `ORDEN_PERMITIDO`). Sin esta lista se podría ordenar por cualquier atributo de `Orden` o provocar un 500 con un nombre inexistente. Un `size` mayor a 100 se ajusta a 100 (`max-page-size`).
- **Filtro por número de orden, parcial:** `CAST(o.numeroOrden AS String) LIKE '%…%'`, así "4189" trae todas las que lo contienen (los números de SAP son largos). Se pidió parcial sabiendo que un `LIKE` con `%` adelante no usa el índice único de `numero_orden`; con el volumen de una planta (miles de órdenes) no se nota. Texto vacío = sin filtro; algo que no sean dígitos → **400**.
- **Filtro por rango de fechas:** por días de la carga prevista, `desde` y `hasta` incluidos. El business los pasa a `desde 00:00` y `día siguiente a hasta 00:00` (excluido), así "del 10 al 12" trae todo el día 12. `desde` posterior a `hasta` → **400**. Una fecha con otro formato la rechaza Spring con 400 (con su cuerpo por defecto, no `StandartResponse`; el front siempre manda `yyyy-MM-dd`).
- **Desempate por número de orden:** si el `sort` no incluye `numeroOrden`, `OrdenBusiness.listar` lo agrega al final, ascendente (la orden más vieja primero). Así, ordenando por estado, las del mismo estado salen por número. Además, como el número es único, el orden es siempre el mismo y el paginado es estable: sin desempate, MySQL puede devolver en distinto orden las filas con el mismo valor y una orden podría repetirse o saltearse entre páginas. Si se ordena por `numeroOrden`, se respeta la dirección pedida. Se descartó resolverlo en el front: solo cubría el orden por estado y solo desde el monitor.
- Swagger con ejemplo de la respuesta y los códigos 200, 400, 401, 403 y 500. Request en Postman: carpeta `2 · Consultas`, con los filtros (desactivados, para activarlos a mano) y el orden como parámetros.
- **Front** (repo `Leorn21/IngWeb3-frontend`): pantalla `features/ordenes/monitor` en `/ordenes` (reemplaza la provisoria `features/inicio`). Tabla de Material con `MatSort` y `MatPaginator` que **piden al back** (no ordenan en el navegador, porque solo llega una página). Datos con `rxResource` sobre `OrdenesService.listar` (`core/api`); el botón **Actualizar** vuelve a pedir la página hasta que esté el WebSocket (Final 06). El resultado se lee con `hasValue()`: desde Angular 20, `value()` de un `rxResource` en error lanza una excepción y dejaba la pantalla trabada (por ejemplo, con `?sort=` inválido en la URL). Con un error, la tabla muestra "No se pudieron cargar las órdenes" y el aviso global trae el mensaje del back.
- **Filtros, orden y página en la URL** (`/ordenes?estado=2&numeroOrden=4189&desde=2026-12-10&hasta=2026-12-12&page=1&size=20&sort=estado,asc`): sobreviven a un F5 y a volver desde el detalle. Cada cambio navega y el componente los lee como inputs (`withComponentInputBinding`). Filtrar u ordenar vuelve a la página 0. Botón **Limpiar filtros** cuando hay alguno activo.
- **Barra de filtros:** número de orden (solo dígitos; se aplica 400 ms después de la última tecla, para no pedir una página por dígito), estado y rango de carga prevista con el selector de rango de Material (`mat-date-range-input`, adaptador nativo, `MAT_DATE_LOCALE` `es-AR`, textos en `shared/calendario-es.ts`). Las fechas se eligen solo desde el calendario (inputs `readonly`): escritas a mano, el adaptador nativo podría leer dd/mm como mm/dd. El rango se aplica al elegir el "hasta" y al cerrar el calendario (por si se eligió solo el "desde"). Conversión día ↔ `yyyy-MM-dd` en `shared/fechas.ts`, con tests.
- **ETA** = (preset − última masa) / último caudal × 3600 (el caudal está en kg/h), **solo en estado 2**: en 3 y 4 la carga terminó y el cálculo no tiene sentido. Sin lecturas o con caudal 0 → "—"; masa ≥ preset → 0. No usa el reloj: cambia solo cuando llegan datos nuevos.
- **Tiempo transcurrido** = ahora − `fechaInicioCarga`, solo en estado 2. Usa un único reloj por pantalla (`shared/reloj.ts`, `relojPorSegundo`): un `setInterval` de 1 s que corre solo si en la página hay órdenes en estado 2 y se apaga al salir de la pantalla. Se descartó un temporizador por fila (uno por orden) y pedirle el tiempo al back (un request por segundo).
- Los cálculos son funciones puras en `shared/carga/calculos-carga.ts` (con tests en Vitest) y se muestran con los pipes `eta` y `transcurrido`. El estado se muestra con el pipe `estadoOrden` y la clase `estado-orden estado-N` (colores en `styles.scss`), para reusar en el detalle.
- Fechas sin zona del back: `new Date('2026-12-15T08:00:00')` las toma como hora local del navegador (Argentina).
- Números y fechas en formato argentino: `LOCALE_ID` `es-AR` en `app.config.ts`. Textos del paginador en castellano (`shared/paginador-es.ts`, provisto en el monitor).
- **Pendiente:** el bundle inicial del front pasó de ~462 kB a ~524 kB y supera el aviso de presupuesto de 500 kB de `angular.json` (es un aviso, el build funciona). No viene del locale (son ~2 kB) sino de módulos de Material compartidos entre el header y el monitor. Queda para decidir en grupo si se sube el presupuesto o se revisa.

### Impacto en otros tickets

- **Final 03 (front):** el monitor consume este endpoint; el orden y la página los resuelve el back. ETA y tiempo transcurrido se calculan en el front con estos campos.
- **Final 04 (detalle):** reutilizar `etaSegundos`, `segundosTranscurridos`, los pipes `eta` y `transcurrido`, `relojPorSegundo` y el pipe/clase de estado. La fila del monitor ya navega a `/ordenes/{numeroOrden}` (hoy cae en la redirección a `/ordenes` porque la ruta no existe).
- **Final 06 (WebSocket):** `OrdenListadoResponse` es el mensaje de `/topic/ordenes`. Para armarlo desde la `Orden` después de una lectura o un cambio de estado, agregar un método `desde(Orden)` en el record.
- **Final 07 (alarmas):** sumar `alarmaPendiente` al record y a la consulta (en el mismo orden del constructor).

## Final 04 · Detalle de orden (Sebastián Caparroz)

### Decisiones

- **Endpoint** `GET /api/v1/ordenes/{numeroOrden}`, solo `ROLE_OPERADOR` o `ROLE_ADMIN`. Responde **200** con `OrdenDetalleResponse`: número, código externo, estado, `camion` (patente, descripción, código externo y `cisternas` con nombre y capacidad), `chofer`, `cliente`, `producto` (cada uno con sus datos y código externo), preset, tara, pesaje final, las fechas de cada evento (carga prevista, recepción, pesaje inicial, inicio y fin de carga, pesaje final), los últimos valores de la carga y `historial`. Orden inexistente → **404**.
- **No incluye la contraseña de activación** (habilita la carga y la pantalla es de monitoreo) ni `fechaUltimoDetalle` (dato interno de la frecuencia).
- **Hueco conocido:** camión, chofer, cliente y producto se muestran con sus datos **actuales**, porque la sincronización (ticket 04 del parcial) los actualiza en su tabla. Si una orden posterior cambió, por ejemplo, las cisternas del camión, el detalle de una orden vieja muestra las cisternas nuevas. Guardar una copia de esos datos en cada orden cambiaría el modelo; no se pidió.
- **Historial** (`CambioEstadoResponse`): cada fila de `orden_estado_log` con `estadoAnterior`, `estadoNuevo`, `fecha`, `usuario` (username) y `observaciones`. Sale de `OrdenEstadoLogRepository.historial`, un JPQL que arma el DTO con un `JOIN` al usuario (sin cargar sus datos ni roles), ordenado por fecha y, en la misma fecha, por id. Muestra la trazabilidad de la consigna: quién hizo cada paso.
- **Cómo se arma el detalle:** a diferencia del monitor, se carga la entidad con `cargarPorNumeroOrden` (ya da el 404) y se pasa al DTO con `OrdenDetalleResponse.desde(orden, historial)`. Es una sola orden, así que las relaciones EAGER suman pocas consultas; un `SELECT new` no sirve porque las cisternas son una lista. `obtenerDetalle` es `@Transactional(readOnly = true)` para poder leer las cisternas (`@OneToMany`, LAZY) al armar el DTO sin depender de `open-in-view`.
- **Endpoint** `GET /api/v1/ordenes/{numeroOrden}/detalles`, mismos roles: lista de `LecturaCargaResponse` (`fecha`, `masaAcumulada`, `densidad`, `temperatura`, `caudal`) de `detalle_carga`, ordenada por fecha. JPQL que arma el DTO en una consulta (`DetalleCargaRepository.lecturas`, usa el índice `(id_orden, fecha)`; desempata por id por si hay lecturas en el mismo segundo). **Sin paginar:** con una lectura cada 10 s, una hora de carga son ~360 filas y el gráfico las necesita todas. Orden sin lecturas → `[]`; inexistente → **404**.
- **Fechas a segundos:** recepción, pesaje inicial, cierre y pesaje final se guardan con `truncatedTo(SECONDS)`, como las lecturas. `DATETIME` redondea los milisegundos y la recepción podía quedar un segundo después del inicio de carga en la línea de tiempo. Las órdenes creadas antes de este cambio pueden seguir mostrando ese desfase.
- Swagger con ejemplos y códigos 200, 401, 403, 404 y 500. Postman: carpeta `2 · Consultas`, requests "2 Detalle de la orden" y "3 Lecturas de la orden".
- **Front** (repo `Leorn21/IngWeb3-frontend`): pantalla `features/ordenes/detalle` en `/ordenes/:numeroOrden`. Tarjetas: **Carga** (masa sobre preset con barra de avance, ETA y tiempo transcurrido con los cálculos y el reloj del monitor, últimos valores y hora del último dato), **Línea de tiempo**, **Datos** (camión con cisternas, chofer, cliente, producto, carga prevista, preset, tara, pesaje final, código SAP), **Lecturas de la carga** (gráficos) y los lugares reservados para la **conciliación** (Final 05) y las **alarmas** (Final 09).
- **Línea de tiempo** (`linea-de-tiempo.ts`, función pura con tests): recepción, pesaje inicial, inicio de carga, fin de carga, cierre y pesaje final, cada uno con fecha y quién lo hizo (usuario del historial; "caudalímetro" para el inicio y el fin de carga). El fin de carga se muestra recién con la orden cerrada: antes, la última lectura todavía cambia. Los eventos que no ocurrieron figuran como "Pendiente".
- **Gráficos** con `ng2-charts` 11 + `chart.js` 4 (dependencias nuevas del front, compatibles con Angular 22), en pestañas: **Masa acumulada** (con una línea punteada del preset, para ver cuánto falta), **Temperatura**, **Densidad** y **Caudal**. La masa no la pedía el ticket, se sumó porque es lo que más mira un operador. Eje X con la hora de cada lectura como etiqueta: las lecturas van cada 10 s parejos y la escala de tiempo de Chart.js pide otra dependencia (un adaptador de fechas). `locale: 'es-AR'` en los gráficos. Chart.js se provee solo en el detalle (`provideCharts`), así que no pesa en la carga inicial.
- Datos con dos `rxResource`: el detalle y, recién cuando la orden existe, las lecturas (si no, un 404 daría dos avisos). Se leen con `hasValue()`. El detalle se pide sin aviso global (`SIN_NOTIFICAR_ERROR`): un 404 muestra "La orden N no existe" en la pantalla. Un número no válido en la URL (por ejemplo, `/ordenes/abc`) muestra lo mismo sin pedir nada al back. Botón **Actualizar** hasta el WebSocket (Final 06).
- **Volver:** el monitor abre el detalle con `state: { desdeMonitor: true }`. Con esa marca, Volver hace `location.back()` y el monitor recupera sus filtros de la URL; si se entró al detalle por URL directa, va a `/ordenes`.

### Impacto en otros tickets

- **Final 05 (conciliación):** reemplazar la tarjeta reservada "Conciliación" del detalle (solo estado 4, con `GET /ordenes/{n}/conciliacion`).
- **Final 06 (WebSocket):** el detalle puede escuchar `/topic/ordenes` para actualizar los últimos valores y agregar las lecturas nuevas a los gráficos sin el botón Actualizar.
- **Final 09 (alarmas):** reemplazar la tarjeta reservada "Alarmas de temperatura" del detalle.

## Final 06 · Tiempo real con WebSocket (Mirko Bubica)

### Decisiones

- **WebSocket con STOMP** y no polling: el backend avisa solo cuando una orden cambia; sin pedidos vacíos cada pocos segundos y sin demora entre la lectura y la pantalla. Dependencia `spring-boot-starter-websocket`.
- **Configuración** (`websocket/WebSocketConfig`): endpoint `/api/v1/ws` (`Constants.URL_WS`) y broker simple en memoria para `/topic`. Front y API salen por el mismo nginx, así que alcanza el chequeo de origen por defecto.
- **Seguridad** (`websocket/WebSocketAuthInterceptor`, sobre el canal de entrada):
  - El navegador no puede mandar `Authorization` al abrir el WebSocket: el handshake `/api/v1/ws/**` es `permitAll` en `SecurityConfiguration` y el token se valida en el frame **CONNECT** con el mismo `JwtService` del filtro JWT. Sin token, con token inválido o vencido, o con usuario deshabilitado → frame `ERROR` y se cierra la conexión.
  - Solo se conectan **OPERADOR y ADMIN**; INTEGRATION (caudalímetro) se rechaza.
  - Se rechaza todo **SEND**: los clientes solo escuchan. Sin esto, un usuario logueado podría publicar datos falsos en `/topic/ordenes`.
- **Publicación** en `/topic/ordenes` (`Constants.TOPIC_ORDENES`) con el mismo `OrdenListadoResponse` del monitor, armado con `OrdenListadoResponse.desde(orden)` dentro de la transacción.
  - Se publica desde dos lugares: `OrdenBusiness.registrarCambioEstado` (todo cambio de estado, 1 a 4) y `CargaBusiness.recibirDatoCarga` (cada lectura válida). Una lectura descartada no avisa.
  - **Evento + listener después del commit:** el negocio publica `OrdenActualizadaEvent` y `websocket/PublicadorOrdenes` lo manda con `@TransactionalEventListener(phase = AFTER_COMMIT)`. Si hay rollback no se avisa nada. Un error al publicar se loguea y no afecta al request.
- **Front** (repo `Leorn21/IngWeb3-frontend`, misma rama): `@stomp/rx-stomp` + `@stomp/stompjs`.
  - `core/websocket/tiempo-real.service.ts`: se conecta mientras hay sesión (token en `connectHeaders`, tomado antes de cada intento), reintenta cada 5 s y se desconecta en el logout. Expone `conectado`, `ordenes$` y `reconectado$` (después de un corte las pantallas vuelven a pedir sus datos, porque los mensajes del corte se perdieron).
  - Header: indicador **En vivo / Sin conexión**.
  - `shared/ordenes/tiempo-real.ts` (funciones puras con tests) decide qué hacer con cada orden que llega.
  - **Monitor:** si la orden está en la página, se reemplaza su fila. Si no está pero cumple el filtro (estado, número, fechas), o una fila deja de cumplirlo o cambia de estado ordenando por estado, se recarga la página con una espera de 1 s (varios avisos = un pedido). Si no cumple el filtro, se ignora. Las órdenes que siguen fuera de la página después de recargar no vuelven a recargar mientras no cambien de estado.
  - **Detalle:** una lectura de la orden abierta actualiza los últimos valores y suma un punto a los gráficos. Un cambio de estado vuelve a pedir el detalle (la línea de tiempo necesita el usuario del historial).
  - **Gráficos:** en vivo se suma cada lectura recibida (una por segundo); al recargar se ven solo las guardadas en `detalle_carga` (una cada `carga.detalle.frecuencia-segundos`).
  - Durante una recarga no se modifican los datos de la pantalla: cambiar el valor de un `rxResource` cancela el pedido en curso, y lo que llega ya es lo nuevo.
  - Se mantienen los botones **Actualizar**, como respaldo si se corta la conexión.

### Impacto en otros tickets

- **Final 09 (alarmas):** publicar en `/topic/alarmas` con el mismo patrón (evento + `@TransactionalEventListener(AFTER_COMMIT)` + `SimpMessagingTemplate`) y escucharlo en el front con un `watch` en `TiempoRealService`.
- **Final 10 (VM):** el nginx de producción tiene que incluir los headers de WebSocket (`Upgrade`/`Connection`) en `/api/`; con HTTPS la URL pasa sola a `wss://`.
- **Final 11 (simulación):** la carga simulada con el Runner de Postman sirve también para verificar el tiempo real: con el monitor o el detalle abierto, cada lectura tiene que verse en pantalla sin recargar.

## Final 07 · Alarma de temperatura (Valentina Beas)

### Decisiones

- **Tabla `alarma`** (`schema.sql`, entidad `Alarma`): orden (`@ManyToOne`, una orden puede tener varias alarmas en el tiempo), los valores de la lectura que la disparó (`temperatura`, `masa_acumulada`, `densidad`, `caudal`, con los mismos tipos que `detalle_carga`), `fecha`, `estado` (`PENDIENTE` / `ACEPTADA`), `id_usuario_acepto`, `fecha_aceptacion` y `observacion` (hasta 200 caracteres, opcional). Índices por `id_orden` y por `(estado, fecha)`, que es como se lista.
- **Estado como enum** `EstadoAlarma` guardado como texto (`VARCHAR(10)`). `@JdbcTypeCode(SqlTypes.VARCHAR)` porque, con MySQL, Hibernate espera una columna `ENUM` para `@Enumerated(STRING)` y `ddl-auto=validate` no arrancaría. Se descartó un `TINYINT` con constantes (como el estado de la orden): con dos valores, el texto se lee directo en la base y en el JSON.
- **Umbral** `alarma.temperatura.umbral=${ALARMA_TEMPERATURA_UMBRAL:50}` en `application.properties`, leído con `@Value` en `AlarmaBusiness`. 50 °C queda lejos de una carga normal de GLP; para la demo se baja con la variable de entorno, que ya pasan los dos `docker-compose` (`infra/` y el del front) y figura en los `.env.example`. Dispara una lectura **por encima** del umbral (igual al umbral no dispara).
- **Detección** en `CargaBusiness.recibirDatoCarga`, **después** de todas las validaciones: una lectura descartada (400/404/409) no puede crear una alarma, y una lectura caliente se acepta igual (200). La lógica está en `AlarmaBusiness.evaluarLectura`, que no tiene `@Transactional` propio: corre dentro de la transacción de la lectura, así la lectura y la alarma se guardan o se deshacen juntas.
- **No repetir: columna `orden.alarma_pendiente`** (`TINYINT(1)`, `boolean` en `Orden`). Se pone en `true` al crear la alarma y en `false` al aceptarla, en la misma transacción. Con eso:
  - la regla "si ya hay una pendiente no se crea otra" se decide con la orden que la lectura ya cargó, **sin consultar `alarma`** en cada lectura;
  - el monitor (Final 03) y el mensaje del WebSocket (Final 06) muestran `alarmaPendiente` sin otra consulta.
  - Se descartó consultar la tabla (`existsByOrdenAndEstado` o un `EXISTS` en el listado): suma una consulta por lectura para el WebSocket, que es lo que se corrigió en la entrega con `fecha_ultimo_detalle`. Es la misma idea: guardar en la orden el dato que hace falta en cada lectura.
  - Se marca **antes** del `ordenDAO.save` de la lectura, para que viaje en el mismo UPDATE.
- **`@DynamicUpdate` en `Orden`:** Hibernate por defecto escribe todas las columnas en cada UPDATE. Con dos transacciones sobre la misma orden (una lectura y la aceptación de una alarma, que llegan casi a la vez), la segunda pisaría lo que guardó la primera con los valores viejos que había leído. Con `@DynamicUpdate` el UPDATE lleva solo las columnas que cambiaron: la lectura escribe los últimos valores y la aceptación solo `alarma_pendiente`. Esto también achica el hueco anotado en el ticket 07 del parcial (una lectura que llega mientras se cierra la orden ya no pisa el estado 3, porque la lectura no cambia la columna `estado`). Sigue sin haber bloqueo (`@Version`): dos lecturas calientes procesadas a la vez sobre la misma orden podrían crear dos alarmas; con un solo caudalímetro, que manda una lectura por segundo, no pasa.
- **Evento `AlarmaCreadaEvent`** (`business/event`, record con el `AlarmaResponse` ya armado) publicado con `ApplicationEventPublisher` dentro de la transacción. Lo escuchan el mail (Final 08) y el WebSocket (Final 09) con `@TransactionalEventListener(AFTER_COMMIT)`, igual que `PublicadorOrdenes`: si la lectura hace rollback no se avisa nada. Va en `business/event` y no en `websocket/` porque no es solo del WebSocket.
- **`GET /api/v1/alarmas`** (`AlarmaRestController`, `Constants.URL_ALARMAS`), solo `ROLE_OPERADOR` o `ROLE_ADMIN`. Filtros opcionales que se combinan: `estado` (`PENDIENTE` o `ACEPTADA`, sin importar mayúsculas) y `numeroOrden` (parte del número, solo dígitos, igual que el monitor). Página de Spring con `page`, `size` (20, máximo 100) y `sort`; por defecto `fecha,desc`. Se puede ordenar por `fecha`, `temperatura`, `estado` o `fechaAceptacion` (otro → **400**) y siempre desempata por `id` descendente, para un paginado estable. Respuesta `{content, page}` con `AlarmaResponse`: `id`, `numeroOrden`, los valores de la lectura, `fecha`, `estado`, `usuarioAcepto` (username), `fechaAceptacion` y `observacion`.
- **Consulta del listado:** `@Query` JPQL en `AlarmaRepository.listar` que arma el DTO directamente (`SELECT new ...AlarmaResponse(...)`), con `JOIN` a la orden (por el número) y `LEFT JOIN` al usuario (las pendientes no tienen). Una sola consulta, como el monitor.
- **`POST /api/v1/alarmas/{id}/aceptar`**, mismos roles, body opcional `{"observacion": "..."}` (`AceptarAlarmaRequest`). Guarda `getUserLogged()`, la fecha (a segundos, como el resto) y la observación; pone `orden.alarma_pendiente` en `false` y publica `OrdenActualizadaEvent` para que el monitor saque la marca en vivo. Validaciones, en este orden: observación de más de 200 caracteres → **400**; alarma inexistente → **404**; alarma ya aceptada → **409** (el mensaje dice quién y cuándo la aceptó). Una observación vacía se guarda como `null`.
- **Una alarma pendiente no bloquea el cierre** (ni el pesaje final): `cerrarOrden` no la mira. La alarma avisa; la decisión de seguir o cortar la carga es del operador. Se puede aceptar en cualquier estado de la orden.
- Swagger con ejemplos y códigos 200, 400, 401, 403, 404, 409 y 500. `alarmaPendiente` también en el ejemplo del monitor.
- **Postman:** carpeta `3 · Alarmas` con tests: lectura caliente (200 y la guarda), listado de pendientes (guarda `idAlarma`), aceptar (200, `ACEPTADA` con usuario, fecha y observación), aceptar de nuevo (409), alarma inexistente (404) y listado con el caudalímetro (403). Usa la orden 1001 en estado 2 de la carpeta `1 · Orden`.
- **Front** (repo `Leorn21/IngWeb3-frontend`, misma rama): `alarmaPendiente` en `OrdenListado` (`core/api/ordenes.models.ts`) para que el modelo coincida con la respuesta; las pantallas lo usan en el Final 09. Variable `ALARMA_TEMPERATURA_UMBRAL` en su `docker-compose.yml` y `.env.example`.

### Impacto en otros tickets

- **Final 08 (mail):** listener de `AlarmaCreadaEvent` con `@TransactionalEventListener(AFTER_COMMIT)` + `@Async`; el evento ya trae orden, fecha, temperatura y los valores del momento.
- **Final 09 (alarmas en el front):** publicar en `/topic/alarmas` con un listener de `AlarmaCreadaEvent` y, al aceptar, con un evento de aceptación (hoy la aceptación publica solo `OrdenActualizadaEvent`). Contador en el header con `GET /alarmas?estado=PENDIENTE` (`page.totalElements`), marca en el monitor con `alarmaPendiente` y sección del detalle con `GET /alarmas?numeroOrden=`.
- **Final 11 (simulación):** lecturas con temperatura sobre el umbral (50 °C por defecto, o bajarlo con `ALARMA_TEMPERATURA_UMBRAL`) para mostrar el disparo; con una pendiente no se crean más hasta aceptarla.
- **Base de datos:** cambia `schema.sql` (tabla `alarma` y columna `orden.alarma_pendiente`): hay que recrear la base (`docker compose down -v` en `infra/`, o aceptar recrearla en `build-back-dev.sh` del repo del front).

## Final 08 · Mail de alarma asíncrono (Valentina Beas)

### Decisiones

- **`spring-boot-starter-mail`** en el `pom.xml` (trae `JavaMailSender` y el cliente SMTP).
- **Listener `mail/MailAlarmas.enviar`** de `AlarmaCreadaEvent` (lo publica el Final 07) con dos anotaciones:
  - `@TransactionalEventListener(phase = AFTER_COMMIT)`: se ejecuta recién cuando la lectura se confirma. Si hay rollback no se manda el mail de una alarma que no quedó guardada (mismo criterio que `PublicadorOrdenes` del Final 06).
  - `@Async`: corre en otro hilo, así la lectura del caudalímetro responde sin esperar al SMTP. Probado con un SMTP que no responde: la lectura contestó en 0,05 s y el error apareció en el log 10 s después.
- **Errores capturados y logueados:** todo el envío está en un `try/catch` que deja un `log.error` con la alarma y la orden. La alarma ya está guardada y se ve en el sistema aunque el mail no salga; no se reintenta (no se pidió y complicaría el "no repetir").
- **Pool propio para el mail** (`AsyncConfig`, bean `ejecutorMail`, hilos `mail-`): como el WebSocket ya registra sus ejecutores, Spring Boot no crea el de por defecto y `@Async` usaría `SimpleAsyncTaskExecutor`, que abre un hilo nuevo por tarea sin límite. Con el pool hay hasta 2 hilos enviando y una cola de 100; se eligió con `@Async(AsyncConfig.EJECUTOR_MAIL)`.
- **Tiempos máximos del SMTP** (`mail.smtp.connectiontimeout`, `timeout` y `writetimeout` en 10 s): sin ellos un servidor colgado deja el hilo esperando para siempre y, con el pool lleno, los mails siguientes quedan en cola.
- **Configuración por variables de entorno** (`application.properties`): `ALARMA_MAIL_DESTINATARIOS` (separados por comas, en `alarma.mail.destinatarios`), `MAIL_HOST`, `MAIL_PORT` (587), `MAIL_USERNAME` y `MAIL_PASSWORD` (`spring.mail.*`), con STARTTLS y autenticación. La contraseña **nunca** va en el repo: solo en `infra/.env`, que está en `.gitignore`. Variables nuevas en `infra/docker-compose.yml`, `infra/.env.example` y el README (sección "Alarma de temperatura y mail", que también suma los endpoints de alarmas a la tabla).
- **Mail desactivado si falta configuración:** sin destinatarios o sin host no se intenta enviar y queda un `log.warn`. Así el que levanta el proyecto sin cuenta de mail no ve errores en cada alarma.
- **Remitente = `MAIL_USERNAME`:** Gmail solo deja enviar como la cuenta autenticada.
- **Contenido:** texto plano (`SimpleMailMessage`). Asunto "GasLogix · Alarma de temperatura en la orden N"; cuerpo con orden, fecha, temperatura y umbral, y los valores del momento (masa acumulada, densidad y caudal), más el aviso de que no se mandan más hasta que la acepten. Los datos salen del `AlarmaResponse` del evento: el mail no consulta la base.
- **No repetir:** lo resuelve el Final 07 (con una alarma pendiente no se crea otra, entonces no hay evento ni mail). Probado: una segunda lectura caliente sobre la misma orden no mandó otro mail.
- **Cuenta de envío del grupo:** Gmail con verificación en dos pasos y **contraseña de aplicación** (Google no acepta la contraseña normal por SMTP). `smtp.gmail.com:587`. Probada de punta a punta: la lectura caliente generó la alarma y Gmail aceptó el mail para el destinatario configurado (queda en Enviados de la cuenta).

### Impacto en otros tickets

- **Final 09:** el WebSocket de alarmas es otro listener del mismo `AlarmaCreadaEvent`; no hay que tocar el mail.
- **Final 10 (VM):** cargar en el `.env` de la VM `ALARMA_MAIL_DESTINATARIOS`, `MAIL_HOST`, `MAIL_USERNAME` y `MAIL_PASSWORD` (la contraseña de aplicación se pide a quien tenga la cuenta, no se comparte por el repo). El `docker-compose.yml` del front todavía no pasa estas variables: si la demo se levanta con ese compose, hay que agregarlas ahí.
- **Final 11 (simulación):** una lectura sobre el umbral en la carga simulada manda el mail; con la alarma pendiente no se mandan más.

## Final 09 · Gestión de alarmas en el frontend (Valentina Beas)

### Decisiones (backend)

- **Topic `/topic/alarmas`** (`Constants.TOPIC_ALARMAS`): se publica cada alarma creada (estado `PENDIENTE`) y cada alarma aceptada (`ACEPTADA`, con usuario, fecha y observación). El mensaje es el mismo `AlarmaResponse` que devuelve `GET /api/v1/alarmas`, así el front usa un solo modelo y distingue los dos casos por el estado.
- **Evento nuevo `AlarmaAceptadaEvent`**, publicado en `AlarmaBusiness.aceptar` junto al `OrdenActualizadaEvent` que ya existía (ese sigue actualizando la marca del monitor).
- **`websocket/PublicadorAlarmas`** escucha `AlarmaCreadaEvent` (del Final 07, el mismo que usa el mail del Final 08) y `AlarmaAceptadaEvent`, con `@TransactionalEventListener(AFTER_COMMIT)` y `try/catch` con log, igual que `PublicadorOrdenes`: no se avisa de algo que hizo rollback y un fallo al publicar no afecta al request.
- **Mensaje del 409 con fecha legible:** "La alarma N ya fue aceptada por X el dd/MM/yyyy HH:mm:ss". El diálogo del front lo muestra tal cual.

### Decisiones (frontend)

- **Contador de pendientes en el header** (`AlarmasPendientesService`): se pide al back (`GET /alarmas?estado=PENDIENTE&size=1`, se usa `totalElements`) al iniciar sesión, al reconectar el WebSocket y con cada mensaje de `/topic/alarmas`. Se eligió volver a pedir el total en lugar de sumar y restar con cada mensaje porque así no se desfasa si se pierde un mensaje durante un corte; son pocas alarmas y el pedido es liviano.
- **Aviso (snackbar) al llegar una alarma `PENDIENTE`**: "Alarma de temperatura en la orden N: T °C", 10 s, con la acción "Ver" que abre `/alarmas?estado=PENDIENTE`. Las aceptadas no generan aviso, solo bajan el contador.
- **Pantalla `/alarmas`**: filtros (estado y parte del número de orden), página, tamaño y orden en los query params, igual que el monitor, así se puede compartir el link y volver atrás sin perder el filtro. Ordena por fecha, temperatura, estado o fecha de aceptación (los campos que acepta el back). Cada mensaje del WebSocket vuelve a pedir la página (juntando los que llegan en medio segundo).
- **Diálogo de aceptación** (`AceptarAlarma`, compartido por la pantalla de alarmas y el detalle): observación opcional de hasta 200 caracteres con contador. Los errores se muestran dentro del diálogo, sin el aviso global; el caso típico es el 409 cuando otro usuario la aceptó antes.
- **Aceptadas:** se muestra quién la aceptó, la fecha y la hora, y la observación ("Sin observación" si no tiene).
- **Detalle de la orden** (`AlarmasOrden`): reemplaza la tarjeta reservada del Final 04. Pide `GET /alarmas?numeroOrden=N` y se queda solo con las de esa orden, porque el filtro del back busca por parte del número (la 100 también trae la 1001). Se actualiza con los mensajes de `/topic/alarmas` de esa orden.
- **Marca en el monitor:** ícono de advertencia junto al número y fila resaltada en rojo cuando `alarmaPendiente` es verdadero. Se actualiza sola con `/topic/ordenes`, que ya trae ese dato desde el Final 07.

### Pruebas

- Con dos pestañas abiertas: una lectura caliente mostró el aviso y subió el contador en las dos; al aceptar desde una, el contador bajó en las dos y la marca del monitor desapareció.
- Con el diálogo abierto, otro usuario aceptó la misma alarma: el diálogo mostró el 409 y la tarjeta del detalle se actualizó sola.
- Reiniciando el backend, el front se reconectó y volvió a contar las pendientes.
- Tests unitarios de los textos y filtros de alarmas y del contador en el header.

### Impacto en otros tickets

- **Final 11 (simulación):** durante la carga simulada, la alarma aparece en el header, en el monitor y en el detalle sin recargar.

## Final 11 · Simulación de carga para la demo (Mirko Bubica)

### Decisiones

- **Carpeta `4 · Demo` en la colección** con el circuito completo de una orden nueva, sin valores escritos a mano: cada request guarda en el entorno lo que usa el siguiente. Corre entera con **un solo comando** de Newman (`newman run ... --folder "4 · Demo" -d postman/simulacion-carga.json`). El Runner de la app haría lo mismo, pero en el plan gratuito no permite archivos de datos; la app queda para probar los endpoints de a uno.
  - Con un archivo de datos el Runner repite la carpeta una vez por fila (una vuelta por lectura). Cada request decide en qué vuelta actúa con `pm.info.iteration` y `pm.execution.skipRequest()`: `a · Preparar orden` solo en la primera, `b · Lecturas` en todas y `c · Cierre y conciliación` solo en la última.
  - La pausa de 1 s entre lecturas va en el script previo de la lectura (`setTimeout`) y no en el Delay del Runner, porque el Delay también se aplica a los pasos salteados (cada vuelta esperaría por los 9 requests y no por 1).
  - `a · Preparar orden`: los login del operador y del caudalímetro (la demo no depende de correr antes `0 · Login`); la recepción arma el número de orden con mes, día, hora, minuto y segundo (`numeroOrdenDemo`) y la carga prevista una hora después, así se puede ensayar varias veces sin recrear la base. El pesaje inicial guarda la contraseña en `passwordDemo` y la validación la usa.
  - `b · Lecturas (Runner)`: un request con las variables del archivo de datos y el token del caudalímetro.
  - `c · Cierre y conciliación`: cierre, pesaje final (tara 8500 + 10000 kg + 60 kg de diferencia) y consulta. Los tests verifican neto, producto cargado y diferencia.
  - Mandados a mano con Send, los requests funcionan igual (es la vuelta 0 de 1).
- **Lecturas** en `postman/simulacion-carga.json`, generadas por `postman/generar-simulacion.js` (Node, sin dependencias; siempre da los mismos valores): 60 lecturas, una por segundo. La masa llega justo al preset (10000 kg), con arranque lento y frenada al final; el caudal es coherente con la masa, así el ETA baja hasta 0. La carga dura 1 minuto, mucho más rápido que una real, para la presentación. La temperatura ronda los 18 °C y supera los 50 °C en las lecturas 16 a 19 y 46 a 49: la primera subida muestra que la alarma no se repite mientras está pendiente y la segunda, que vuelve a dispararse después de aceptarla.
- **Entorno versionado** (`postman/GasLogix.postman_environment.json`): `urlBase`, los usuarios de prueba de `data.sql` para los login y las variables que completan los login y la demo. Antes no estaba en el repo y los login dependían del entorno local de cada uno.
- **Guion** en `docs/demo.md`: qué levantar, el Run automático (Postman y Newman), qué mostrar en el front en cada momento (tiempo real, alarma, aceptación, conciliación) y el paso a paso para explicar cada request.

### Impacto en otros tickets

- **Final 10 (VM):** la demo corre igual contra la VM cambiando `urlBase` en el entorno. El mail solo sale si el backend recibe las variables `MAIL_*` y `ALARMA_MAIL_DESTINATARIOS` (hoy las pasa el compose de `infra/`, no el del front).
- **Final 12 (cierre):** `docs/demo.md` es la base de la demo de la presentación.

## Final 10 · Despliegue en la VM (Mirko Bubica)

### Decisiones

- **Dominio propio, `https://gaslogix.duckdns.org`**, en la VM del grupo. El nginx de la infra de la materia (`~/infra_iw3`) ya tiene el 443 y un bloque por integrante; se le suma un bloque para este dominio (`infra-prod/gaslogix.duckdns.org.conf` en el repo del front) que manda todo al contenedor del front. El resto de esa infra (Tomcat, MySQL y Adminer de la materia) no se toca.
- **Todo en Docker, en el repo del front** (`docker-compose.prod.yml` y `deploy.sh`): front (nginx con el build de `ng build`), backend (JAR, misma imagen que en desarrollo), MySQL 8.4 propio y Adminer. Ningún contenedor publica puertos; solo el front está en la red de la infra, así el backend y la base no son accesibles desde afuera.
- **Front, API y WebSocket por el mismo origen**: el nginx del front sirve Angular y reenvía `/api/` (REST y WebSocket), Swagger y `/adminer/`. Las URLs del front ya eran relativas, así que no cambia nada en Angular ni hace falta CORS.
- **`server.forward-headers-strategy=framework`**: el HTTPS termina en el nginx de la VM y al backend le llega HTTP. Con esta propiedad el backend usa `X-Forwarded-Proto`/`Host` para conocer la URL original: el WebSocket (que solo acepta el mismo origen) compara bien `https://gaslogix.duckdns.org` y Swagger arma sus URLs con https. En desarrollo no cambia nada.
- **`dev.info.enabled` por variable de entorno** (`DEV_INFO_ENABLED`, por defecto `true`): en la VM es `false` y los errores no muestran detalle técnico.
- **Memoria**: la VM tiene 3,4 GB y comparte con la infra de la materia; el backend corre con `-Xmx512m` y la VM tiene 2 GB de swap para compilar Angular y Maven.
- **Certificado** de Let's Encrypt con `certbot --standalone`, como los demás dominios de la VM. certbot los renueva solo, pero el nginx usa copias en `~/infra_iw3/nginx/cert/`: después de cada renovación hay que copiarlos y reiniciar ese nginx (README del front).

### Impacto en otros tickets

- **Final 11:** la demo de Newman corre contra la VM con `--env-var urlBase=https://gaslogix.duckdns.org`. El compose de producción pasa las variables del mail.
- **Final 12:** `deploy.sh` despliega `develop` por defecto; cuando `main` tenga la versión final, `./deploy.sh main`.

## Mejoras del frontend · Inicio, menú lateral, alarmas, conciliación impresa, skeleton y página Dev (Sebastián Caparroz)

### Decisiones

- **Menú lateral** (`layout/menu-lateral`, repo del front) con **Inicio**, **Órdenes** y **Alarmas** (con el contador de pendientes de `AlarmasPendientesService`). Usa `mat-sidenav` de Material en `app.ts`: fijo a la izquierda en pantallas anchas y, por debajo de 960 px (`BreakpointObserver`), oculto y abierto con el botón ☰ del header; al elegir una opción se cierra. "Órdenes" queda marcado también en el detalle (`routerLinkActive` sin `exact`). El header queda como estaba; en el celular oculta el nombre de la marca y del usuario para que entre todo.
- **Página de inicio** (`features/inicio`, ruta `/inicio`): pasa a ser la pantalla principal (`/`, el login y el `invitadoGuard` llevan ahí; antes iban a `/ordenes`). Muestra una tarjeta por estado con su cantidad y el total, otra con las alarmas pendientes, y las **últimas 3 órdenes recibidas** (listado del Final 03 con `size=3&sort=fechaRecepcion,desc`). Cada tarjeta abre el monitor (o las alarmas) ya filtrado; cada orden abre el detalle.
- **Endpoint** `GET /api/v1/ordenes/resumen`, OPERADOR o ADMIN: `[{"estado": 1, "cantidad": 3}, ...]`. `OrdenRepository.cantidadPorEstado` es un JPQL con `GROUP BY o.estado` que arma `CantidadPorEstadoResponse`; `OrdenBusiness.resumenPorEstado` completa con 0 los estados sin órdenes (no aparecen en el `GROUP BY`), así el front recibe siempre los cuatro. Se descartó pedir el listado cuatro veces (una por estado, leyendo `totalElements`): son cuatro consultas para un dato que la base resuelve en una. Swagger y Postman (`2 · Consultas`, "4 Resumen por estado").
- **Inicio en vivo:** escucha `/topic/ordenes` y vuelve a pedir el resumen y las últimas solo si llegó una orden nueva para la pantalla o una cambió de estado (`features/inicio/cambios.ts`, con tests). Una lectura más de una orden en carga no cambia las cantidades, así que no se pide nada; la espera de 1 s junta varios avisos en un pedido. Al reconectar el WebSocket vuelve a pedir todo.
- **Alarmas: toda la fila abre la orden**, como en el monitor (también con Enter). El número de orden deja de ser un enlace azul. El botón **Aceptar** frena el click (`stopPropagation`) para no abrir la orden. El detalle se abre con `state: { desdeMonitor: true }`, así "Volver" regresa a la pantalla de la que se vino (monitor, alarmas o inicio) con sus filtros.
- **Imprimir o guardar en PDF la conciliación:** botón en la tarjeta de conciliación (detalle, estado 4). Usa el diálogo de impresión del navegador (`window.print()`), donde se puede elegir "Guardar como PDF": no hace falta una librería de PDF. Se copia la tarjeta a un contenedor suelto en el `body` (`#impresion`) y, con la clase `imprimiendo`, `@media print` en `styles.scss` oculta el resto de la app en la hoja. La copia suma un encabezado que solo se ve impreso: orden, cliente, producto, camión, chofer, fecha del pesaje final y fecha de emisión. El título de la pestaña cambia a "Conciliacion orden N" mientras se imprime, porque es el nombre que el navegador propone para el PDF. Se descartó imprimir la página entera (salen el menú, los gráficos y el resto del detalle) y generar el PDF en el back (otra dependencia para algo que el navegador ya hace).
- **Design tokens** (`styles.scss` del front): los colores de la marca, de los estados, de las alarmas y de los gráficos, más los espacios y los radios, son variables CSS `--gl-*` en un solo lugar. Las pantallas usan esas variables o las `--mat-sys-*` del theme de Material, nunca un color escrito a mano. Los gráficos leen el color con `colorDelTema` (`shared/tema`), porque Chart.js dibuja en un canvas y necesita el valor ya resuelto. Así un cambio de color (o un modo oscuro más adelante) se hace en un archivo.
- **Skeleton loading** (`shared/skeleton`, componente `app-skeleton`): bloques grises con brillo con la forma de lo que va a aparecer, en el inicio (tarjetas y últimas órdenes), el monitor y las alarmas (filas de la tabla), el detalle (tarjetas y gráfico), la conciliación y las alarmas de la orden. Se muestra **solo en la primera carga** (`isLoading() && !hasValue()`): las recargas por WebSocket o por Actualizar conservan los datos y muestran la barra de progreso, si no la pantalla titilaría. Se prefirió al spinner porque la pantalla ya tiene su estructura mientras carga y se percibe más rápida. Es CSS propio (sin librería) y respeta `prefers-reduced-motion`.
- **Tarjeta de métrica reutilizable** (`shared/tarjeta-metrica`, `app-tarjeta-metrica`): número, título, ícono, color y link. La usan las cinco tarjetas del inicio; con el valor en `null` muestra el skeleton del número.
- **Página Dev** (`/dev`, solo ADMIN con `adminGuard`, ítem "Dev" en el menú): simula una demora de 1 a 5 s en los pedidos o un error 500 del servidor, para mostrar el skeleton y los mensajes de error sin tocar el backend. Lo aplica `simulacionInterceptor` (último en la cadena, así el 500 simulado pasa por el `errorInterceptor` como uno real). Se guarda en el `localStorage` del navegador (`gaslogix.simulacion`), no afecta al login ni a otros usuarios (solo actúa con un ADMIN logueado) y, mientras esté activa, el header muestra el aviso "Simulación". Se descartó depender solo de las DevTools del navegador (Network → Slow 3G): sirve para la demora pero no para el error, y es menos cómodo para mostrar en vivo.
- **Monitor sin scroll horizontal en notebook:** las 12 columnas no entraban (a 1536 px sobraban 118 px). Se bajó el relleno de las celdas de 16 a 8 px por lado (los bordes conservan 16) y los títulos con unidad pueden ir en dos renglones ("Carga actual / (kg)"). Ahora entra entera desde ~1366 px de ancho; en pantallas más chicas sigue el scroll horizontal.
- **Por qué Angular Material** (criterios de la clase de UI profesional): es la implementación de Angular del mismo Design System que Material UI (React) y Vuetify (Vue), la mantiene el equipo de Angular, trae accesibilidad (teclado, foco, ARIA) y responsive, y un solo theme para toda la app. No se mezcla con otra librería visual (Bootstrap, Tailwind, PrimeNG) para no tener dos sistemas de colores y de grilla. Componentes reutilizados: tabla con paginador y orden, tarjetas, diálogo, snackbar (toasts), menú lateral, pestañas y los propios `app-skeleton` y `app-tarjeta-metrica`.
- **Pendiente:** el menú lateral (`mat-sidenav`, `mat-list` y `BreakpointObserver`) va en el bundle inicial: pasó de ~581 kB a ~701 kB con lo de esta sección (aviso de presupuesto de 500 kB de `angular.json`, el build funciona). Sigue pendiente decidir en grupo si se sube el presupuesto.

## Mejoras del frontend · Página 404 y aviso sonoro de alarmas (Sebastián Caparroz)

### Decisiones

- **Página 404** (`features/no-encontrada`, repo del front): una dirección que no corresponde a ninguna pantalla muestra "Página no encontrada" con la dirección pedida, un botón al inicio y otro para volver. Antes el `'**'` redirigía al inicio sin avisar. La ruta `'**'` va como hija de la ruta con `authGuard`: se ve dentro de la app (con el menú) y, sin sesión, lleva al login como el resto.
- **Aviso sonoro de alarma** (`core/alarmas/aviso-sonoro.service.ts`): cuando llega una alarma nueva por `/topic/alarmas`, además del toast suenan dos tonos cortos. Se generan con la Web Audio API del navegador (sin archivo de audio). Arranca activado; el botón del header (íconos `volume_up` / `volume_off`, igual que el resto de los botones) lo silencia y la elección se guarda en el navegador (`gaslogix.sonido-alarmas`). Al activarlo suena una vez, para probarlo.
- **Notificación del sistema:** si la pestaña está en segundo plano, la alarma también aparece como notificación del navegador. El permiso se pide una sola vez, desde un click (al ingresar o al activar el sonido), porque los navegadores no muestran el pedido sin una acción del usuario. Si se rechaza, solo queda el sonido y el toast.
- **Limitación conocida:** los navegadores no dejan sonar una página hasta que el usuario hizo algo en ella. Después de un F5 sin tocar nada, el primer aviso puede no sonar (el toast aparece igual).
- **Toasts de aviso e info** en el `Notificador` (además de error y éxito), cada uno con su color de los design tokens. El de éxito, que usaba el color por defecto, pasa a verde.

## Mejoras · Configuración de la alarma desde el front (Sebastián Caparroz)

**Cambia una decisión anterior:** en el Final 07 el umbral y los destinatarios se configuraban en `application.properties` con variables de entorno, y cambiarlos requería editar el `.env` y reiniciar. Ahora se guardan en la base y los cambia el ADMIN desde la pantalla **Configuración**. Las variables `ALARMA_TEMPERATURA_UMBRAL` y `ALARMA_MAIL_DESTINATARIOS` siguen existiendo, pero solo como **valores iniciales**. El servidor de mail (`MAIL_HOST`, `MAIL_USERNAME`, `MAIL_PASSWORD`) sigue en el `.env`: es un secreto y no se puede ver ni cambiar desde la web.

### Decisiones

- **Tabla `configuracion_alarma`** con una sola fila: `umbral_temperatura`, `destinatarios` (mails separados por coma), `id_usuario_modificacion` y `fecha_modificacion`. Se guarda **solo el último cambio** (quién y cuándo): alcanza para la consigna y es lo más simple. No hay fila en `data.sql`: la primera vez que se necesita, `ConfiguracionAlarmaBusiness` la crea con los valores de `application.properties`, así la variable de entorno del compose sigue valiendo para el arranque.
- **`GET /api/v1/configuracion/alarma`** (OPERADOR y ADMIN) y **`PUT`** (solo ADMIN, `@PreAuthorize`). El `PUT` registra el usuario con `getUserLogged()` y valida (400): umbral obligatorio, entre -50 y 150 °C y con hasta 2 decimales; hasta 10 destinatarios con formato de mail. Los mails se guardan en minúsculas y sin repetidos. La lista puede ir vacía: no se manda mail, pero la alarma se crea igual.
- **En memoria, no en cada lectura:** llega una lectura por segundo y la configuración casi nunca cambia, así que `ConfiguracionAlarmaBusiness.load()` la lee de la base una sola vez y la guarda en un atributo; `update()` la reemplaza al guardar. Es el mismo criterio que la corrección del profe sobre `detalle_carga`: no consultar la base en cada lectura. La primera carga es `synchronized` para que dos lecturas simultáneas no creen dos filas.
- **`AlarmaBusiness.evaluarLectura` y `MailAlarmas`** leen el umbral y los destinatarios de esa configuración en lugar de `@Value`. Un cambio vale **desde la lectura siguiente**. Las **alarmas pendientes no cambian**: se dispararon con el umbral de ese momento y guardan la temperatura que las causó.
- **Front:** pantalla `/configuracion`, en el menú para los dos roles. El operador la ve en **solo lectura** (formulario deshabilitado y un aviso); el admin la edita. Es un formulario reactivo que aplica lo de la clase de formularios profesionales:
  - validación mientras se escribe y al guardar, con el mensaje debajo de cada campo; los mails se cargan como chips (Enter, coma o pegando varios juntos) y se validan al agregarlos;
  - los 400 del back se muestran debajo del campo al que se refieren; los demás errores, arriba del formulario;
  - skeleton mientras carga (nunca un formulario vacío) y estado de error con "Reintentar";
  - "Guardar" deshabilitado sin cambios o mientras se guarda (con spinner), para evitar el doble envío; "Descartar cambios" vuelve a lo guardado;
  - **cambios sin guardar:** el guard `cambiosSinGuardarGuard` (`CanDeactivate`) pregunta con un diálogo propio antes de salir de la pantalla, y `beforeunload` avisa si se recarga o se cierra la pestaña. El diálogo se carga recién cuando hace falta (import dinámico) para no sumarlo a la carga inicial. Si la sesión ya se cerró, deja salir sin preguntar.
- **Reutilizables para el simulador (etapa 3):** el diálogo `Confirmacion`, el guard de cambios sin guardar y los validadores (`FORMATO_MAIL`, `maximoDecimales`).

### Hay que recrear la base

`schema.sql` suma la tabla `configuracion_alarma`. Con `ddl-auto=validate`, el backend no arranca hasta recrear la base (`docker compose down -v` y `up`) o crear la tabla a mano con el `CREATE TABLE` de `schema.sql`.

### Postman

Carpeta **5 · Configuración de la alarma**: consulta con el operador, cambio con el admin (deja los mismos destinatarios que había, para no borrar los de la demo), 403 con el operador y los 400 de mail inválido y umbral fuera de rango.


## Mejoras del frontend · Simulador del recorrido (Sebastián Caparroz)

### Decisiones

- **Pantalla `/simulador`, solo para el ADMIN** (`adminGuard` y el ítem del menú solo con ese rol). Lleva una orden por los cinco puntos del circuito desde la web: recepción (SAP), pesaje inicial (balanza), contraseña de activación y lecturas (sistema de carga), cierre y pesaje final con la conciliación. Sirve para mostrar el circuito completo en la demo sin abrir Postman. **No hay cambios en el backend:** el admin ya podía usar todos los endpoints.
- **Usa la API real, en los dos entornos (local y VM):** lo que crea son órdenes de verdad, que ven el monitor y el inicio de todos los usuarios, y una temperatura alta dispara una alarma real, con su mail. Por eso la pantalla lo avisa arriba de todo. Se decidió mostrarlo también en la VM para poder hacer la demo desde producción.
- **Un paso a la vez (`mat-stepper` lineal):** cada paso se habilita cuando el back confirma el anterior y no se puede volver atrás, igual que los estados de la orden. Cada paso muestra el resultado en su título (número, tara, preset, kg cargados) y los errores del back en el mismo paso.
- **Recepción con formulario reactivo** (componente `Recepcion`, que no conoce la API: valida y emite la orden):
  - mismas reglas que el back, para avisar antes de enviar: el camión necesita código externo o patente y el chofer código externo o documento (validador cruzado `alMenosUno`), al menos una cisterna con nombre y capacidad;
  - las cisternas son filas dinámicas (`FormArray`): agregar y quitar, entre 1 y 6;
  - "Datos de ejemplo" completa una orden con un número tomado de la hora (no se repite) y siempre los mismos códigos externos, para que SAP sincronice el camión, el chofer, el cliente y el producto en lugar de crear otros;
  - el 409 de orden repetida aparece debajo del número; el resto de los errores, arriba del formulario.
- **Lecturas:** de a una o automáticas, una por segundo, hasta llegar al preset (ahí el sistema de carga corta la bomba). La masa siempre crece y nunca pasa el preset; la temperatura y el caudal varían un poco para que los gráficos del detalle no sean una línea recta. El botón "Temperatura alta" pone la próxima lectura 5 °C por encima del umbral configurado, para ver la alarma. Se muestran las últimas 5 lecturas y cuántas se guardaron en el detalle según la frecuencia.
- **Pesaje final sugerido:** tara + lo cargado + 100 kg, como el ejemplo de la consigna (diferencia de 100 kg entre balanza y caudalímetro). Al terminar se ve la conciliación (el mismo componente del detalle, con su impresión) y un link a la orden.
- **La contraseña incorrecta no cierra la sesión:** el back responde 401 cuando la contraseña de activación no coincide, y el `authInterceptor` cerraba la sesión ante cualquier 401. Ahora ese pedido lleva el contexto `EL_401_NO_ES_DE_SESION` (como `SIN_NOTIFICAR_ERROR`) y el interceptor lo deja pasar: el error se muestra en el paso.
- **Salir a mitad del recorrido:** el guard de cambios sin guardar pregunta antes de salir. El aviso ahora acepta textos propios por pantalla (`avisoAlSalir()`): en el simulador explica que la orden queda en el estado al que llegó y que el recorrido no se puede retomar desde ahí.

## Mejoras del frontend · Modo oscuro y tablas como tarjetas en el celular (Sebastián Caparroz)

### Decisiones

- **Modo oscuro con un botón en el header** (íconos `light_mode` / `dark_mode`, como el resto de los botones). La primera vez sigue la preferencia del sistema operativo; cuando el usuario elige, se recuerda en el navegador (`gaslogix.tema`). Lo maneja `TemaService` (`core/tema`), que pone la clase `tema-oscuro` en `<html>`.
- **Se apoya en los design tokens:** el theme de Material ya define sus colores con `light-dark()`, así que cambia solo con `color-scheme: dark`. Los tokens propios (`--gl-*`: estados, alarmas, gráficos, brillo del skeleton) se redefinen en un único bloque `html.tema-oscuro` de `styles.scss`. Ninguna pantalla tiene colores propios del modo oscuro: es el beneficio de haber centralizado los colores antes.
- **Sin destello claro al cargar:** un script corto en `index.html` pone la clase antes de que arranque Angular, con la misma regla que `TemaService`.
- **Gráficos:** Chart.js dibuja en un canvas y no entiende variables de CSS ni `light-dark()`, así que `colorDelTema` le pasa el color ya resuelto por el navegador. Las series, los textos de los ejes, la leyenda y la grilla se recalculan cuando cambia el tema, y el gráfico se redibuja solo.
- **La impresión sale siempre en claro:** el bloque oscuro está dentro de `@media screen`, así que la conciliación impresa o en PDF no gasta tinta ni cambia según el tema de quien imprime.
- **Tablas como tarjetas en el celular (menos de 600 px):** el monitor y las alarmas usan la clase global `tabla-tarjetas`. Se oculta el encabezado, cada fila pasa a ser una tarjeta de dos columnas y cada dato muestra su título, que sale del atributo `data-etiqueta` de la celda. Es solo CSS: la tabla, el paginador y el click en la fila siguen iguales. En el celular no se puede ordenar tocando el encabezado (queda oculto); los filtros sí están.
- **Header en el celular:** con el botón nuevo no entraba todo, así que el indicador de conexión muestra solo el punto verde o gris; el texto sigue en el tooltip y para el lector de pantalla.

## Mejoras · Colección de Postman automática (Mirko Bubica)

### Decisiones

- **Login automático a nivel colección:** un script previo de la colección corre antes de cada request. Si falta alguno de los tres tokens, venció (se renuevan a las 7 h; duran 8) o es de otro servidor (`urlBase` distinta, por ejemplo la PC y la VM), loguea a los tres usuarios de prueba con `pm.sendRequest` y guarda los tokens en el entorno. Si un request responde 401, el próximo vuelve a loguear. Así cualquier request se manda con Send sin correr antes los login; la carpeta `0 · Login` queda para mostrarlo.
- **Datos encadenados en `1 · Orden`, `2 · Consultas` y `3 · Alarmas`** (antes con la orden 1001 y la contraseña 12345 escritas a mano): la recepción arma un número de orden nuevo en cada envío (mes, día, hora, minuto y segundo; nunca da 409) y lo guarda en `numeroOrden`; el pesaje inicial guarda la contraseña y la tara; cada lectura suma 500 kg a la última aceptada (la masa no puede bajar); el pesaje final se calcula como tara + kilos cargados + 60. Variables propias, separadas de las de la demo.
- **Demo partida entre la app y Newman:** `a · Preparar orden` se corre con Run desde la app (el Runner sin archivo de datos está en el plan gratuito) y Newman sigue con `b · Carga continua (Newman)` y `c · Cierre y conciliación`. El primer paso de `b`, **Buscar la orden preparada**, toma la más nueva en estado 2 sin lecturas; se saltea si la corrida ya tiene orden (comando único o `--env-var numeroOrdenDemo=<número>`). Sin orden, las lecturas y el cierre se saltean y la corrida falla enseguida con un test que lo explica.
- Se corrigió el test de `3 · Alarmas → 1 Lectura con temperatura alta`, que leía `ultimaTemperatura` (la respuesta trae `temperatura`).

### Impacto en otros tickets

- **Final 10 (VM):** los tokens de la PC no sirven en la VM (otro `JWT_SECRET`); al cambiar `urlBase`, el script vuelve a loguear solo.
- **Final 12:** el guion de `docs/demo.md` tiene las dos formas de correr la demo.
