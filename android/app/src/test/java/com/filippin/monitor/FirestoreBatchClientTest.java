package com.filippin.monitor;

import static org.junit.Assert.*;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class FirestoreBatchClientTest {
    private ServerSocket serverSocket;
    private Thread serverThread;
    private String baseUrl;
    private final AtomicInteger responseCode = new AtomicInteger(200);
    private final AtomicReference<String> lastPath = new AtomicReference<>();
    private final AtomicReference<String> lastBody = new AtomicReference<>();

    @Before
    public void setUp() throws IOException {
        serverSocket = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        baseUrl = "http://127.0.0.1:" + serverSocket.getLocalPort();
        serverThread = new Thread(() -> {
            while (!serverSocket.isClosed()) {
                try (Socket client = serverSocket.accept()) {
                    handleRequest(client);
                } catch (IOException ignored) {
                    if (serverSocket.isClosed()) break;
                }
            }
        });
        serverThread.setDaemon(true);
        serverThread.start();
    }

    private void handleRequest(Socket client) throws IOException {
        BufferedInputStream in = new BufferedInputStream(client.getInputStream());
        ByteArrayOutputStream headerBuf = new ByteArrayOutputStream();
        int prev3 = 0, prev2 = 0, prev1 = 0, cur;
        while ((cur = in.read()) != -1) {
            headerBuf.write(cur);
            if (prev3 == '\r' && prev2 == '\n' && prev1 == '\r' && cur == '\n') {
                break;
            }
            prev3 = prev2;
            prev2 = prev1;
            prev1 = cur;
        }
        String headers = headerBuf.toString(StandardCharsets.UTF_8.name());
        String[] lines = headers.split("\r\n");
        if (lines.length > 0) {
            String[] parts = lines[0].split(" ");
            if (parts.length >= 2) {
                lastPath.set(parts[1]);
            }
        }
        int contentLength = 0;
        for (String line : lines) {
            if (line.toLowerCase(Locale.ROOT).startsWith("content-length:")) {
                contentLength = Integer.parseInt(line.substring("content-length:".length()).trim());
            }
        }
        byte[] bodyBytes = new byte[contentLength];
        int offset = 0;
        while (offset < contentLength) {
            int r = in.read(bodyBytes, offset, contentLength - offset);
            if (r == -1) break;
            offset += r;
        }
        lastBody.set(new String(bodyBytes, 0, offset, StandardCharsets.UTF_8));

        byte[] resp = "{\"writeResults\":[]}".getBytes(StandardCharsets.UTF_8);
        int code = responseCode.get();
        String statusLine = "HTTP/1.1 " + code + " OK\r\nContent-Type: application/json\r\nContent-Length: " + resp.length + "\r\nConnection: close\r\n\r\n";
        OutputStream out = client.getOutputStream();
        out.write(statusLine.getBytes(StandardCharsets.US_ASCII));
        out.write(resp);
        out.flush();
    }

    @After
    public void tearDown() throws IOException {
        if (serverSocket != null && !serverSocket.isClosed()) {
            serverSocket.close();
        }
    }

    @Test
    public void uploadBatch_buildsValidNormalizedCommitPayloadAndHandlesSuccess() {
        FirestoreBatchClient client = new FirestoreBatchClient(baseUrl);
        List<GpsPoint> batch = Arrays.asList(
                new GpsPoint(1L, -37.3217, -59.1332, 8.0f, 3.5f, "20:10", 1700000001000L, "rec_1", "sess_1", "Camión 3", "camion_3", "2026-12-05"),
                new GpsPoint(2L, -37.3210, -59.1325, 6.0f, 4.2f, "20:11", 1700000006000L, "rec_1", "sess_1", "Camión 3", "camion_3", "2026-12-05")
        );

        BatchUploader.SyncResult result = client.uploadBatch(batch);

        assertTrue(result.success);
        assertFalse(result.retryable);
        assertEquals(200, result.statusCode);
        assertEquals("/v1/projects/recorrido-basureros/databases/(default)/documents:commit", lastPath.get());

        String body = lastBody.get();
        assertNotNull(body);
        assertTrue(body.contains("rutas_historial/camion_3/2026-12-05/1700000001000"));
        assertTrue(body.contains("rutas_historial/camion_3/2026-12-05/1700000006000"));
        assertTrue(body.contains("live_status/camion_3"));
        assertTrue(body.contains("recorridos/rec_1"));
        assertFalse(body.contains("\"fieldPaths\":[\"lat\",\"lng\",\"accuracy\",\"speed\",\"hora\",\"ts\",\"camion\",\"vehiculoId\",\"recorridoId\",\"sessionId\",\"fecha\",\"estado\"]"));
        assertTrue(body.indexOf("1700000001000") < body.indexOf("1700000006000"));
    }

    @Test
    public void uploadBatch_marksServerAndRateLimitErrorsAsRetryable_andBadRequestAsNonRetryable() {
        FirestoreBatchClient client = new FirestoreBatchClient(baseUrl);
        List<GpsPoint> batch = Arrays.asList(
                new GpsPoint(1L, -37.3217, -59.1332, 8.0f, 0f, "20:10", 1700000001000L, "rec_1", "sess_1", "Camión 1", "camion_1", "2026-12-05")
        );

        responseCode.set(503);
        BatchUploader.SyncResult r503 = client.uploadBatch(batch);
        assertFalse(r503.success);
        assertTrue(r503.retryable);

        responseCode.set(429);
        BatchUploader.SyncResult r429 = client.uploadBatch(batch);
        assertFalse(r429.success);
        assertTrue(r429.retryable);

        responseCode.set(400);
        BatchUploader.SyncResult r400 = client.uploadBatch(batch);
        assertFalse(r400.success);
        assertFalse(r400.retryable);
    }

    @Test
    public void buildCommitEndpoint_appendsApiKeyOnlyForHttps() {
        FirestoreBatchClient prodClient = new FirestoreBatchClient("https://firestore.googleapis.com");
        assertTrue(prodClient.buildCommitEndpoint().contains("?key="));

        FirestoreBatchClient emuClient = new FirestoreBatchClient("http://10.0.2.2:8080");
        assertFalse(emuClient.buildCommitEndpoint().contains("?key="));
    }

    @Test
    public void buildCommitPayload_includesBatteryOnlyWhenAvailable() {
        FirestoreBatchClient client = new FirestoreBatchClient(baseUrl);
        List<GpsPoint> withBat = Arrays.asList(
                new GpsPoint(1L, -37.3217, -59.1332, 6f, 2f, "20:10", 1700000001000L, "rec_bat", "sess_1", "Camión 3", "camion_3", "2026-12-05", 78, true)
        );
        String payloadWithBat = client.buildCommitPayload(withBat);
        assertTrue(payloadWithBat.contains("\"batteryLevel\":{\"integerValue\":\"78\"}"));
        assertTrue(payloadWithBat.contains("\"batteryCharging\":{\"booleanValue\":true}"));

        List<GpsPoint> withoutBat = Arrays.asList(
                new GpsPoint(2L, -37.3217, -59.1332, 6f, 2f, "20:10", 1700000002000L, "rec_nobat", "sess_1", "Camión 3", "camion_3", "2026-12-05")
        );
        String payloadWithoutBat = client.buildCommitPayload(withoutBat);
        assertFalse(payloadWithoutBat.contains("batteryLevel"));
    }
}
