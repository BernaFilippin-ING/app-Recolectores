import assert from 'node:assert/strict';

const EMULATOR_HOST = process.env.FIRESTORE_EMULATOR_HOST || '127.0.0.1:8080';
const PROJECT_ID = 'recorrido-basureros';
const DOC_PREFIX = `projects/${PROJECT_ID}/databases/(default)/documents`;
const BASE_URL = `http://${EMULATOR_HOST}/v1`;

async function requestJson(url, options = {}) {
  const res = await fetch(url, {
    ...options,
    headers: {
      'Content-Type': 'application/json',
      ...(options.headers || {})
    }
  });
  const text = await res.text();
  let json = null;
  try {
    json = text ? JSON.parse(text) : null;
  } catch {
    json = text;
  }
  return { status: res.status, ok: res.ok, body: json };
}

async function run() {
  console.log(`Ejecutando pruebas E2E contra Firestore Emulator en ${EMULATOR_HOST}...`);

  // 1. Verificar que firestore.rules rechaza colecciones no permitidas
  const badCollectionRes = await requestJson(
    `${BASE_URL}/${DOC_PREFIX}/coleccion_prohibida/doc1`,
    {
      method: 'PATCH',
      body: JSON.stringify({ fields: { foo: { stringValue: 'bar' } } })
    }
  );
  assert.equal(badCollectionRes.status, 403, `Se esperaba 403 en colección prohibida, llegó ${badCollectionRes.status}`);

  // 2. Verificar que firestore.rules rechaza coordenadas fuera de rango (lat = 999)
  const badCoordsRes = await requestJson(
    `${BASE_URL}/${DOC_PREFIX}/rutas_historial/camion_3/2026-12-05/1700000001000`,
    {
      method: 'PATCH',
      body: JSON.stringify({
        fields: {
          lat: { doubleValue: 999 },
          lng: { doubleValue: -59.1332 },
          ts: { integerValue: '1700000001000' },
          camion: { stringValue: 'Camión 3' },
          fecha: { stringValue: '2026-12-05' }
        }
      })
    }
  );
  assert.equal(badCoordsRes.status, 403, `Se esperaba 403 por lat=999, llegó ${badCoordsRes.status}`);

  // 3. Crear recorrido inicial
  const recId = '2026-12-05_Camion3_e2e';
  const createRecRes = await requestJson(
    `${BASE_URL}/${DOC_PREFIX}/recorridos/${recId}`,
    {
      method: 'PATCH',
      body: JSON.stringify({
        fields: {
          camion: { stringValue: 'Camión 3' },
          vehiculoId: { stringValue: 'camion_3' },
          zona: { stringValue: 'Zona Norte' },
          chofer: { stringValue: 'Juan' },
          fecha: { stringValue: '2026-12-05' },
          horaInicio: { stringValue: '20:00' },
          estado: { stringValue: 'activo' },
          sessionId: { stringValue: 'sess_e2e' }
        }
      })
    }
  );
  assert.equal(createRecRes.ok, true, `Error creando recorrido inicial: ${JSON.stringify(createRecRes.body)}`);

  // 4. Simular :commit atómico exactamente igual al de FirestoreBatchClient.java
  const commitPayload = {
    writes: [
      {
        update: {
          name: `${DOC_PREFIX}/rutas_historial/camion_3/2026-12-05/1700000001000`,
          fields: {
            lat: { doubleValue: -37.3217 },
            lng: { doubleValue: -59.1332 },
            accuracy: { doubleValue: 6.0 },
            precision: { doubleValue: 6.0 },
            speed: { doubleValue: 4.0 },
            hora: { stringValue: '20:01' },
            ts: { integerValue: '1700000001000' },
            recorridoId: { stringValue: recId },
            sessionId: { stringValue: 'sess_e2e' },
            camion: { stringValue: 'Camión 3' },
            vehiculoId: { stringValue: 'camion_3' },
            fecha: { stringValue: '2026-12-05' }
          }
        }
      },
      {
        update: {
          name: `${DOC_PREFIX}/rutas_historial/camion_3/2026-12-05/1700000006000`,
          fields: {
            lat: { doubleValue: -37.3210 },
            lng: { doubleValue: -59.1325 },
            accuracy: { doubleValue: 5.0 },
            precision: { doubleValue: 5.0 },
            speed: { doubleValue: 5.0 },
            hora: { stringValue: '20:02' },
            ts: { integerValue: '1700000006000' },
            recorridoId: { stringValue: recId },
            sessionId: { stringValue: 'sess_e2e' },
            camion: { stringValue: 'Camión 3' },
            vehiculoId: { stringValue: 'camion_3' },
            fecha: { stringValue: '2026-12-05' }
          }
        }
      },
      {
        updateMask: {
          fieldPaths: ['lat', 'lng', 'accuracy', 'speed', 'hora', 'ts', 'camion', 'vehiculoId', 'recorridoId', 'sessionId', 'fecha', 'batteryLevel', 'batteryCharging']
        },
        update: {
          name: `${DOC_PREFIX}/live_status/camion_3`,
          fields: {
            lat: { doubleValue: -37.3210 },
            lng: { doubleValue: -59.1325 },
            accuracy: { doubleValue: 5.0 },
            speed: { doubleValue: 5.0 },
            hora: { stringValue: '20:02' },
            ts: { integerValue: '1700000006000' },
            camion: { stringValue: 'Camión 3' },
            vehiculoId: { stringValue: 'camion_3' },
            recorridoId: { stringValue: recId },
            sessionId: { stringValue: 'sess_e2e' },
            fecha: { stringValue: '2026-12-05' },
            batteryLevel: { integerValue: '78' },
            batteryCharging: { booleanValue: true }
          }
        }
      },
      {
        updateMask: { fieldPaths: ['ultimaUbicacion'] },
        update: {
          name: `${DOC_PREFIX}/recorridos/${recId}`,
          fields: {
            ultimaUbicacion: {
              mapValue: {
                fields: {
                  lat: { doubleValue: -37.3210 },
                  lng: { doubleValue: -59.1325 },
                  precision: { doubleValue: 5.0 },
                  speed: { doubleValue: 5.0 },
                  hora: { stringValue: '20:02' },
                  ts: { integerValue: '1700000006000' }
                }
              }
            }
          }
        }
      }
    ]
  };

  const commitRes = await requestJson(`${BASE_URL}/${DOC_PREFIX}:commit`, {
    method: 'POST',
    body: JSON.stringify(commitPayload)
  });
  assert.equal(commitRes.ok, true, `Falló :commit en Emulator: ${JSON.stringify(commitRes.body)}`);

  // 5. Verificar lectura de live_status, rutas_historial ordenado por ts y recorridos
  const liveRes = await requestJson(`${BASE_URL}/${DOC_PREFIX}/live_status/camion_3`);
  assert.equal(liveRes.ok, true);
  assert.equal(liveRes.body.fields.lat.doubleValue, -37.3210);
  assert.equal(liveRes.body.fields.ts.integerValue, '1700000006000');
  assert.equal(liveRes.body.fields.batteryLevel.integerValue, '78');
  assert.equal(liveRes.body.fields.batteryCharging.booleanValue, true);

  // 5b. Verificar rechazo de batería fuera de rango en live_status
  const badBatteryRes = await requestJson(`${BASE_URL}/${DOC_PREFIX}/live_status/camion_3`, {
    method: 'PATCH',
    body: JSON.stringify({
      fields: {
        lat: { doubleValue: -37.3210 },
        lng: { doubleValue: -59.1325 },
        batteryLevel: { integerValue: '150' }
      }
    })
  });
  assert.equal(badBatteryRes.status, 403, `Se esperaba 403 por batteryLevel=150, llegó ${badBatteryRes.status}`);

  const queryRes = await requestJson(`${BASE_URL}/${DOC_PREFIX}/rutas_historial/camion_3:runQuery`, {
    method: 'POST',
    body: JSON.stringify({
      structuredQuery: {
        from: [{ collectionId: '2026-12-05' }],
        orderBy: [{ field: { fieldPath: 'ts' }, direction: 'ASCENDING' }]
      }
    })
  });
  assert.equal(queryRes.ok, true, `Falló runQuery: ${JSON.stringify(queryRes.body)}`);
  const docs = queryRes.body.filter((r) => r.document).map((r) => r.document);
  assert.equal(docs.length, 2, 'Deben existir exactamente 2 puntos en rutas_historial');
  assert.equal(docs[0].fields.ts.integerValue, '1700000001000');
  assert.equal(docs[1].fields.ts.integerValue, '1700000006000');

  const recRes = await requestJson(`${BASE_URL}/${DOC_PREFIX}/recorridos/${recId}`);
  assert.equal(recRes.ok, true);
  assert.equal(recRes.body.fields.estado.stringValue, 'activo');
  assert.equal(recRes.body.fields.ultimaUbicacion.mapValue.fields.lat.doubleValue, -37.3210);

  // 6. Verificar que delete está prohibido por reglas
  const deleteRes = await requestJson(`${BASE_URL}/${DOC_PREFIX}/live_status/camion_3`, { method: 'DELETE' });
  assert.equal(deleteRes.status, 403, `Se esperaba 403 en DELETE, llegó ${deleteRes.status}`);

  // 7. Verificar colección incidencias (válida, tipo inválido, detalle > 300 chars y DELETE prohibido)
  const incId = `${recId}_1700000007000`;
  const incOk = await requestJson(`${BASE_URL}/${DOC_PREFIX}/incidencias/${incId}`, {
    method: 'PATCH',
    body: JSON.stringify({
      fields: {
        tipo: { stringValue: 'calle_cortada' },
        etiqueta: { stringValue: 'Calle cortada' },
        detalle: { stringValue: 'Obra vial en Av. España' },
        recorridoId: { stringValue: recId },
        camion: { stringValue: 'Camión 3' },
        fecha: { stringValue: '2026-12-05' },
        ts: { integerValue: '1700000007000' },
        lat: { doubleValue: -37.3210 },
        lng: { doubleValue: -59.1325 }
      }
    })
  });
  assert.equal(incOk.ok, true, `Error creando incidencia válida: ${JSON.stringify(incOk.body)}`);

  const incBadTipo = await requestJson(`${BASE_URL}/${DOC_PREFIX}/incidencias/${recId}_badtipo`, {
    method: 'PATCH',
    body: JSON.stringify({
      fields: {
        tipo: { stringValue: 'cualquier_cosa' },
        recorridoId: { stringValue: recId },
        camion: { stringValue: 'Camión 3' },
        fecha: { stringValue: '2026-12-05' },
        ts: { integerValue: '1700000008000' }
      }
    })
  });
  assert.equal(incBadTipo.status, 403, `Se esperaba 403 por tipo inválido, llegó ${incBadTipo.status}`);

  const incBadDetalle = await requestJson(`${BASE_URL}/${DOC_PREFIX}/incidencias/${recId}_baddetalle`, {
    method: 'PATCH',
    body: JSON.stringify({
      fields: {
        tipo: { stringValue: 'desborde' },
        detalle: { stringValue: 'x'.repeat(301) },
        recorridoId: { stringValue: recId },
        camion: { stringValue: 'Camión 3' },
        fecha: { stringValue: '2026-12-05' },
        ts: { integerValue: '1700000009000' }
      }
    })
  });
  assert.equal(incBadDetalle.status, 403, `Se esperaba 403 por detalle > 300, llegó ${incBadDetalle.status}`);

  const incDel = await requestJson(`${BASE_URL}/${DOC_PREFIX}/incidencias/${incId}`, { method: 'DELETE' });
  assert.equal(incDel.status, 403, `Se esperaba 403 en DELETE de incidencias, llegó ${incDel.status}`);

  // 8. Verificar colección config/flota (escritura/lectura válida, otro doc rechazado, lista vacía rechazada, DELETE prohibido)
  const flotaOk = await requestJson(`${BASE_URL}/${DOC_PREFIX}/config/flota`, {
    method: 'PATCH',
    body: JSON.stringify({
      fields: {
        camiones: {
          arrayValue: {
            values: [
              {
                mapValue: {
                  fields: {
                    nombre: { stringValue: 'Camión 1' },
                    color: { stringValue: '#1a7a4a' },
                    activo: { booleanValue: true }
                  }
                }
              }
            ]
          }
        },
        zonas: {
          arrayValue: {
            values: [{ stringValue: 'Zona Norte' }]
          }
        }
      }
    })
  });
  assert.equal(flotaOk.ok, true, `Error guardando config/flota: ${JSON.stringify(flotaOk.body)}`);

  const flotaRead = await requestJson(`${BASE_URL}/${DOC_PREFIX}/config/flota`);
  assert.equal(flotaRead.ok, true);
  assert.equal(flotaRead.body.fields.zonas.arrayValue.values[0].stringValue, 'Zona Norte');

  const configOtro = await requestJson(`${BASE_URL}/${DOC_PREFIX}/config/otro_doc`, {
    method: 'PATCH',
    body: JSON.stringify({
      fields: {
        camiones: { arrayValue: { values: [{ stringValue: 'X' }] } },
        zonas: { arrayValue: { values: [{ stringValue: 'Y' }] } }
      }
    })
  });
  assert.equal(configOtro.status, 403, `Se esperaba 403 en config/otro_doc, llegó ${configOtro.status}`);

  const flotaVacia = await requestJson(`${BASE_URL}/${DOC_PREFIX}/config/flota`, {
    method: 'PATCH',
    body: JSON.stringify({
      fields: {
        camiones: { arrayValue: { values: [] } },
        zonas: { arrayValue: { values: [{ stringValue: 'Zona Norte' }] } }
      }
    })
  });
  assert.equal(flotaVacia.status, 403, `Se esperaba 403 para camiones vacío, llegó ${flotaVacia.status}`);

  const flotaDel = await requestJson(`${BASE_URL}/${DOC_PREFIX}/config/flota`, { method: 'DELETE' });
  assert.equal(flotaDel.status, 403, `Se esperaba 403 en DELETE de config/flota, llegó ${flotaDel.status}`);

  console.log('E2E Firestore Emulator OK: todas las aserciones pasaron.');
}

run().catch((err) => {
  console.error(err);
  process.exit(1);
});
