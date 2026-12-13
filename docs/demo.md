# Demo: circuito completo de una orden

Simula una carga de 1 minuto con Newman (Postman por línea de comandos) mientras el front muestra todo en tiempo real: la carga
avanzando, el ETA, la alarma de temperatura (aviso, contador y mail) y la conciliación final.

## Qué se usa

| Archivo | Para qué |
| --- | --- |
| `postman/GasLogix.postman_collection.json` | Carpeta **4 · Demo**: el circuito completo, con los pasos encadenados (cada request guarda en el entorno lo que usa el siguiente) |
| `postman/GasLogix.postman_environment.json` | Entorno **GasLogix manual**: `urlBase`, los usuarios de prueba y las variables que completan los login y la demo |
| `postman/simulacion-carga.json` | 60 lecturas, una por segundo: la masa llega a 10.000 kg (el preset) y la temperatura supera los 50 °C dos veces |
| `postman/generar-simulacion.js` | Genera el archivo anterior: `node generar-simulacion.js [lecturas] [preset] [umbral]` desde `postman/` |

**Las lecturas:** la masa arranca lento, va pareja y frena al final; el caudal es coherente con la masa, así el ETA
baja hasta 0. La carga dura 1 minuto (mucho más rápido que una real, para la presentación). La temperatura ronda
los 18 °C y pasa los 50 °C en las lecturas 16 a 19 (segundo ~16) y 46 a 49 (segundo ~46).

**Cómo corre sola:** con el archivo de datos, el Runner repite la carpeta una vez por lectura (60 vueltas). Cada
request decide en qué vuelta actúa: `a · Preparar orden` (login, recepción, pesaje inicial, contraseña) solo en la
primera, `b · Lecturas` en todas y `c · Cierre y conciliación` solo en la última (`pm.info.iteration` y
`pm.execution.skipRequest()`). La lectura espera 1 s antes de mandarse; por eso el Runner va sin Delay (el Delay
también se aplicaría a los pasos salteados).

## Antes de la presentación

1. Base y backend con Docker (desde `infra/`, con el `.env` completo, incluido el mail):
   `docker compose down -v` y `docker compose up -d --build`. El `down -v` deja la base vacía.
2. Front: `npm start` en el repo del front (`http://localhost:4200`, manda `/api` y el WebSocket al backend del
   paso 1) y entrar con `operador`.
3. Postman (para los endpoints de a uno): importar la colección y el entorno y elegir el entorno **GasLogix manual**.
   Si ya existía un entorno con ese nombre, borrar el viejo: Postman crea otro en lugar de reemplazarlo.

## Automático (un solo comando)

La carga se corre con **Newman** (Postman por línea de comandos), desde la raíz del repo; necesita Node:

```bash
npx newman run postman/GasLogix.postman_collection.json -e postman/GasLogix.postman_environment.json --folder "4 · Demo" -d postman/simulacion-carga.json
```

Dura algo más de 1 minuto y termina con la conciliación (esperado: 60 iteraciones, 68 requests, 72 assertions, 0
fallidas). El Runner de la app de Postman hace lo mismo (carpeta **4 · Demo** → Run → archivo de datos, sin Delay),
pero en el plan gratuito no permite usar un archivo de datos.

La app de Postman queda para probar los endpoints de a uno (carpetas 0 a 3) y para mostrar cada paso de la demo
(abajo). No conviene empezar una orden en la app y seguirla con Newman: cada uno guarda los tokens y el número de
orden en su propio entorno.

Mientras corre, en el front:

| Momento | Qué mostrar |
| --- | --- |
| Inicio | La orden aparece sola en el monitor y pasa de estado 1 a 2 |
| Durante la carga | Monitor y detalle: carga, temperatura, densidad, caudal, ETA y tiempo transcurrido en vivo; los gráficos suman un punto por segundo |
| Segundo ~16 | Aviso de alarma, contador del header en 1, fila de la orden en rojo y mail al grupo. Las lecturas calientes siguientes **no** crean otra alarma |
| Cuando la temperatura vuelve a ~18 °C (antes del segundo ~45) | Aceptar la alarma desde el front, con una observación: contador en 0; en `/alarmas` y en el detalle se ve quién, cuándo y la observación |
| Segundo ~46 | Alarma nueva: después de aceptarla, la orden puede volver a avisar. Conviene aceptarla cuando la temperatura vuelve a ~18 °C: si se acepta mientras sigue alta, la lectura siguiente crea otra alarma |
| Final | Estado 3 y después 4, con la conciliación en el detalle: neto 10.060 kg, cargado 10.000 kg, diferencia 60 kg y los promedios |

## Paso a paso (para explicar cada request)

Cada request de **4 · Demo** también se puede mandar a mano con **Send** desde la app, para mostrar qué hace cada
uno: los dos login, **1 Recepción** (201), **2 Pesaje inicial** (200; la contraseña queda en `passwordDemo`) y
**3 Validar contraseña** (200, preset 10.000). La lectura necesita los valores del archivo de datos: la carga se
muestra con el comando de Newman.

## La base

Desde `infra/`: `docker compose exec db mysql -u gaslogix -p gaslogix` → tablas `orden`, `detalle_carga` (una
lectura cada 10 s), `alarma` y `orden_estado_log` (quién hizo cada paso).

Para ensayar otra vez no hace falta recrear la base: la recepción usa un número de orden nuevo en cada corrida
(mes, día, hora, minuto y segundo).
