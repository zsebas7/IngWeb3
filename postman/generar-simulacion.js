// Genera postman/simulacion-carga.json: las lecturas del caudalímetro para la demo (una por segundo en el Runner).
//
// Uso (desde la carpeta postman/): node generar-simulacion.js [lecturas] [preset] [umbral]
// Por defecto: 300 lecturas (5 minutos), preset 10000 kg y umbral de temperatura 50 °C.
//
// Siempre da los mismos valores (no usa números al azar), así la demo es igual en cada ensayo:
// - Masa acumulada: crece de forma pareja hasta llegar justo al preset en la última lectura. Arranca más lento
//   (la bomba toma presión) y frena al final (el sistema de carga corta al llegar al preset).
// - Caudal (kg/h): coherente con la masa, para que el ETA del front baje hasta 0. Es más rápido que una carga
//   real a propósito, para que entre en 5 minutos de presentación.
// - Densidad: varía poco, entre 0,53 y 0,55.
// - Temperatura: alrededor de 18 °C y supera el umbral dos veces (cerca del minuto 1:30 y del 3:30): con la
//   primera se ve que la alarma no se repite mientras está pendiente; aceptándola, la segunda vuelve a dispararla.

const fs = require('fs');
const path = require('path');

const lecturas = Number(process.argv[2] ?? 300);
const preset = Number(process.argv[3] ?? 10000);
const umbral = Number(process.argv[4] ?? 50);

// Calores: [desde qué lectura, cuántas lecturas dura]. Escalados a la cantidad de lecturas (en 300: 90 y 210)
const CALORES = [
  [Math.round(lecturas * 0.3), Math.round(lecturas * 0.09)],
  [Math.round(lecturas * 0.7), Math.round(lecturas * 0.09)],
];
const SUBIDA = 15; // lecturas que tarda en llegar al caudal pleno
const BAJADA = 30; // lecturas finales en las que frena

const redondear = (valor, decimales) => Number(valor.toFixed(decimales));

// Kilos por segundo de cada lectura, sin escalar: 1 en régimen, menos al arrancar y al terminar
function ritmo(i) {
  if (i < SUBIDA) {
    return 0.3 + 0.7 * (i / SUBIDA);
  }
  if (i >= lecturas - BAJADA) {
    return 0.25 + 0.75 * ((lecturas - 1 - i) / BAJADA);
  }
  return 1;
}

function temperatura(i) {
  let t = 18 + 0.6 * Math.sin(i / 7);
  for (const [desde, dura] of CALORES) {
    if (i >= desde && i < desde + dura) {
      // Sube y baja en forma de loma: el pico queda 5 °C por encima del umbral
      t += (umbral + 5 - 18) * Math.sin((Math.PI * (i - desde + 1)) / (dura + 1));
    }
  }
  return redondear(t, 2);
}

const ritmos = Array.from({ length: lecturas }, (_, i) => ritmo(i));
const escala = preset / ritmos.reduce((suma, r) => suma + r, 0);

let masa = 0;
const datos = ritmos.map((r, i) => {
  const kilosPorSegundo = r * escala;
  masa = i === lecturas - 1 ? preset : masa + kilosPorSegundo;
  return {
    masaAcumulada: redondear(masa, 2),
    densidad: redondear(0.54 + 0.01 * Math.sin(i / 40), 4),
    temperatura: temperatura(i),
    caudal: redondear(kilosPorSegundo * 3600, 2),
  };
});

const destino = path.join(__dirname, 'simulacion-carga.json');
fs.writeFileSync(destino, JSON.stringify(datos, null, 2) + '\n');
const calientes = datos.filter((d) => d.temperatura > umbral).length;
console.log(`${lecturas} lecturas → ${destino}`);
console.log(`Masa final ${datos.at(-1).masaAcumulada} kg · ${calientes} lecturas por encima de ${umbral} °C`);
