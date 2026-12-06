package com.filippin.monitor;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Cliente HTTP puro (sin dependencias android.* ni org.json.*) para escribir lotes
 * en Firestore v1 REST (:commit) respetando la desnormalización en live_status y rutas_historial.
 */
public class FirestoreBatchClient implements BatchUploader {
    private static final int CONNECT_TIMEOUT_MS = 15000;
    private static final int READ_TIMEOUT_MS = 20000;

    private final String baseUrl;
    private final String projectId;
    private final String apiKey;

    public FirestoreBatchClient(String baseUrl) {
        this(baseUrl, TrackingConfig.FIREBASE_PROJECT_ID, TrackingConfig.FIREBASE_API_KEY);
    }

    public FirestoreBatchClient(String baseUrl, String projectId, String apiKey) {
        String cleanBase = (baseUrl == null || baseUrl.trim().isEmpty())
                ? TrackingConfig.DEFAULT_FIRESTORE_BASE_URL
                : baseUrl.trim();
        while (cleanBase.endsWith("/")) {
            cleanBase = cleanBase.substring(0, cleanBase.length() - 1);
        }
        this.baseUrl = cleanBase;
        this.projectId = projectId;
        this.apiKey = apiKey;
    }

    public String buildCommitEndpoint() {
        String endpoint = baseUrl + "/v1/projects/" + projectId + "/databases/(default)/documents:commit";
        if (baseUrl.startsWith("https://") && apiKey != null && !apiKey.isEmpty()) {
            endpoint += "?key=" + apiKey;
        }
        return endpoint;
    }

    public String buildCommitPayload(List<GpsPoint> orderedBatch) {
        String docPrefix = "projects/" + projectId + "/databases/(default)/documents";

        Map<String, GpsPoint> latestByVehicle = new LinkedHashMap<>();
        Map<String, GpsPoint> latestByRecorrido = new LinkedHashMap<>();

        StringBuilder writes = new StringBuilder();
        boolean firstWrite = true;

        for (GpsPoint p : orderedBatch) {
            if (!firstWrite) {
                writes.append(',');
            }
            firstWrite = false;

            String vehiculoId = (p.vehiculoId != null && !p.vehiculoId.isEmpty())
                    ? p.vehiculoId
                    : TrackingConfig.normalizeVehicleId(p.camion);
            String fecha = (p.fecha != null && !p.fecha.isEmpty()) ? p.fecha : "sin_fecha";
            String docPath = docPrefix + "/rutas_historial/" + vehiculoId + "/" + fecha + "/" + p.ts;

            writes.append("{\"update\":{\"name\":").append(jsonString(docPath)).append(",\"fields\":{")
                    .append("\"lat\":{\"doubleValue\":").append(formatDouble(p.lat)).append("},")
                    .append("\"lng\":{\"doubleValue\":").append(formatDouble(p.lng)).append("},")
                    .append("\"accuracy\":{\"doubleValue\":").append(formatDouble(p.accuracy)).append("},")
                    .append("\"precision\":{\"doubleValue\":").append(formatDouble(p.accuracy)).append("},")
                    .append("\"speed\":{\"doubleValue\":").append(formatDouble(p.speed)).append("},")
                    .append("\"hora\":{\"stringValue\":").append(jsonString(p.hora)).append("},")
                    .append("\"ts\":{\"integerValue\":").append(jsonString(String.valueOf(p.ts))).append("},")
                    .append("\"recorridoId\":{\"stringValue\":").append(jsonString(p.recorridoId)).append("},")
                    .append("\"sessionId\":{\"stringValue\":").append(jsonString(p.sessionId)).append("},")
                    .append("\"camion\":{\"stringValue\":").append(jsonString(p.camion)).append("},")
                    .append("\"vehiculoId\":{\"stringValue\":").append(jsonString(vehiculoId)).append("},")
                    .append("\"fecha\":{\"stringValue\":").append(jsonString(fecha)).append("}")
                    .append("}}}");

            latestByVehicle.put(vehiculoId, p);
            if (p.recorridoId != null && !p.recorridoId.isEmpty()) {
                latestByRecorrido.put(p.recorridoId, p);
            }
        }

        for (Map.Entry<String, GpsPoint> entry : latestByVehicle.entrySet()) {
            String vehiculoId = entry.getKey();
            GpsPoint p = entry.getValue();
            String fecha = (p.fecha != null && !p.fecha.isEmpty()) ? p.fecha : "sin_fecha";
            String livePath = docPrefix + "/live_status/" + vehiculoId;
            boolean hasBattery = p.batteryLevel >= 0 && p.batteryLevel <= 100;

            if (!firstWrite) {
                writes.append(',');
            }
            firstWrite = false;

            writes.append("{\"updateMask\":{\"fieldPaths\":[\"lat\",\"lng\",\"accuracy\",\"speed\",\"hora\",\"ts\",\"camion\",\"vehiculoId\",\"recorridoId\",\"sessionId\",\"fecha\"");
            if (hasBattery) {
                writes.append(",\"batteryLevel\",\"batteryCharging\"");
            }
            writes.append("]},\"update\":{\"name\":").append(jsonString(livePath)).append(",\"fields\":{")
                    .append("\"lat\":{\"doubleValue\":").append(formatDouble(p.lat)).append("},")
                    .append("\"lng\":{\"doubleValue\":").append(formatDouble(p.lng)).append("},")
                    .append("\"accuracy\":{\"doubleValue\":").append(formatDouble(p.accuracy)).append("},")
                    .append("\"speed\":{\"doubleValue\":").append(formatDouble(p.speed)).append("},")
                    .append("\"hora\":{\"stringValue\":").append(jsonString(p.hora)).append("},")
                    .append("\"ts\":{\"integerValue\":").append(jsonString(String.valueOf(p.ts))).append("},")
                    .append("\"camion\":{\"stringValue\":").append(jsonString(p.camion)).append("},")
                    .append("\"vehiculoId\":{\"stringValue\":").append(jsonString(vehiculoId)).append("},")
                    .append("\"recorridoId\":{\"stringValue\":").append(jsonString(p.recorridoId)).append("},")
                    .append("\"sessionId\":{\"stringValue\":").append(jsonString(p.sessionId)).append("},")
                    .append("\"fecha\":{\"stringValue\":").append(jsonString(fecha)).append("}");
            if (hasBattery) {
                writes.append(",\"batteryLevel\":{\"integerValue\":").append(jsonString(String.valueOf(p.batteryLevel))).append("},")
                        .append("\"batteryCharging\":{\"booleanValue\":").append(p.batteryCharging ? "true" : "false").append("}");
            }
            writes.append("}}}");
        }

        for (Map.Entry<String, GpsPoint> entry : latestByRecorrido.entrySet()) {
            String recorridoId = entry.getKey();
            GpsPoint p = entry.getValue();
            String recPath = docPrefix + "/recorridos/" + recorridoId;
            boolean hasBattery = p.batteryLevel >= 0 && p.batteryLevel <= 100;

            if (!firstWrite) {
                writes.append(',');
            }
            firstWrite = false;

            writes.append("{\"updateMask\":{\"fieldPaths\":[\"ultimaUbicacion\"]},")
                    .append("\"update\":{\"name\":").append(jsonString(recPath)).append(",\"fields\":{")
                    .append("\"ultimaUbicacion\":{\"mapValue\":{\"fields\":{")
                    .append("\"lat\":{\"doubleValue\":").append(formatDouble(p.lat)).append("},")
                    .append("\"lng\":{\"doubleValue\":").append(formatDouble(p.lng)).append("},")
                    .append("\"precision\":{\"doubleValue\":").append(formatDouble(p.accuracy)).append("},")
                    .append("\"speed\":{\"doubleValue\":").append(formatDouble(p.speed)).append("},")
                    .append("\"hora\":{\"stringValue\":").append(jsonString(p.hora)).append("},")
                    .append("\"ts\":{\"integerValue\":").append(jsonString(String.valueOf(p.ts))).append("}");
            if (hasBattery) {
                writes.append(",\"batteryLevel\":{\"integerValue\":").append(jsonString(String.valueOf(p.batteryLevel))).append("},")
                        .append("\"batteryCharging\":{\"booleanValue\":").append(p.batteryCharging ? "true" : "false").append("}");
            }
            writes.append("}}}}}}");
        }

        return "{\"writes\":[" + writes + "]}";
    }

    @Override
    public SyncResult uploadBatch(List<GpsPoint> orderedBatch) {
        if (orderedBatch == null || orderedBatch.isEmpty()) {
            return new SyncResult(200, true, false, null);
        }

        HttpURLConnection conn = null;
        try {
            URL url = new URL(buildCommitEndpoint());
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");

            byte[] payload = buildCommitPayload(orderedBatch).getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(payload.length);

            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload);
            }

            int status = conn.getResponseCode();
            if (status >= 200 && status < 300) {
                drainStream(conn.getInputStream());
                return new SyncResult(status, true, false, null);
            }

            String errBody = readStream(conn.getErrorStream());
            boolean retryable = status == 408 || status == 429 || (status >= 500 && status <= 599);
            return new SyncResult(status, false, retryable, errBody);
        } catch (IOException e) {
            return new SyncResult(0, false, true, e.getMessage());
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static String formatDouble(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return "0.0";
        }
        return Double.toString(value);
    }

    static String jsonString(String value) {
        if (value == null) {
            return "\"\"";
        }
        StringBuilder sb = new StringBuilder(value.length() + 4);
        sb.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"':
                    sb.append("\\\"");
                    break;
                case '\\':
                    sb.append("\\\\");
                    break;
                case '\b':
                    sb.append("\\b");
                    break;
                case '\f':
                    sb.append("\\f");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        sb.append('"');
        return sb.toString();
    }

    private static void drainStream(InputStream is) throws IOException {
        if (is == null) return;
        try (InputStream in = is) {
            byte[] buf = new byte[1024];
            while (in.read(buf) != -1) {
                // descartar respuesta exitosa
            }
        }
    }

    private static String readStream(InputStream is) {
        if (is == null) return "";
        try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line);
            }
            return sb.toString();
        } catch (IOException e) {
            return "";
        }
    }
}
