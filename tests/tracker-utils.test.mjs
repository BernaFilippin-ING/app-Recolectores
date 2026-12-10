import test from 'node:test';
import assert from 'node:assert/strict';
import {
  normalizarVehiculoId,
  fechaLocalISO,
  horaLocalHHMM,
  formatTiempo,
  calcularDistanciaMetros,
  calcularDistanciaTotalKm,
  calcularTiempoActivoSegundos,
  escapeHtml,
  resolverConfigEmulador,
  debeGuardarPunto,
  evaluarCalidadPunto,
  formatearEstadoBateria,
  evaluarAlertasOperativas,
  escaparCeldaCsv,
  generarCsvRecorridos,
  FLOTA_DEFAULT,
  normalizarConfigFlota,
  obtenerColorCamion,
  horaLocalHHMMSS,
  VELOCIDADES_TIMELINE,
  obtenerEstadoTimeline,
  ordenarPuntosPorTimestamp,
  AUTH_EMULATOR_PORT,
  resolverUrlAuthEmulador,
  validarCredencialesLogin,
  traducirErrorAuth,
  filtrarRecorridosSupervisor,
  CENTRO_MAPA_DEFAULT,
  resolverEstadoRecorridoPorFecha,
  extraerCoordenadasRecorridos,
  extraerMesesConHistorial
} from '../www/js/tracker-utils.js';

test('normalizarVehiculoId elimina acentos y normaliza espacios', () => {
  assert.equal(normalizarVehiculoId('Camión 3'), 'camion_3');
  assert.equal(normalizarVehiculoId('  Camión   Norte #12 '), 'camion_norte_12');
  assert.equal(normalizarVehiculoId(''), 'vehiculo_desconocido');
  assert.equal(normalizarVehiculoId(null), 'vehiculo_desconocido');
});

test('fechaLocalISO y horaLocalHHMM usan hora local y no UTC', () => {
  const localLateNight = new Date(2026, 6, 15, 22, 45, 0); // 22:45 hora local
  assert.equal(fechaLocalISO(localLateNight), '2026-07-15');
  assert.equal(horaLocalHHMM(localLateNight), '22:45');
});

test('formatTiempo formatea segundos, maneja negativos y valores nulos', () => {
  assert.equal(formatTiempo(null), '--:--');
  assert.equal(formatTiempo(undefined), '--:--');
  assert.equal(formatTiempo(Number.NaN), '--:--');
  assert.equal(formatTiempo(-5), '00:00');
  assert.equal(formatTiempo(65), '01:05');
  assert.equal(formatTiempo(3661), '01:01:01');
});

test('calcularDistanciaMetros y calcularDistanciaTotalKm ordenan por ts y calculan Haversine', () => {
  const p1 = { lat: -37.3217, lng: -59.1332, ts: 1000 };
  const p2 = { lat: -37.3127, lng: -59.1332, ts: 2000 }; // ~1 km al norte
  const distM = calcularDistanciaMetros(p1.lat, p1.lng, p2.lat, p2.lng);
  assert.ok(distM > 990 && distM < 1010, `distancia esperada ~1000m, fue ${distM}`);

  // Aunque vengan desordenados en el array, ordenar por ts da el mismo recorrido (~1 km)
  const p3 = { lat: -37.3127, lng: -59.1219, ts: 3000 }; // ~1 km al este
  const km = calcularDistanciaTotalKm([p3, p1, p2]);
  assert.ok(km > 1.9 && km < 2.1, `km esperados ~2.0, fue ${km}`);
  assert.equal(calcularDistanciaTotalKm([p1]), 0);
});

test('calcularTiempoActivoSegundos descuenta multiples pausas y pausa abierta', () => {
  const inicio = 100000;
  // Transcurrieron 60s, hubo 15s pausados antes y lleva 10s en pausa actual => 35s activos
  const seg = calcularTiempoActivoSegundos({
    inicioTimestamp: inicio,
    tiempoPausadoMs: 15000,
    pausaInicioTimestamp: inicio + 50000,
    ahora: inicio + 60000
  });
  assert.equal(seg, 35);
});

test('escapeHtml neutraliza payloads XSS', () => {
  assert.equal(
    escapeHtml(`<img src=x onerror="alert('xss')"> & 'test'`),
    '&lt;img src=x onerror=&quot;alert(&#39;xss&#39;)&quot;&gt; &amp; &#39;test&#39;'
  );
});

test('resolverConfigEmulador nunca usa localhost emulator por defecto en Capacitor nativo', () => {
  assert.deepEqual(
    resolverConfigEmulador({ hostname: 'localhost', protocol: 'https:', isNative: true }),
    { useEmulator: false, host: null, port: null }
  );
  assert.deepEqual(
    resolverConfigEmulador({ hostname: 'localhost', protocol: 'http:', isNative: false }),
    { useEmulator: true, host: 'localhost', port: 8080 }
  );
  assert.deepEqual(
    resolverConfigEmulador({ hostname: 'recorrido-recolectores.web.app', protocol: 'https:', isNative: false }),
    { useEmulator: false, host: null, port: null }
  );
  assert.deepEqual(
    resolverConfigEmulador({ hostname: 'localhost', protocol: 'https:', isNative: true, search: '?emulator=1' }),
    { useEmulator: true, host: '10.0.2.2', port: 8080 }
  );
  assert.deepEqual(
    resolverConfigEmulador({ hostname: 'localhost', protocol: 'http:', isNative: false, search: '?prod=1' }),
    { useEmulator: false, host: null, port: null }
  );
});

test('debeGuardarPunto aplica filtro de inmovilidad >= 5 metros', () => {
  const base = { lat: -37.3217, lng: -59.1332 };
  const muyCerca = { lat: -37.32171, lng: -59.13321 }; // ~1.4m
  const lejos = { lat: -37.3216, lng: -59.1332 }; // ~11.1m
  assert.equal(debeGuardarPunto(null, base, 5), true);
  assert.equal(debeGuardarPunto(base, muyCerca, 5), false);
  assert.equal(debeGuardarPunto(base, lejos, 5), true);
});

test('ordenarPuntosPorTimestamp ordena sin mutar el array original', () => {
  const orig = [{ ts: 30 }, { ts: 10 }, { ts: 20 }];
  const sorted = ordenarPuntosPorTimestamp(orig);
  assert.deepEqual(sorted.map((p) => p.ts), [10, 20, 30]);
  assert.deepEqual(orig.map((p) => p.ts), [30, 10, 20]);
});

test('evaluarCalidadPunto filtra ruido por precisión, inmovilidad y velocidad irreal', () => {
  const base = { lat: -37.3217, lng: -59.1332, accuracy: 8, ts: 1000000 };

  assert.equal(
    evaluarCalidadPunto(base, { lat: 999, lng: -59.13, accuracy: 5, ts: 1005000 }).motivo,
    'INVALID_COORDS'
  );
  assert.equal(
    evaluarCalidadPunto(base, { lat: -37.3216, lng: -59.1332, accuracy: 65, ts: 1005000 }).motivo,
    'LOW_ACCURACY'
  );
  assert.equal(
    evaluarCalidadPunto(base, { lat: -37.32171, lng: -59.13321, accuracy: 6, ts: 1005000 }).motivo,
    'IMMOVABLE'
  );
  // ~500m en 2 segundos (~900 km/h) => salto irreal
  assert.equal(
    evaluarCalidadPunto(base, { lat: -37.3172, lng: -59.1332, accuracy: 8, ts: 1002000 }).motivo,
    'UNREALISTIC_SPEED'
  );

  // ~22m en 5 segundos con buena precisión => aceptado
  const ok = evaluarCalidadPunto(base, { lat: -37.3215, lng: -59.1332, accuracy: 8, ts: 1005000 });
  assert.equal(ok.aceptado, true);
  assert.equal(ok.motivo, 'ACCEPTED');
});

test('formatearEstadoBateria clasifica porcentajes y carga', () => {
  assert.deepEqual(formatearEstadoBateria(85, false), { texto: '85%', nivelClase: 'ok' });
  assert.deepEqual(formatearEstadoBateria(20, true), { texto: '20% ⚡', nivelClase: 'baja' });
  assert.deepEqual(formatearEstadoBateria(10, false), { texto: '10%', nivelClase: 'critica' });
  assert.deepEqual(formatearEstadoBateria(-1, false), { texto: '--', nivelClase: 'desconocida' });
  assert.deepEqual(formatearEstadoBateria(null, false), { texto: '--', nivelClase: 'desconocida' });
});

test('evaluarAlertasOperativas detecta sin señal, parada prolongada y omite turnos no activos', () => {
  const ahora = 1700001000000;

  // Sin alertas cuando reportó hace 1 min y se está moviendo
  const activoOk = evaluarAlertasOperativas({
    estado: 'activo',
    ultimaUbicacion: { lat: -37.3210, lng: -59.1325, ts: ahora - 60_000 },
    puntos: [
      { lat: -37.3250, lng: -59.1332, ts: ahora - 15 * 60_000 },
      { lat: -37.3210, lng: -59.1325, ts: ahora - 60_000 }
    ]
  }, { ahora });
  assert.equal(activoOk.sinSenal, false);
  assert.equal(activoOk.paradaProlongada, false);
  assert.equal(activoOk.alertas.length, 0);

  // Sin señal >= 5 min
  const sinSenalRes = evaluarAlertasOperativas({
    estado: 'activo',
    ultimaUbicacion: { lat: -37.3210, lng: -59.1325, ts: ahora - 7 * 60_000 },
    puntos: []
  }, { ahora });
  assert.equal(sinSenalRes.sinSenal, true);
  assert.equal(sinSenalRes.minutosSinSenal, 7);

  // Parada prolongada >= 10 min dentro de 25m
  const paradoRes = evaluarAlertasOperativas({
    estado: 'activo',
    ultimaUbicacion: { lat: -37.3217, lng: -59.1332, ts: ahora - 30_000 },
    puntos: [
      { lat: -37.3250, lng: -59.1332, ts: ahora - 25 * 60_000 },
      { lat: -37.3217, lng: -59.1332, ts: ahora - 12 * 60_000 },
      { lat: -37.32172, lng: -59.13321, ts: ahora - 30_000 }
    ]
  }, { ahora });
  assert.equal(paradoRes.paradaProlongada, true);
  assert.ok(paradoRes.minutosParado >= 12);

  // Pausado o finalizado no generan alertas
  const pausadoRes = evaluarAlertasOperativas({
    estado: 'pausado',
    ultimaUbicacion: { lat: -37.3217, lng: -59.1332, ts: ahora - 30 * 60_000 },
    puntos: []
  }, { ahora });
  assert.equal(pausadoRes.alertas.length, 0);
});

test('escaparCeldaCsv y generarCsvRecorridos protegen fórmulas, incluyen BOM y cuentan incidencias', () => {
  assert.equal(escaparCeldaCsv('=HYPERLINK("http://evil")'), `"'=HYPERLINK(""http://evil"")"`);
  assert.equal(escaparCeldaCsv('--:--'), '--:--');
  assert.equal(escaparCeldaCsv('Zona, "Norte"'), '"Zona, ""Norte"""');

  const csv = generarCsvRecorridos(
    [{
      id: 'rec_1',
      fecha: '2026-12-05',
      camion: 'Camión 3',
      zona: 'Zona Norte',
      chofer: 'Juan, Pérez',
      estado: 'finalizado',
      horaInicio: '08:00',
      horaFin: '10:30',
      duracionSegundos: 9000,
      totalPuntos: 120,
      distanciaKm: 14.5,
      nota: '=SUM(A1:A2)'
    }],
    [
      { id: 'inc_1', recorridoId: 'rec_1', tipo: 'calle_cortada' },
      { id: 'inc_2', recorridoId: 'rec_1', tipo: 'desborde' },
      { id: 'inc_3', recorridoId: 'otro_rec', tipo: 'falla_mecanica' }
    ]
  );

  assert.equal(csv.startsWith('\uFEFF'), true);
  assert.equal(csv.includes('Camión 3'), true);
  assert.equal(csv.includes('"Juan, Pérez"'), true);
  assert.equal(csv.includes('02:30:00,120,14.5,2,\'=SUM(A1:A2)'), true);
});

test('normalizarConfigFlota normaliza, deduplica y aplica fallback', () => {
  const cfg = normalizarConfigFlota({
    camiones: [
      { nombre: ' Camión 6 ', color: '#AA11BB', activo: true },
      { nombre: 'camion 6', color: '#000000', activo: false }, // duplicado por id normalizado
      { nombre: 'Camión 7', color: 'invalido', activo: false },
      '  '
    ],
    zonas: [' Zona Sur ', 'zona sur', 'Zona Rural', '']
  });

  assert.equal(cfg.camiones.length, 2);
  assert.deepEqual(cfg.camiones[0], { nombre: 'Camión 6', color: '#aa11bb', activo: true });
  assert.equal(cfg.camiones[1].nombre, 'Camión 7');
  assert.equal(cfg.camiones[1].activo, false);
  assert.match(cfg.camiones[1].color, /^#[0-9a-f]{6}$/);
  assert.deepEqual(cfg.zonas, ['Zona Sur', 'Zona Rural']);

  const fallback = normalizarConfigFlota(null);
  assert.equal(fallback.camiones.length, FLOTA_DEFAULT.camiones.length);
  assert.deepEqual(fallback.zonas, FLOTA_DEFAULT.zonas);
});

test('obtenerColorCamion busca coincidencia exacta, sin tildes y fallback determinístico', () => {
  const flota = [
    { nombre: 'Camión 3', color: '#9333ea', activo: true }
  ];
  assert.equal(obtenerColorCamion('Camión 3', flota), '#9333ea');
  assert.equal(obtenerColorCamion('camion 3', flota), '#9333ea');
  assert.equal(obtenerColorCamion('', flota), '#6b7280');

  const c1 = obtenerColorCamion('Camión Extra 9', flota);
  const c2 = obtenerColorCamion('Camión Extra 9', flota);
  assert.equal(c1, c2);
  assert.match(c1, /^#[0-9a-f]{6}$/);
});

test('horaLocalHHMMSS y obtenerEstadoTimeline dividen recorrido y calculan hora, km y velocidad', () => {
  const dt = new Date(2026, 11, 7, 9, 5, 3);
  assert.equal(horaLocalHHMMSS(dt), '09:05:03');
  assert.deepEqual(VELOCIDADES_TIMELINE, [1, 2, 4]);

  const insuficiente = obtenerEstadoTimeline([{ lat: -37.32, lng: -59.13, ts: 1000 }], 0);
  assert.equal(insuficiente.disponible, false);

  const t0 = new Date(2026, 11, 7, 8, 0, 0).getTime();
  const puntosDesordenados = [
    { lat: -37.3127, lng: -59.1332, ts: t0 + 120_000, speed: 5 }, // ~1 km al norte en 120s
    { lat: -37.3217, lng: -59.1332, ts: t0, speed: 0 },
    { lat: -37.3172, lng: -59.1332, ts: t0 + 60_000 } // ~0.5 km en 60s -> ~30 km/h
  ];

  const inicio = obtenerEstadoTimeline(puntosDesordenados, 0);
  assert.equal(inicio.disponible, true);
  assert.equal(inicio.indiceActual, 0);
  assert.equal(inicio.puntosRecorridos.length, 1);
  assert.equal(inicio.puntosPendientes.length, 3);
  assert.equal(inicio.distanciaAcumuladaKm, 0);
  assert.equal(inicio.horaActual, '08:00:00');
  assert.equal(inicio.progresoPct, 0);
  assert.equal(inicio.enFinal, false);

  const medio = obtenerEstadoTimeline(puntosDesordenados, 1);
  assert.equal(medio.indiceActual, 1);
  assert.equal(medio.puntosRecorridos.length, 2);
  assert.equal(medio.puntosPendientes.length, 2);
  assert.ok(medio.distanciaAcumuladaKm > 0.45 && medio.distanciaAcumuladaKm < 0.55);
  assert.ok(medio.velocidadKmh >= 28 && medio.velocidadKmh <= 32);
  assert.equal(medio.horaActual, '08:01:00');
  assert.equal(medio.progresoPct, 50);
  assert.equal(medio.enFinal, false);

  const finNull = obtenerEstadoTimeline(puntosDesordenados, null);
  assert.equal(finNull.indiceActual, 2);
  assert.equal(finNull.enFinal, true);
  assert.equal(finNull.puntosPendientes.length, 0);
  assert.equal(finNull.velocidadKmh, 18); // 5 m/s * 3.6
  assert.equal(finNull.progresoPct, 100);

  // Límites fuera de rango
  assert.equal(obtenerEstadoTimeline(puntosDesordenados, -10).indiceActual, 0);
  assert.equal(obtenerEstadoTimeline(puntosDesordenados, 999).indiceActual, 2);
});

test('resolverUrlAuthEmulador, validarCredencialesLogin y traducirErrorAuth validan y traducen correctamente', () => {
  assert.equal(AUTH_EMULATOR_PORT, 9099);
  assert.equal(
    resolverUrlAuthEmulador({ useEmulator: true, host: 'localhost', port: 8080 }),
    'http://localhost:9099'
  );
  assert.equal(
    resolverUrlAuthEmulador({ useEmulator: false, host: null, port: null }),
    null
  );

  assert.deepEqual(validarCredencialesLogin('correo-invalido', '123456'), {
    valido: false,
    email: '',
    mensaje: 'Ingresá un correo electrónico válido.'
  });
  assert.deepEqual(validarCredencialesLogin(' sup@muni.gob.ar ', '123'), {
    valido: false,
    email: 'sup@muni.gob.ar',
    mensaje: 'La contraseña debe tener al menos 6 caracteres.'
  });
  assert.deepEqual(validarCredencialesLogin(' sup@muni.gob.ar ', 'clave123'), {
    valido: true,
    email: 'sup@muni.gob.ar',
    mensaje: ''
  });

  assert.equal(traducirErrorAuth({ code: 'auth/invalid-credential' }), 'Correo o contraseña incorrectos.');
  assert.match(traducirErrorAuth('auth/too-many-requests'), /Demasiados intentos/);
  assert.match(traducirErrorAuth('auth/configuration-not-found'), /Firebase Console/);
  assert.match(traducirErrorAuth('auth/otro-codigo'), /No se pudo iniciar sesión/);
});

test('filtrarRecorridosSupervisor filtra por todos, activos, finalizados y alertas', () => {
  const ahora = 1700001000000;
  const entradas = [
    ['rec_activo_ok', {
      estado: 'activo',
      ultimaUbicacion: { lat: -37.3210, lng: -59.1325, ts: ahora - 30_000 },
      puntos: [
        { lat: -37.3250, lng: -59.1332, ts: ahora - 10 * 60_000 },
        { lat: -37.3210, lng: -59.1325, ts: ahora - 30_000 }
      ]
    }],
    ['rec_pausado', {
      estado: 'pausado',
      ultimaUbicacion: { lat: -37.3217, lng: -59.1332, ts: ahora - 20 * 60_000 },
      puntos: []
    }],
    ['rec_alerta', {
      estado: 'activo',
      ultimaUbicacion: { lat: -37.3217, lng: -59.1332, ts: ahora - 8 * 60_000 },
      puntos: []
    }],
    ['rec_fin', {
      estado: 'finalizado',
      puntos: []
    }]
  ];

  assert.equal(filtrarRecorridosSupervisor(entradas, 'todos', { ahora }).length, 4);
  assert.deepEqual(
    filtrarRecorridosSupervisor(entradas, 'activos', { ahora }).map(([id]) => id),
    ['rec_activo_ok', 'rec_pausado', 'rec_alerta']
  );
  assert.deepEqual(
    filtrarRecorridosSupervisor(entradas, 'finalizados', { ahora }).map(([id]) => id),
    ['rec_fin']
  );
  assert.deepEqual(
    filtrarRecorridosSupervisor(entradas, 'alertas', { ahora }).map(([id]) => id),
    ['rec_alerta']
  );
});

test('utilidades de historial viejo, coordenadas y meses rápidos funcionan correctamente', () => {
  assert.deepEqual(CENTRO_MAPA_DEFAULT, [-36.8927, -60.3225]);

  assert.equal(resolverEstadoRecorridoPorFecha('activo', '2026-04-20', '2026-12-10'), 'finalizado');
  assert.equal(resolverEstadoRecorridoPorFecha('pausado', '2026-07-26', '2026-12-10'), 'finalizado');
  assert.equal(resolverEstadoRecorridoPorFecha('activo', '2026-12-10', '2026-12-10'), 'activo');
  assert.equal(resolverEstadoRecorridoPorFecha('finalizado', '2026-12-10', '2026-12-10'), 'finalizado');

  const sinCoords = extraerCoordenadasRecorridos([{ estado: 'finalizado', puntos: [] }]);
  assert.equal(sinCoords.tieneCoords, false);
  assert.deepEqual(sinCoords.centro, CENTRO_MAPA_DEFAULT);

  const conCoords = extraerCoordenadasRecorridos([
    {
      ultimaUbicacion: { lat: -36.8976, lng: -60.3293 },
      puntos: [
        { lat: -36.9116, lng: -60.3348 },
        { lat: 'invalido', lng: -60.33 }
      ]
    }
  ]);
  assert.equal(conCoords.tieneCoords, true);
  assert.equal(conCoords.totalCoords, 2);
  assert.ok(conCoords.minLat < -36.91 && conCoords.maxLat > -36.90);

  const meses = extraerMesesConHistorial([
    '2026-04-19',
    '2026-04-20',
    '2026-07-26',
    '2026-12-05',
    'fecha_invalida',
    null
  ]);
  assert.deepEqual(meses, [
    { key: '2026-12', anio: 2026, mes: 11 },
    { key: '2026-07', anio: 2026, mes: 6 },
    { key: '2026-04', anio: 2026, mes: 3 }
  ]);
});
