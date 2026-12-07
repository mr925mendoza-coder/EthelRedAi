package com.aztlan.antigravity.data.backup;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

/**
 * JVM tests for v44's Drive client decisions (DriveBackupClient
 * against a fake wire): folder resolve finds-or-creates, upload
 * creates when absent and PATCH-updates when present, download
 * writes the bytes — and the token discipline: the token is
 * asked of the runtime source per call and never appears in a
 * URL (it rides only the Authorization header parameter).
 */
public class DriveBackupClientTest {

    private static final class Call {
        String method;
        String url;
        String token;
    }

    private final List<Call> calls = new ArrayList<>();
    private String listResponse = "{\"files\":[]}";
    private String createResponse = "{\"id\":\"created-1\"}";

    private DriveBackupClient.Transport fakeTransport() {
        return (method, url, token, contentType, body) -> {
            Call call = new Call();
            call.method = method;
            call.url = url;
            call.token = token;
            calls.add(call);
            if ("GET".equals(method) && url.contains("files?q=")) {
                return new DriveBackupClient.HttpResult(200,
                        listResponse.getBytes(StandardCharsets.UTF_8));
            }
            if ("POST".equals(method) && url.contains("upload")) {
                return new DriveBackupClient.HttpResult(200,
                        createResponse.getBytes(StandardCharsets.UTF_8));
            }
            if ("POST".equals(method)) {
                return new DriveBackupClient.HttpResult(200,
                        createResponse.getBytes(StandardCharsets.UTF_8));
            }
            if ("PATCH".equals(method)) {
                return new DriveBackupClient.HttpResult(200,
                        "{\"id\":\"updated\"}".getBytes(StandardCharsets.UTF_8));
            }
            if (url.contains("alt=media")) {
                return new DriveBackupClient.HttpResult(200,
                        "BUNDLEBYTES".getBytes(StandardCharsets.UTF_8));
            }
            return new DriveBackupClient.HttpResult(404, new byte[0]);
        };
    }

    private DriveBackupClient client(AtomicInteger tokenAsks) {
        return new DriveBackupClient(fakeTransport(), () -> {
            tokenAsks.incrementAndGet();
            return "runtime-token";
        });
    }

    @Test
    public void resolveFolderCreatesWhenAbsent() throws Exception {
        DriveBackupClient client = client(new AtomicInteger());
        String id = client.resolveFolder("EthelRedAi", null);
        assertEquals("created-1", id);
        // list (miss) then create
        assertEquals(2, calls.size());
        assertEquals("GET", calls.get(0).method);
        assertEquals("POST", calls.get(1).method);
    }

    @Test
    public void resolveFolderFindsWhenPresent() throws Exception {
        listResponse = "{\"files\":[{\"id\":\"found-9\",\"name\":\"EthelRedAi\"}]}";
        DriveBackupClient client = client(new AtomicInteger());
        assertEquals("found-9", client.resolveFolder("EthelRedAi", null));
        assertEquals(1, calls.size());
    }

    @Test
    public void uploadCreatesThenUpdates() throws Exception {
        File bundle = Files.createTempFile("bundle", ".zip").toFile();
        Files.write(bundle.toPath(), "zip".getBytes(StandardCharsets.UTF_8));
        DriveBackupClient client = client(new AtomicInteger());

        // Absent → create.
        String id = client.uploadFile("folder-1", "ethel_memory_bundle.zip", bundle);
        assertEquals("created-1", id);
        assertTrue(calls.stream().anyMatch(c -> "POST".equals(c.method) && c.url.contains("upload")));

        // Present → PATCH update of the same file.
        calls.clear();
        listResponse = "{\"files\":[{\"id\":\"file-7\",\"name\":\"ethel_memory_bundle.zip\"}]}";
        String updated = client.uploadFile("folder-1", "ethel_memory_bundle.zip", bundle);
        assertEquals("file-7", updated);
        assertTrue(calls.stream().anyMatch(c -> "PATCH".equals(c.method) && c.url.contains("file-7")));
    }

    @Test
    public void downloadWritesTheBytes() throws Exception {
        DriveBackupClient client = client(new AtomicInteger());
        File target = new File(Files.createTempDirectory("dl").toFile(), "bundle.zip");
        client.downloadFile("file-7", target);
        assertEquals("BUNDLEBYTES",
                new String(Files.readAllBytes(target.toPath()), StandardCharsets.UTF_8));
    }

    @Test
    public void tokenIsRuntimeSourcedAndNeverInAUrl() throws Exception {
        AtomicInteger asks = new AtomicInteger();
        DriveBackupClient client = client(asks);
        client.findFolder("EthelRedAi", null);
        assertTrue("token asked at call time", asks.get() >= 1);
        for (Call call : calls) {
            assertFalse("token leaked into a URL: " + call.url,
                    call.url.contains("runtime-token"));
            assertEquals("runtime-token", call.token);
        }
    }
}
