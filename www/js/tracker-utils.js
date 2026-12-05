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

export function debeGuardarPunto(ultimoPunto, nuevoPunto, distanciaMinMetros = 5) {
  if (!ultimoPunto || typeof ultimoPunto.lat !== 'number' || typeof ultimoPunto.lng !== 'number') {
    return true;
  }
  if (!nuevoPunto || typeof nuevoPunto.lat !== 'number' || typeof nuevoPunto.lng !== 'number') {
    return false;
  }
  return calcularDistanciaMetros(ultimoPunto.lat, ultimoPunto.lng, nuevoPunto.lat, nuevoPunto.lng) >= distanciaMinMetros;
}
