# Demo: circuito completo de una orden

Simula una carga de 5 minutos con el Runner de Postman mientras el front muestra todo en tiempo real: la carga
avanzando, el ETA, la alarma de temperatura (aviso, contador y mail) y la conciliación final.

## Qué se usa

| Archivo | Para qué |
| --- | --- |
| `postman/GasLogix.postman_collection.json` | Carpeta **4 · Demo**: los pasos encadenados (cada request guarda en el entorno lo que usa el siguiente) |
| `postman/GasLogix.postman_environment.json` | Entorno **GasLogix manual**: `urlBase` y las variables que completan los login y la demo |
| `postman/simulacion-carga.json` | 300 lecturas, una por segundo: la masa llega a 10.000 kg (el preset) y la temperatura supera los 50 °C dos veces |
| `postman/generar-simulacion.js` | Genera el archivo anterior: `node generar-simulacion.js [lecturas] [preset] [umbral]` desde `postman/` |

**Las lecturas:** la masa arranca lento, va pareja y frena al final; el caudal es coherente con la masa, así el ETA
baja hasta 0. La carga dura 5 minutos (más rápido que una real, para la presentación). La temperatura ronda los
18 °C y pasa los 50 °C en las lecturas 99 a 107 (minuto 1:39) y 219 a 227 (minuto 3:39).

## Antes de la presentación

1. Base y backend con Docker (desde `infra/`, con el `.env` completo, incluido el mail):
   `docker compose down -v` y `docker compose up -d --build`. El `down -v` deja la base vacía.
2. Front: `npm start` en el repo del front (`http://localhost:4200`, manda `/api` y el WebSocket al backend del
   paso 1) y entrar con `operador`.
3. Postman: importar la colección y el entorno, elegir el entorno **GasLogix manual** y correr los tres login de
   **0 · Login**.

## Paso a paso

| # | En Postman | Qué mostrar en el front |
| --- | --- | --- |
| 1 | **a · Preparar orden → 1 Recepción de la orden** (201) | El monitor muestra la orden nueva en estado 1, sin recargar |
| 2 | **2 Pesaje inicial** (200; la contraseña queda en `passwordDemo`) | La orden pasa a estado 2 |
| 3 | **3 Validar contraseña** (200, preset 10.000) | — (no cambia el estado) |
| 4 | **Runner** sobre **b · Lecturas (Runner)**: Data = `postman/simulacion-carga.json`, Delay = 1000 ms, Run | Monitor y detalle: carga, temperatura, densidad, caudal, ETA y tiempo transcurrido en vivo; los gráficos suman un punto por segundo |
| 5 | (minuto 1:39) la temperatura pasa los 50 °C | Aviso de alarma, contador del header en 1, fila de la orden en rojo. Llega el mail al grupo. Las lecturas calientes siguientes **no** crean otra alarma |
| 6 | Aceptar la alarma desde el front (con una observación), entre los minutos 1:50 y 3:30 | Contador en 0; en `/alarmas` y en el detalle se ve quién, cuándo y la observación |
| 7 | (minuto 3:39) la temperatura vuelve a subir | Se dispara una alarma nueva: después de aceptarla, la orden puede volver a avisar. Conviene aceptarla después del minuto 3:50: si se acepta mientras la temperatura sigue alta, la lectura siguiente crea otra alarma |
| 8 | Al terminar el Runner: **c · Cierre y conciliación → 1 Cierre** (200) | Estado 3; el ETA y el tiempo transcurrido dejan de correr |
| 9 | **2 Pesaje final y conciliación** (200) | Estado 4 y la conciliación en el detalle: neto 10.060 kg, cargado 10.000 kg, diferencia 60 kg y los promedios |
| 10 | **3 Consulta de conciliación** (200) | — |

Para mostrar la base (desde `infra/`): `docker compose exec db mysql -u gaslogix -p gaslogix` → tablas `orden`,
`detalle_carga` (una lectura cada 10 s), `alarma` y `orden_estado_log` (quién hizo cada paso).

Para ensayar otra vez no hace falta recrear la base: la recepción usa un número de orden nuevo en cada corrida
(mes, día, hora, minuto y segundo).

## Sin la app de Postman (Newman)

Los mismos pasos por línea de comandos, desde la raíz del repo (necesita Node). Cada paso guarda el entorno con los
tokens y la orden en un archivo temporal, fuera del repo, para el paso siguiente:

```bash
npx newman run postman/GasLogix.postman_collection.json -e postman/GasLogix.postman_environment.json --folder "0 · Login" --folder "a · Preparar orden" --export-environment ../demo.env.json
npx newman run postman/GasLogix.postman_collection.json -e ../demo.env.json --folder "b · Lecturas (Runner)" -d postman/simulacion-carga.json --delay-request 1000
npx newman run postman/GasLogix.postman_collection.json -e ../demo.env.json --folder "c · Cierre y conciliación"
```
