// Genera postman/simulacion-carga.json: las lecturas del caudalímetro para la demo, una por segundo.
//
// Uso (desde la carpeta postman/): node generar-simulacion.js [lecturas] [preset] [umbral]
// Por defecto: 60 lecturas (1 minuto), preset 10000 kg y umbral de temperatura 50 °C.
//
// Siempre da los mismos valores (no usa números al azar), así la demo es igual en cada ensayo:
// - Masa acumulada: crece de forma pareja hasta llegar justo al preset en la última lectura. Arranca más lento
//   (la bomba toma presión) y frena al final (el sistema de carga corta al llegar al preset).
// - Caudal (kg/h): coherente con la masa, para que el ETA del front baje hasta 0. Es mucho más rápido que una
//   carga real a propósito, para que entre en 1 minuto de presentación.
// - Densidad: varía poco, entre 0,53 y 0,55.
// - Temperatura: alrededor de 18 °C y supera el umbral dos veces (al 25 % y al 75 % de la carga): con la primera
//   se ve que la alarma no se repite mientras está pendiente; aceptándola, la segunda vuelve a dispararla.

const fs = require('fs');
const path = require('path');

const lecturas = Number(process.argv[2] ?? 60);
const preset = Number(process.argv[3] ?? 10000);
const umbral = Number(process.argv[4] ?? 50);

// Calores: [desde qué lectura, cuántas lecturas dura]. Proporcionales a la cantidad de lecturas (en 60: 15 y 45)
const CALORES = [
  [Math.round(lecturas * 0.25), Math.round(lecturas * 0.1)],
  [Math.round(lecturas * 0.75), Math.round(lecturas * 0.1)],
];
const SUBIDA = Math.round(lecturas * 0.05); // lecturas que tarda en llegar al caudal pleno
const BAJADA = Math.round(lecturas * 0.1); // lecturas finales en las que frena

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
      // Sube, se mantiene unas lecturas unos 5 °C por encima del umbral y baja (forma de meseta)
      t += (umbral + 5 - 18) * Math.min(1, 1.6 * Math.sin((Math.PI * (i - desde + 1)) / (dura + 1)));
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
