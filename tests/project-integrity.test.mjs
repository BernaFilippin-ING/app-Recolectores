import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';

const ROOT = process.cwd();

function sha256(filePath) {
  return crypto.createHash('sha256').update(fs.readFileSync(filePath)).digest('hex');
}

function listFilesRecursive(dir) {
  const out = [];
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      out.push(...listFilesRecursive(full));
    } else {
      out.push(full);
    }
  }
  return out;
}

test('www/index.html y www/supervisor_1.html no usan variables CSS indefinidas ni logs de debug', () => {
  const indexHtml = fs.readFileSync(path.join(ROOT, 'www/index.html'), 'utf8');
  const supHtml = fs.readFileSync(path.join(ROOT, 'www/supervisor_1.html'), 'utf8');

  assert.equal(indexHtml.includes('var(--acento)'), false, 'index.html no debe usar var(--acento)');
  assert.equal(supHtml.includes('--fondo:'), true, 'supervisor_1.html debe definir --fondo en :root');
  assert.equal(supHtml.includes('[CAL DEBUG]'), false, 'supervisor_1.html no debe contener [CAL DEBUG]');
  assert.equal(supHtml.includes('[LOAD DEBUG]'), false, 'supervisor_1.html no debe contener [LOAD DEBUG]');
});

test('manifest.json y sw.js referencian únicamente archivos existentes en www/', () => {
  const manifest = JSON.parse(fs.readFileSync(path.join(ROOT, 'www/manifest.json'), 'utf8'));
  for (const icon of manifest.icons) {
    const iconPath = path.join(ROOT, 'www', icon.src);
    assert.equal(fs.existsSync(iconPath), true, `Falta icono de manifest: ${icon.src}`);
    assert.ok(fs.statSync(iconPath).size > 100, `Icono vacío o inválido: ${icon.src}`);
  }

  const sw = fs.readFileSync(path.join(ROOT, 'www/sw.js'), 'utf8');
  const cacheMatches = [...sw.matchAll(/'(\.\/[^']+)'/g)].map((m) => m[1]);
  assert.ok(cacheMatches.length >= 4, 'sw.js debe precachear los archivos principales');
  for (const rel of cacheMatches) {
    const target = path.join(ROOT, 'www', rel);
    assert.equal(fs.existsSync(target), true, `Falta archivo precacheado por sw.js: ${rel}`);
  }
});

test('assets públicos de Capacitor están sincronizados byte a byte con www/', () => {
  const wwwDir = path.join(ROOT, 'www');
  const capPublicDir = path.join(ROOT, 'android/app/src/main/assets/public');
  const wwwFiles = listFilesRecursive(wwwDir);

  for (const src of wwwFiles) {
    const rel = path.relative(wwwDir, src);
    const dst = path.join(capPublicDir, rel);
    assert.equal(fs.existsSync(dst), true, `Falta archivo sincronizado en Capacitor: ${rel}`);
    assert.equal(sha256(src), sha256(dst), `Archivo desincronizado en Capacitor: ${rel}`);
  }
});

test('firebase.json y firestore.rules están configurados correctamente', () => {
  const firebaseCfg = JSON.parse(fs.readFileSync(path.join(ROOT, 'firebase.json'), 'utf8'));
  assert.equal(firebaseCfg.firestore?.rules, 'firestore.rules');
  assert.equal(firebaseCfg.emulators?.firestore?.port, 8080);

  const rules = fs.readFileSync(path.join(ROOT, 'firestore.rules'), 'utf8');
  assert.equal(rules.includes('match /live_status/{vehiculoId}'), true);
  assert.equal(rules.includes('match /rutas_historial/{vehiculoId}/{fecha}/{ts}'), true);
  assert.equal(rules.includes('match /recorridos/{recorridoId}'), true);
});

test('AndroidManifest registra BOOT_COMPLETED, REQUEST_IGNORE_BATTERY_OPTIMIZATIONS y UI de salud en index.html', () => {
  const manifest = fs.readFileSync(path.join(ROOT, 'android/app/src/main/AndroidManifest.xml'), 'utf8');
  assert.equal(manifest.includes('android.permission.RECEIVE_BOOT_COMPLETED'), true);
  assert.equal(manifest.includes('android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS'), true);
  assert.equal(manifest.includes('.BootReceiver'), true);
  assert.equal(manifest.includes('android.intent.action.BOOT_COMPLETED'), true);

  const indexHtml = fs.readFileSync(path.join(ROOT, 'www/index.html'), 'utf8');
  assert.equal(indexHtml.includes('id="val-sync-estado"'), true);
  assert.equal(indexHtml.includes('id="val-bateria"'), true);
  assert.equal(indexHtml.includes('id="banner-bateria"'), true);
  assert.equal(indexHtml.includes('id="card-incidencias"'), true);

  const supHtml = fs.readFileSync(path.join(ROOT, 'www/supervisor_1.html'), 'utf8');
  assert.equal(supHtml.includes('id="btn-finalizar-remoto"'), true);
  assert.equal(supHtml.includes('id="btn-exportar-csv"'), false);
  assert.equal(supHtml.includes('id="btn-incidencias"'), true);

  const rules = fs.readFileSync(path.join(ROOT, 'firestore.rules'), 'utf8');
  assert.equal(rules.includes('match /incidencias/{incidenciaId}'), true);
  assert.equal(rules.includes('match /config/{configId}'), true);
  assert.equal(supHtml.includes('id="btn-config-flota"'), true);
  assert.equal(supHtml.includes('id="modal-flota"'), true);
  assert.equal(supHtml.includes('id="timeline-bar"'), true);
  assert.equal(supHtml.includes('id="btn-tl-play"'), true);
  assert.equal(supHtml.includes('id="btn-tl-speed"'), true);
  assert.equal(supHtml.includes('id="inp-tl-slider"'), true);
  assert.equal(supHtml.includes('id="btn-tl-live"'), true);
  assert.equal(supHtml.includes('Configuración dinámica'), false, 'El modal de flota debe titularse solo "Configuración"');
  assert.equal(supHtml.includes('eliminarCamionFlota('), true, 'El modal debe incluir botón para eliminar camiones');

  // Verificar eliminación de consulta compuesta rota sobre subcolección dinámica rutas_historial/{vid}/{fecha}
  assert.equal(indexHtml.includes("where('recorridoId'"), false, 'index.html no debe usar where(recorridoId) con orderBy(ts) en subcolección dinámica');
  assert.equal(supHtml.includes("where('recorridoId'"), false, 'supervisor_1.html no debe usar where(recorridoId) con orderBy(ts) en subcolección dinámica');
});

test('plugin sin usar eliminado y firestore.indexes.json configurado', () => {
  const pkg = JSON.parse(fs.readFileSync(path.join(ROOT, 'package.json'), 'utf8'));
  assert.equal('@capacitor-community/background-geolocation' in (pkg.dependencies || {}), false);

  const capPlugins = JSON.parse(fs.readFileSync(path.join(ROOT, 'android/app/src/main/assets/capacitor.plugins.json'), 'utf8'));
  assert.equal(capPlugins.some((p) => p.pkg === '@capacitor-community/background-geolocation'), false);

  const firebaseCfg = JSON.parse(fs.readFileSync(path.join(ROOT, 'firebase.json'), 'utf8'));
  assert.equal(firebaseCfg.firestore?.indexes, 'firestore.indexes.json');

  const indexes = JSON.parse(fs.readFileSync(path.join(ROOT, 'firestore.indexes.json'), 'utf8'));
  assert.ok(Array.isArray(indexes.indexes) && indexes.indexes.length >= 3);

  const mainActivity = fs.readFileSync(
    path.join(ROOT, 'android/app/src/main/java/com/filippin/monitor/MainActivity.java'),
    'utf8'
  );
  const regIdx = mainActivity.indexOf('registerPlugin(TrackingPlugin.class)');
  const superIdx = mainActivity.indexOf('super.onCreate(savedInstanceState)');
  assert.ok(regIdx > 0 && superIdx > 0 && regIdx < superIdx,
    'registerPlugin(TrackingPlugin.class) debe invocarse ANTES de super.onCreate(savedInstanceState)');
});

test('TrackingService migrado a FusedLocationProviderClient con fallback a LocationManager', () => {
  const buildGradle = fs.readFileSync(path.join(ROOT, 'android/app/build.gradle'), 'utf8');
  assert.equal(buildGradle.includes('com.google.android.gms:play-services-location'), true,
    'android/app/build.gradle debe incluir play-services-location');

  const serviceJava = fs.readFileSync(
    path.join(ROOT, 'android/app/src/main/java/com/filippin/monitor/TrackingService.java'),
    'utf8'
  );
  assert.equal(serviceJava.includes('FusedLocationProviderClient'), true);
  assert.equal(serviceJava.includes('LocationRequest.Builder'), true);
  assert.equal(serviceJava.includes('Priority.PRIORITY_HIGH_ACCURACY'), true);
  assert.equal(serviceJava.includes('LocationManager.GPS_PROVIDER'), true);

  const pluginJava = fs.readFileSync(
    path.join(ROOT, 'android/app/src/main/java/com/filippin/monitor/TrackingPlugin.java'),
    'utf8'
  );
  assert.equal(pluginJava.includes('"locationEngine"'), true,
    'TrackingPlugin.getTrackingStatus debe exponer locationEngine');
});

test('Panel Supervisor exige login Firebase Auth y firestore.rules protege config/flota', () => {
  const supHtml = fs.readFileSync(path.join(ROOT, 'www/supervisor_1.html'), 'utf8');
  assert.equal(supHtml.includes('firebase-auth.js'), true);
  assert.equal(supHtml.includes('id="auth-gate"'), true);
  assert.equal(supHtml.includes('id="form-login-supervisor"'), true);
  assert.equal(supHtml.includes('id="inp-auth-email"'), true);
  assert.equal(supHtml.includes('id="inp-auth-password"'), true);
  assert.equal(supHtml.includes('id="btn-auth-login"'), true);
  assert.equal(supHtml.includes('id="btn-cerrar-sesion"'), true);
  assert.equal(supHtml.includes('id="filtros-camiones"'), true);
  assert.equal(supHtml.includes('id="btn-pr-cerrar"'), true);
  assert.equal(supHtml.includes('id="btn-leyenda"'), true);
  assert.equal(supHtml.includes('id="tab-btn-flota"'), true);
  assert.equal(supHtml.includes('id="header-live-dot"'), true);
  assert.equal(supHtml.includes('id="btn-config-flota"'), true);
  assert.equal(supHtml.includes('<div class="live-badge"'), false);
  assert.equal(supHtml.includes('id="cal-meses-rapidos"'), true);
  assert.equal(supHtml.includes('extraerCoordenadasRecorridos'), true);
  assert.equal(supHtml.includes('100dvh'), true);

  const rules = fs.readFileSync(path.join(ROOT, 'firestore.rules'), 'utf8');
  assert.equal(rules.includes('match /rutas_historial/{recorridoId}'), true,
    'firestore.rules debe permitir lectura del historial antiguo en rutas_historial/{recorridoId}');
  assert.equal(rules.includes('allow create, update: if request.auth != null'), true,
    'firestore.rules debe exigir request.auth != null para modificar config/flota');
});
