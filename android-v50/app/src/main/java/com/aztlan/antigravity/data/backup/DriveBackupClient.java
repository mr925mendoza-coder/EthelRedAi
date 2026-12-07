package com.aztlan.antigravity.data.backup;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Google Drive API v3, the backup's second target (EthelRedAi
 * v44) — fused from Teach's handoff draft, with Mar's corrections
 * applied (see V44-UPDATE-SHEET.md):
 *
 *   CORRECTION 1 — THE TOKEN IS SOURCED AT RUNTIME. Teach's draft
 *   passed the OAuth access token through WorkManager input data,
 *   where it would sit in WorkManager's database. This client
 *   NEVER holds a token as state and never accepts one from a
 *   file, a log, or worker input: every call takes the token from
 *   a {@link TokenSource} at the moment of the call (production:
 *   GoogleAuthUtil against the Google account Mar connected in
 *   Settings → BACKUP; scope drive.file ONLY).
 *
 *   Kept from the draft: the drive.file scope discipline, the
 *   multipart create / PATCH update shape, and the
 *   resolve-folder-by-name-then-persist-its-ID scheme.
 *
 * Folder scheme (BackupPlanner): "EthelRedAi" → "Backups" →
 * the live bundle + "snapshots" → dated copies. drive.file means
 * every query here only ever sees files this app created.
 *
 * The transport is injected so the bench drives the decision
 * logic (folder resolve, create vs update, download) against a
 * fake wire; production uses HttpURLConnection with stated
 * timeouts. Methods throw IOException with the HTTP status in the
 * message — the worker turns that into a stated fall + retry.
 */
public final class DriveBackupClient {

    public static final String FILES_URL = "https://www.googleapis.com/drive/v3/files";
    public static final String UPLOAD_URL = "https://www.googleapis.com/upload/drive/v3/files";
    public static final String FOLDER_MIME = "application/vnd.google-apps.folder";
    public static final int CONNECT_TIMEOUT_MS = 15_000;
    public static final int READ_TIMEOUT_MS = 120_000;

    /** Where tokens come from — AT RUNTIME, per call. */
    public interface TokenSource {
        /** A fresh access token for the drive.file scope, or null when unavailable. */
        String token() throws Exception;
    }

    /** One HTTP exchange's outcome. */
    public static final class HttpResult {
        public final int status;
        public final byte[] body;

        public HttpResult(int status, byte[] body) {
            this.status = status;
            this.body = body == null ? new byte[0] : body;
        }

        public String text() {
            return new String(body, StandardCharsets.UTF_8);
        }
    }

    /** The wire, injectable for the bench. */
    public interface Transport {
        HttpResult exchange(String method, String url, String token,
                            String contentType, byte[] body) throws IOException;
    }

    /** Production transport: HttpURLConnection, bearer header, stated timeouts. */
    public static final Transport HTTP_TRANSPORT = (method, url, token, contentType, body) -> {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        try {
            conn.setRequestMethod(method);
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            if (token != null && !token.isEmpty()) {
                conn.setRequestProperty("Authorization", "Bearer " + token);
            }
            if (body != null) {
                conn.setDoOutput(true);
                if (contentType != null) conn.setRequestProperty("Content-Type", contentType);
                try (OutputStream out = conn.getOutputStream()) {
                    out.write(body);
                }
            }
            int code = conn.getResponseCode();
            InputStream stream = code >= 200 && code < 300
                    ? conn.getInputStream() : conn.getErrorStream();
            byte[] response = stream == null ? new byte[0] : readAll(stream);
            return new HttpResult(code, response);
        } finally {
            conn.disconnect();
        }
    };

    private final Transport transport;
    private final TokenSource tokenSource;

    public DriveBackupClient(Transport transport, TokenSource tokenSource) {
        this.transport = transport;
        this.tokenSource = tokenSource;
    }

    private String token() throws Exception {
        String token = tokenSource == null ? null : tokenSource.token();
        if (token == null || token.isEmpty()) {
            throw new IOException("no Drive token available at runtime");
        }
        return token;
    }

    // --- folders -------------------------------------------------------------

    /** Finds a folder by name under a parent (null parent = root). Null when absent. */
    public String findFolder(String name, String parentId) throws Exception {
        StringBuilder query = new StringBuilder();
        query.append("name = '").append(escapeQuery(name)).append("'");
        query.append(" and mimeType = '").append(FOLDER_MIME).append("'");
        if (parentId != null && !parentId.isEmpty()) {
            query.append(" and '").append(parentId).append("' in parents");
        }
        query.append(" and trashed = false");
        return firstFileId(query.toString());
    }

    /** Creates a folder under a parent (null parent = root) and returns its ID. */
    public String createFolder(String name, String parentId) throws Exception {
        JSONObject metadata = new JSONObject();
        metadata.put("name", name);
        metadata.put("mimeType", FOLDER_MIME);
        if (parentId != null && !parentId.isEmpty()) {
            metadata.put("parents", new JSONArray().put(parentId));
        }
        HttpResult result = transport.exchange("POST",
                FILES_URL + "?fields=id", token(),
                "application/json", metadata.toString().getBytes(StandardCharsets.UTF_8));
        requireOk(result, "create folder " + name);
        return new JSONObject(result.text()).getString("id");
    }

    /** Finds a folder by name, creating it when absent. */
    public String resolveFolder(String name, String parentId) throws Exception {
        String found = findFolder(name, parentId);
        return found != null ? found : createFolder(name, parentId);
    }

    // --- files ---------------------------------------------------------------

    /** Finds a file by name inside a folder. Null when absent. */
    public String findFile(String folderId, String name) throws Exception {
        String query = "name = '" + escapeQuery(name) + "' and '"
                + folderId + "' in parents and trashed = false";
        return firstFileId(query);
    }

    private String firstFileId(String query) throws Exception {
        String url = FILES_URL + "?q=" + URLEncoder.encode(query, "UTF-8")
                + "&fields=files(id,name)&spaces=drive";
        HttpResult result = transport.exchange("GET", url, token(), null, null);
        requireOk(result, "list files");
        JSONArray files = new JSONObject(result.text()).optJSONArray("files");
        if (files == null || files.length() == 0) return null;
        return files.getJSONObject(0).getString("id");
    }

    /**
     * Creates or updates {@code file} inside {@code folderId}
     * under {@code name} — the create/update decision is
     * BackupPlanner's, driven by whether the file already stands
     * there. Returns the Drive file ID.
     */
    public String uploadFile(String folderId, String name, File file) throws Exception {
        String existing = findFile(folderId, name);
        byte[] bytes = readAll(new FileInputStream(file));
        if (BackupPlanner.writeDecision(existing)
                == BackupPlanner.WriteDecision.CREATE) {
            return createMultipart(folderId, name, bytes);
        }
        return updateMultipart(existing, name, bytes);
    }

    /** Creates the file with a multipart body. Returns the new ID. */
    public String createMultipart(String folderId, String name, byte[] bytes) throws Exception {
        JSONObject metadata = new JSONObject();
        metadata.put("name", name);
        metadata.put("parents", new JSONArray().put(folderId));
        String boundary = "ethel_" + UUID.randomUUID();
        byte[] body = multipartBody(boundary, metadata.toString(), "application/zip", bytes);
        HttpResult result = transport.exchange("POST",
                UPLOAD_URL + "?uploadType=multipart&fields=id", token(),
                "multipart/related; boundary=" + boundary, body);
        requireOk(result, "create " + name);
        return new JSONObject(result.text()).getString("id");
    }

    /** Updates an existing file's content with a multipart PATCH. */
    public String updateMultipart(String fileId, String name, byte[] bytes) throws Exception {
        JSONObject metadata = new JSONObject();
        metadata.put("name", name);
        String boundary = "ethel_" + UUID.randomUUID();
        byte[] body = multipartBody(boundary, metadata.toString(), "application/zip", bytes);
        HttpResult result = transport.exchange("PATCH",
                UPLOAD_URL + "/" + fileId + "?uploadType=multipart&fields=id", token(),
                "multipart/related; boundary=" + boundary, body);
        requireOk(result, "update " + name);
        return fileId;
    }

    /** Downloads a file's bytes to a local file (restore's road). */
    public void downloadFile(String fileId, File target) throws Exception {
        HttpResult result = transport.exchange("GET",
                FILES_URL + "/" + fileId + "?alt=media", token(), null, null);
        requireOk(result, "download");
        File parent = target.getAbsoluteFile().getParentFile();
        if (parent != null && !parent.isDirectory()) parent.mkdirs();
        try (FileOutputStream out = new FileOutputStream(target)) {
            out.write(result.body);
        }
    }

    // --- helpers ---------------------------------------------------------------

    static byte[] multipartBody(String boundary, String metadataJson,
                                String mimeType, byte[] fileBytes) {
        byte[] head = ("--" + boundary + "\r\n"
                + "Content-Type: application/json; charset=UTF-8\r\n\r\n"
                + metadataJson + "\r\n"
                + "--" + boundary + "\r\n"
                + "Content-Type: " + mimeType + "\r\n\r\n")
                .getBytes(StandardCharsets.UTF_8);
        byte[] tail = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[head.length + fileBytes.length + tail.length];
        System.arraycopy(head, 0, out, 0, head.length);
        System.arraycopy(fileBytes, 0, out, head.length, fileBytes.length);
        System.arraycopy(tail, 0, out, head.length + fileBytes.length, tail.length);
        return out;
    }

    private static String escapeQuery(String value) {
        return value == null ? "" : value.replace("\\", "\\\\").replace("'", "\\'");
    }

    private static void requireOk(HttpResult result, String what) throws IOException {
        if (result.status < 200 || result.status >= 300) {
            String body = result.text();
            if (body.length() > 160) body = body.substring(0, 160);
            throw new IOException("Drive " + what + " failed: HTTP "
                    + result.status + " " + body);
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        try (InputStream input = in) {
            java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int read;
            while ((read = input.read(chunk)) != -1) buffer.write(chunk, 0, read);
            return buffer.toByteArray();
        }
    }
}
