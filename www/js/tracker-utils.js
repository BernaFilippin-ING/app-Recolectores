/**
 * Utilidades compartidas entre App Chofer, Panel Supervisor y pruebas unitarias.
 */

export function normalizarVehiculoId(camion) {
  if (typeof camion !== 'string' || !camion.trim()) {
    return 'vehiculo_desconocido';
  }
  return camion
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '_')
    .replace(/^_+|_+$/g, '') || 'vehiculo_desconocido';
}

export function fechaLocalISO(date = new Date()) {
  const d = date instanceof Date ? date : new Date(date);
  const year = d.getFullYear();
  const month = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}

export function horaLocalHHMM(date = new Date()) {
  const d = date instanceof Date ? date : new Date(date);
  const hours = String(d.getHours()).padStart(2, '0');
  const minutes = String(d.getMinutes()).padStart(2, '0');
  return `${hours}:${minutes}`;
}

export function horaLocalHHMMSS(date = new Date()) {
  const d = date instanceof Date ? date : new Date(date);
  const hours = String(d.getHours()).padStart(2, '0');
  const minutes = String(d.getMinutes()).padStart(2, '0');
  const seconds = String(d.getSeconds()).padStart(2, '0');
  return `${hours}:${minutes}:${seconds}`;
}

export function formatTiempo(segundos) {
  if (segundos === null || segundos === undefined || Number.isNaN(Number(segundos))) {
    return '--:--';
  }
  const total = Math.max(0, Math.floor(Number(segundos)));
  const horas = Math.floor(total / 3600);
  const mins = Math.floor((total % 3600) / 60);
  const segs = total % 60;

  if (horas > 0) {
    return `${String(horas).padStart(2, '0')}:${String(mins).padStart(2, '0')}:${String(segs).padStart(2, '0')}`;
  }
  return `${String(mins).padStart(2, '0')}:${String(segs).padStart(2, '0')}`;
}

export function calcularDistanciaMetros(lat1, lng1, lat2, lng2) {
  const R = 6371000;
  const toRad = (deg) => (deg * Math.PI) / 180;
  const dLat = toRad(lat2 - lat1);
  const dLng = toRad(lng2 - lng1);
  const a =
    Math.sin(dLat / 2) * Math.sin(dLat / 2) +
    Math.cos(toRad(lat1)) * Math.cos(toRad(lat2)) *
    Math.sin(dLng / 2) * Math.sin(dLng / 2);
  const c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
  return R * c;
}

export function ordenarPuntosPorTimestamp(puntos) {
  if (!Array.isArray(puntos)) return [];
  return [...puntos].sort((a, b) => (a?.ts || 0) - (b?.ts || 0));
}

export function calcularDistanciaTotalKm(puntos) {
  if (!Array.isArray(puntos) || puntos.length < 2) {
    return 0;
  }
  const ordenados = ordenarPuntosPorTimestamp(puntos);
  let totalMetros = 0;
  for (let i = 1; i < ordenados.length; i++) {
    const prev = ordenados[i - 1];
    const curr = ordenados[i];
    if (
      typeof prev?.lat === 'number' && typeof prev?.lng === 'number' &&
      typeof curr?.lat === 'number' && typeof curr?.lng === 'number'
    ) {
      totalMetros += calcularDistanciaMetros(prev.lat, prev.lng, curr.lat, curr.lng);
    }
  }
  return Math.round((totalMetros / 1000) * 100) / 100;
}

export function calcularTiempoActivoSegundos({
  inicioTimestamp,
  tiempoPausadoMs = 0,
  pausaInicioTimestamp = null,
  ahora = Date.now(),
}) {
  if (!inicioTimestamp) return 0;
  const pausaActualMs = pausaInicioTimestamp ? Math.max(0, ahora - pausaInicioTimestamp) : 0;
  const activoMs = Math.max(0, ahora - inicioTimestamp - (tiempoPausadoMs || 0) - pausaActualMs);
  return Math.floor(activoMs / 1000);
}

export function escapeHtml(value) {
  if (value === null || value === undefined) return '';
  return String(value)
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

export function resolverConfigEmulador({
  hostname = '',
  protocol = '',
  search = '',
  isNative = false,
  storageFlag = null,
} = {}) {
  const params = new URLSearchParams(search || '');
  const prodParam = params.get('prod');
  const emuParam = params.get('emulator');

  if (prodParam === '1' || storageFlag === 'false') {
    return { useEmulator: false, host: null, port: null };
  }

  if (emuParam === '1' || storageFlag === 'true') {
    return {
      useEmulator: true,
      host: isNative ? '10.0.2.2' : 'localhost',
      port: 8080,
    };
  }

  if (isNative) {
    return { useEmulator: false, host: null, port: null };
  }

  if (hostname === 'localhost' || hostname === '127.0.0.1') {
    return { useEmulator: true, host: 'localhost', port: 8080 };
  }

  return { useEmulator: false, host: null, port: null };
}

export const GPS_DEFAULTS = {
  minDistanceMeters: 5,
  maxAccuracyMeters: 40,
  maxSpeedMps: 33.33,
  teleportDistanceMeters: 50
};

export function debeGuardarPunto(ultimoPunto, nuevoPunto, distanciaMinMetros = 5) {
  if (!ultimoPunto || typeof ultimoPunto.lat !== 'number' || typeof ultimoPunto.lng !== 'number') {
    return true;
  }
  if (!nuevoPunto || typeof nuevoPunto.lat !== 'number' || typeof nuevoPunto.lng !== 'number') {
    return false;
  }
  return calcularDistanciaMetros(ultimoPunto.lat, ultimoPunto.lng, nuevoPunto.lat, nuevoPunto.lng) >= distanciaMinMetros;
}

export function evaluarCalidadPunto(ultimoPunto, nuevoPunto, opts = {}) {
  const minDistanceMeters = opts.minDistanceMeters ?? GPS_DEFAULTS.minDistanceMeters;
  const maxAccuracyMeters = opts.maxAccuracyMeters ?? GPS_DEFAULTS.maxAccuracyMeters;
  const maxSpeedMps = opts.maxSpeedMps ?? GPS_DEFAULTS.maxSpeedMps;
  const teleportDistanceMeters = opts.teleportDistanceMeters ?? GPS_DEFAULTS.teleportDistanceMeters;

  const lat = nuevoPunto?.lat;
  const lng = nuevoPunto?.lng;
  if (
    typeof lat !== 'number' || typeof lng !== 'number' ||
    !Number.isFinite(lat) || !Number.isFinite(lng) ||
    lat < -90 || lat > 90 || lng < -180 || lng > 180
  ) {
    return { aceptado: false, motivo: 'INVALID_COORDS', distanciaMetros: 0 };
  }

  const accuracy = nuevoPunto?.accuracy ?? nuevoPunto?.precision;
  if (typeof accuracy !== 'number' || !Number.isFinite(accuracy) || accuracy < 0 || accuracy > maxAccuracyMeters) {
    return { aceptado: false, motivo: 'LOW_ACCURACY', distanciaMetros: 0 };
  }

  if (
    ultimoPunto &&
    typeof ultimoPunto.lat === 'number' &&
    typeof ultimoPunto.lng === 'number'
  ) {
    const dist = calcularDistanciaMetros(ultimoPunto.lat, ultimoPunto.lng, lat, lng);
    if (dist < minDistanceMeters) {
      return { aceptado: false, motivo: 'IMMOVABLE', distanciaMetros: dist };
    }
    if (dist > teleportDistanceMeters) {
      const prevTs = ultimoPunto.ts;
      const currTs = nuevoPunto.ts;
      if (typeof prevTs === 'number' && typeof currTs === 'number') {
        const dtSec = (currTs - prevTs) / 1000;
        if (dtSec <= 0 || dist / dtSec > maxSpeedMps) {
          return { aceptado: false, motivo: 'UNREALISTIC_SPEED', distanciaMetros: dist };
        }
      }
    }
    return { aceptado: true, motivo: 'ACCEPTED', distanciaMetros: dist };
  }

  return { aceptado: true, motivo: 'ACCEPTED', distanciaMetros: 0 };
}

export function formatearEstadoBateria(level, charging = false) {
  if (level === null || level === undefined || Number.isNaN(Number(level)) || Number(level) < 0) {
    return { texto: '--', nivelClase: 'desconocida' };
  }
  const pct = Math.max(0, Math.min(100, Math.round(Number(level))));
  const texto = charging ? `${pct}% ⚡` : `${pct}%`;
  let nivelClase = 'ok';
  if (pct <= 15) {
    nivelClase = 'critica';
  } else if (pct <= 25) {
    nivelClase = 'baja';
  }
  return { texto, nivelClase };
}

export const TIPOS_INCIDENCIA = {
  calle_cortada: { label: 'Calle cortada', color: '#dc2626', icono: '🚧' },
  falla_mecanica: { label: 'Falla mecánica', color: '#ea580c', icono: '🔧' },
  desborde: { label: 'Desborde / basural', color: '#ca8a04', icono: '🗑️' },
  descarga_planta: { label: 'Descarga en planta', color: '#2563eb', icono: '🏭' }
};

export function evaluarAlertasOperativas(recorrido, opts = {}) {
  const ahora = opts.ahora ?? Date.now();
  const umbralSinSenalMs = opts.umbralSinSenalMs ?? 5 * 60 * 1000;
  const umbralParadaMs = opts.umbralParadaMs ?? 10 * 60 * 1000;
  const radioParadaMetros = opts.radioParadaMetros ?? 25;

  if (!recorrido || recorrido.estado !== 'activo') {
    return {
      sinSenal: false,
      paradaProlongada: false,
      minutosSinSenal: 0,
      minutosParado: 0,
      alertas: []
    };
  }

  const alertas = [];
  let sinSenal = false;
  let minutosSinSenal = 0;

  const ultimoTs = recorrido.ultimaUbicacion?.ts || recorrido.inicioTimestamp || 0;
  if (ultimoTs > 0 && ahora - ultimoTs >= umbralSinSenalMs) {
    sinSenal = true;
    minutosSinSenal = Math.floor((ahora - ultimoTs) / 60000);
    alertas.push({
      tipo: 'sin_senal',
      severidad: 'critica',
      texto: `Sin señal ${minutosSinSenal} min`
    });
  }

  let paradaProlongada = false;
  let minutosParado = 0;
  const puntos = ordenarPuntosPorTimestamp(recorrido.puntos || []);

  if (puntos.length >= 1) {
    const ultimo = puntos[puntos.length - 1];
    let inicioParadaTs = ultimo.ts || 0;
    let countEstacionario = 1;

    for (let i = puntos.length - 2; i >= 0; i--) {
      const p = puntos[i];
      if (
        typeof p.lat === 'number' && typeof p.lng === 'number' &&
        typeof ultimo.lat === 'number' && typeof ultimo.lng === 'number' &&
        calcularDistanciaMetros(p.lat, p.lng, ultimo.lat, ultimo.lng) <= radioParadaMetros
      ) {
        inicioParadaTs = p.ts || inicioParadaTs;
        countEstacionario++;
      } else {
        break;
      }
    }

    if (inicioParadaTs > 0 && (countEstacionario >= 2 || !sinSenal)) {
      const finParadaTs = sinSenal ? (ultimo.ts || inicioParadaTs) : Math.max(ultimo.ts || 0, ahora);
      const duracionParadoMs = Math.max(0, finParadaTs - inicioParadaTs);
      if (duracionParadoMs >= umbralParadaMs) {
        paradaProlongada = true;
        minutosParado = Math.floor(duracionParadoMs / 60000);
        alertas.push({
          tipo: 'parada_prolongada',
          severidad: 'media',
          texto: `Detenido ${minutosParado} min`
        });
      }
    }
  }

  return { sinSenal, paradaProlongada, minutosSinSenal, minutosParado, alertas };
}

export function escaparCeldaCsv(valor) {
  if (valor === null || valor === undefined) return '';
  let str = String(valor);
  if (/^[=+@]/.test(str) || (/^-/.test(str) && !/^-\d+(\.\d+)?$/.test(str) && str !== '--:--')) {
    str = `'${str}`;
  }
  if (/[",\r\n]/.test(str)) {
    return `"${str.replace(/"/g, '""')}"`;
  }
  return str;
}

export function generarCsvRecorridos(recorridos = [], incidencias = []) {
  const conteoInc = new Map();
  for (const inc of incidencias) {
    if (inc?.recorridoId) {
      conteoInc.set(inc.recorridoId, (conteoInc.get(inc.recorridoId) || 0) + 1);
    }
  }

  const encabezados = [
    'Fecha', 'Camion', 'Zona', 'Chofer', 'Estado',
    'Hora Inicio', 'Hora Fin', 'Duracion',
    'Puntos GPS', 'Distancia Km', 'Incidencias', 'Nota'
  ];
  const filas = [encabezados.map(escaparCeldaCsv).join(',')];

  for (const r of recorridos) {
    const puntosArr = Array.isArray(r.puntos) ? r.puntos : [];
    const totalPuntos = puntosArr.length || r.totalPuntos || 0;
    const distanciaKm = r.distanciaKm !== undefined && r.distanciaKm !== null
      ? r.distanciaKm
      : calcularDistanciaTotalKm(puntosArr);
    const incCount = r.id ? (conteoInc.get(r.id) || 0) : 0;

    const fila = [
      r.fecha || '',
      r.camion || '',
      r.zona || '',
      r.chofer || '',
      r.estado || '',
      r.horaInicio || '',
      r.horaFin || '',
      formatTiempo(r.duracionSegundos),
      totalPuntos,
      distanciaKm,
      incCount,
      r.nota || ''
    ];
    filas.push(fila.map(escaparCeldaCsv).join(','));
  }

  return '\uFEFF' + filas.join('\r\n');
}

export const PALETA_COLORES_FLOTA = [
  '#1a7a4a',
  '#2563eb',
  '#9333ea',
  '#ea580c',
  '#0891b2',
  '#db2777',
  '#65a30d',
  '#4f46e5'
];

export const FLOTA_DEFAULT = {
  camiones: [
    { nombre: 'Camión 1', color: '#1a7a4a', activo: true },
    { nombre: 'Camión 2', color: '#2563eb', activo: true },
    { nombre: 'Camión 3', color: '#9333ea', activo: true },
    { nombre: 'Camión 4', color: '#ea580c', activo: true },
    { nombre: 'Camión 5', color: '#0891b2', activo: true }
  ],
  zonas: ['Zona Norte', 'Zona Sur', 'Zona Centro', 'Zona Este', 'Zona Oeste']
};

export function normalizarConfigFlota(raw) {
  const camionesOut = [];
  const camionesVistos = new Set();
  const rawCamiones = Array.isArray(raw?.camiones) ? raw.camiones : [];

  for (const item of rawCamiones) {
    const nombreRaw = typeof item === 'string' ? item : item?.nombre;
    if (typeof nombreRaw !== 'string') continue;
    const nombre = nombreRaw.trim();
    if (!nombre) continue;

    const key = normalizarVehiculoId(nombre);
    if (camionesVistos.has(key)) continue;
    camionesVistos.add(key);

    const colorRaw = typeof item === 'object' && item !== null ? item.color : null;
    const color = (typeof colorRaw === 'string' && /^#[0-9a-fA-F]{6}$/.test(colorRaw.trim()))
      ? colorRaw.trim().toLowerCase()
      : PALETA_COLORES_FLOTA[camionesOut.length % PALETA_COLORES_FLOTA.length];
    const activo = typeof item === 'object' && item !== null ? item.activo !== false : true;

    camionesOut.push({ nombre, color, activo });
  }

  const zonasOut = [];
  const zonasVistas = new Set();
  const rawZonas = Array.isArray(raw?.zonas) ? raw.zonas : [];

  for (const z of rawZonas) {
    if (typeof z !== 'string') continue;
    const zona = z.trim();
    if (!zona) continue;
    const key = zona.toLowerCase();
    if (zonasVistas.has(key)) continue;
    zonasVistas.add(key);
    zonasOut.push(zona);
  }

  return {
    camiones: camionesOut.length > 0
      ? camionesOut
      : FLOTA_DEFAULT.camiones.map((c) => ({ ...c })),
    zonas: zonasOut.length > 0
      ? zonasOut
      : [...FLOTA_DEFAULT.zonas]
  };
}

export function obtenerColorCamion(camion, camionesConfig = FLOTA_DEFAULT.camiones) {
  if (typeof camion !== 'string' || !camion.trim()) {
    return '#6b7280';
  }
  const lista = Array.isArray(camionesConfig) ? camionesConfig : FLOTA_DEFAULT.camiones;
  const targetId = normalizarVehiculoId(camion);

  for (const item of lista) {
    const nombre = typeof item === 'string' ? item : item?.nombre;
    if (!nombre) continue;
    if (nombre === camion || normalizarVehiculoId(nombre) === targetId) {
      if (typeof item === 'object' && item?.color && /^#[0-9a-fA-F]{6}$/.test(item.color)) {
        return item.color;
      }
      break;
    }
  }

  let hash = 0;
  for (let i = 0; i < targetId.length; i++) {
    hash = (hash * 31 + targetId.charCodeAt(i)) >>> 0;
  }
  return PALETA_COLORES_FLOTA[hash % PALETA_COLORES_FLOTA.length];
}

export const VELOCIDADES_TIMELINE = [1, 2, 4];

export function obtenerEstadoTimeline(puntos, indice = null) {
  const validos = Array.isArray(puntos)
    ? puntos.filter((p) => typeof p?.lat === 'number' && typeof p?.lng === 'number')
    : [];
  const ordenados = ordenarPuntosPorTimestamp(validos);

  if (ordenados.length < 2) {
    return {
      disponible: false,
      totalPuntos: ordenados.length,
      indiceActual: 0,
      puntoActual: ordenados[0] || null,
      puntosRecorridos: ordenados,
      puntosPendientes: [],
      horaActual: '--:--',
      distanciaAcumuladaKm: 0,
      velocidadKmh: 0,
      progresoPct: 0,
      enFinal: true
    };
  }

  const idx = (indice === null || indice === undefined)
    ? ordenados.length - 1
    : Math.max(0, Math.min(ordenados.length - 1, Math.floor(Number(indice) || 0)));

  const puntoActual = ordenados[idx];
  const puntosRecorridos = ordenados.slice(0, idx + 1);
  const puntosPendientes = idx < ordenados.length - 1 ? ordenados.slice(idx) : [];

  const horaActual = (typeof puntoActual.ts === 'number' && puntoActual.ts > 0)
    ? horaLocalHHMMSS(new Date(puntoActual.ts))
    : (puntoActual.hora || '--:--');

  const distanciaAcumuladaKm = calcularDistanciaTotalKm(puntosRecorridos);

  let velocidadKmh = 0;
  if (typeof puntoActual.speed === 'number' && puntoActual.speed > 0) {
    velocidadKmh = Math.round(puntoActual.speed * 3.6);
  } else if (idx > 0) {
    const prev = ordenados[idx - 1];
    const dtSec = ((puntoActual.ts || 0) - (prev.ts || 0)) / 1000;
    if (dtSec > 0) {
      const distM = calcularDistanciaMetros(prev.lat, prev.lng, puntoActual.lat, puntoActual.lng);
      velocidadKmh = Math.round((distM / dtSec) * 3.6);
    }
  }

  const progresoPct = Math.round((idx / (ordenados.length - 1)) * 100);
  const enFinal = idx === ordenados.length - 1;

  return {
    disponible: true,
    totalPuntos: ordenados.length,
    indiceActual: idx,
    puntoActual,
    puntosRecorridos,
    puntosPendientes,
    horaActual,
    distanciaAcumuladaKm,
    velocidadKmh,
    progresoPct,
    enFinal
  };
}

export const AUTH_EMULATOR_PORT = 9099;

export function resolverUrlAuthEmulador(emuConfig, authPort = AUTH_EMULATOR_PORT) {
  if (emuConfig?.useEmulator && emuConfig?.host) {
    return `http://${emuConfig.host}:${authPort}`;
  }
  return null;
}

export function validarCredencialesLogin(email, password) {
  const limpio = typeof email === 'string' ? email.trim() : '';
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(limpio)) {
    return { valido: false, email: '', mensaje: 'Ingresá un correo electrónico válido.' };
  }
  if (typeof password !== 'string' || password.length < 6) {
    return { valido: false, email: limpio, mensaje: 'La contraseña debe tener al menos 6 caracteres.' };
  }
  return { valido: true, email: limpio, mensaje: '' };
}

export function traducirErrorAuth(errorOrCode) {
  const raw = typeof errorOrCode === 'string'
    ? errorOrCode
    : (typeof errorOrCode?.code === 'string' ? errorOrCode.code : '');
  const code = raw.toLowerCase();

  switch (code) {
    case 'auth/invalid-credential':
    case 'auth/wrong-password':
    case 'auth/user-not-found':
    case 'auth/invalid-login-credentials':
      return 'Correo o contraseña incorrectos.';
    case 'auth/invalid-email':
      return 'Ingresá un correo electrónico válido.';
    case 'auth/missing-password':
      return 'Ingresá tu contraseña.';
    case 'auth/user-disabled':
      return 'Esta cuenta de supervisor está deshabilitada.';
    case 'auth/too-many-requests':
      return 'Demasiados intentos fallidos. Esperá unos minutos antes de reintentar.';
    case 'auth/network-request-failed':
      return 'Error de red al verificar credenciales. Revisá tu conexión.';
    case 'auth/configuration-not-found':
    case 'auth/operation-not-allowed':
      return 'Falta habilitar el acceso con Correo/Contraseña en Firebase Console (Authentication → Sign-in method).';
    default:
      return 'No se pudo iniciar sesión. Verificá tus credenciales e intentá nuevamente.';
  }
}

export function filtrarRecorridosSupervisor(recorridosEntries = [], filtro = 'todos', opts = {}) {
  if (!Array.isArray(recorridosEntries)) return [];
  const modo = typeof filtro === 'string' ? filtro.toLowerCase() : 'todos';
  if (modo === 'todos') return recorridosEntries;

  return recorridosEntries.filter(([, r]) => {
    if (!r) return false;
    if (modo === 'activos') {
      return r.estado === 'activo' || r.estado === 'pausado';
    }
    if (modo === 'finalizados') {
      return r.estado === 'finalizado';
    }
    if (modo === 'alertas') {
      return evaluarAlertasOperativas(r, opts).alertas.length > 0;
    }
    return true;
  });
}

export const CENTRO_MAPA_DEFAULT = [-36.8927, -60.3225];

export function resolverEstadoRecorridoPorFecha(estado, fechaRecorrido, hoyISO) {
  if (
    typeof fechaRecorrido === 'string' &&
    typeof hoyISO === 'string' &&
    fechaRecorrido < hoyISO &&
    (estado === 'activo' || estado === 'pausado')
  ) {
    return 'finalizado';
  }
  return estado || 'inactivo';
}

export function extraerCoordenadasRecorridos(recorridos = []) {
  if (!Array.isArray(recorridos)) {
    return {
      tieneCoords: false,
      totalCoords: 0,
      minLat: null,
      maxLat: null,
      minLng: null,
      maxLng: null,
      centro: CENTRO_MAPA_DEFAULT
    };
  }

  let totalCoords = 0;
  let minLat = Infinity;
  let maxLat = -Infinity;
  let minLng = Infinity;
  let maxLng = -Infinity;

  const registrar = (lat, lng) => {
    if (
      typeof lat === 'number' && typeof lng === 'number' &&
      Number.isFinite(lat) && Number.isFinite(lng) &&
      lat >= -90 && lat <= 90 && lng >= -180 && lng <= 180
    ) {
      totalCoords++;
      if (lat < minLat) minLat = lat;
      if (lat > maxLat) maxLat = lat;
      if (lng < minLng) minLng = lng;
      if (lng > maxLng) maxLng = lng;
    }
  };

  for (const r of recorridos) {
    if (!r) continue;
    if (r.ultimaUbicacion) {
      registrar(r.ultimaUbicacion.lat, r.ultimaUbicacion.lng);
    }
    if (Array.isArray(r.puntos)) {
      for (const p of r.puntos) {
        if (p) registrar(p.lat, p.lng);
      }
    }
  }

  if (totalCoords === 0) {
    return {
      tieneCoords: false,
      totalCoords: 0,
      minLat: null,
      maxLat: null,
      minLng: null,
      maxLng: null,
      centro: CENTRO_MAPA_DEFAULT
    };
  }

  return {
    tieneCoords: true,
    totalCoords,
    minLat,
    maxLat,
    minLng,
    maxLng,
    centro: [(minLat + maxLat) / 2, (minLng + maxLng) / 2]
  };
}

export function extraerMesesConHistorial(fechas = []) {
  const vistos = new Map();
  for (const fecha of fechas || []) {
    if (typeof fecha !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(fecha)) continue;
    const [y, m] = fecha.split('-');
    const key = `${y}-${m}`;
    if (!vistos.has(key)) {
      vistos.set(key, { key, anio: Number(y), mes: Number(m) - 1 });
    }
  }
  return Array.from(vistos.values()).sort((a, b) => b.key.localeCompare(a.key));
}
