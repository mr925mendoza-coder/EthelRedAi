package com.aztlan.antigravity.command.protocol;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

/**
 * RED EYE message envelope, protocol "redeye-msg-v1" (spec sections 8-9).
 *
 * Transport-independent: the same envelope can later travel over local Wi-Fi,
 * a local network, the internet, or cellular data. Authentication is an
 * HMAC-SHA256 tag over the canonical form of the envelope, keyed by the
 * per-unit pairing key established at pairing time (spec sections 12-13).
 * No secrets are hard-coded here; keys are supplied by the pairing layer.
 *
 * NOTE: org.json is deliberately not used so the core stays runnable in
 * plain JVM unit tests. A canonical string form is used for signing, and a
 * minimal JSON writer is provided for logging/wire experiments.
 */
public final class RedEyeMessage {

    public static final String PROTOCOL = "redeye-msg-v1";

    public final String protocol = PROTOCOL;
    public final String messageId;
    public final String senderUnitId;
    public final String recipientUnitId;
    public final MessageType messageType;
    public final long createdAtMillis;
    public final long expiresAtMillis;
    public final long sequence;
    public final Map<String, String> payload;
    /** Hex HMAC-SHA256 over canonical(), set by sign(). Never log key material. */
    public String authTag;

    public RedEyeMessage(String senderUnitId, String recipientUnitId, MessageType messageType,
                         long createdAtMillis, long expiresAtMillis, long sequence,
                         Map<String, String> payload) {
        this(UUID.randomUUID().toString(), senderUnitId, recipientUnitId, messageType,
                createdAtMillis, expiresAtMillis, sequence, payload);
    }

    /** Wire-decoding constructor. The message ID is part of the authenticated envelope. */
    public RedEyeMessage(String messageId, String senderUnitId, String recipientUnitId, MessageType messageType,
                         long createdAtMillis, long expiresAtMillis, long sequence,
                         Map<String, String> payload) {
        if (messageId == null || messageId.isBlank()) throw new IllegalArgumentException("messageId");
        this.messageId = messageId;
        this.senderUnitId = senderUnitId;
        this.recipientUnitId = recipientUnitId;
        this.messageType = messageType;
        this.createdAtMillis = createdAtMillis;
        this.expiresAtMillis = expiresAtMillis;
        this.sequence = sequence;
        this.payload = payload == null ? new LinkedHashMap<>() : new LinkedHashMap<>(payload);
        this.authTag = "";
    }

    /** Copy constructor used by tests to tamper with a signed message. */
    public RedEyeMessage(RedEyeMessage other, Map<String, String> newPayload, String forcedMessageId) {
        this.messageId = forcedMessageId != null ? forcedMessageId : other.messageId;
        this.senderUnitId = other.senderUnitId;
        this.recipientUnitId = other.recipientUnitId;
        this.messageType = other.messageType;
        this.createdAtMillis = other.createdAtMillis;
        this.expiresAtMillis = other.expiresAtMillis;
        this.sequence = other.sequence;
        this.payload = newPayload == null ? new LinkedHashMap<>() : new LinkedHashMap<>(newPayload);
        this.authTag = other.authTag;
    }

    public boolean isExpired(long nowMillis) {
        return nowMillis > expiresAtMillis;
    }

    /** Deterministic signing form: header fields + payload sorted by key. */
    public String canonical() {
        StringBuilder sb = new StringBuilder();
        sb.append(protocol).append('|')
          .append(messageId).append('|')
          .append(senderUnitId).append('|')
          .append(recipientUnitId).append('|')
          .append(messageType.name()).append('|')
          .append(createdAtMillis).append('|')
          .append(expiresAtMillis).append('|')
          .append(sequence).append('|');
        Map<String, String> sorted = new TreeMap<>(payload);
        boolean first = true;
        for (Map.Entry<String, String> e : sorted.entrySet()) {
            if (!first) sb.append(',');
            sb.append(e.getKey()).append('=').append(e.getValue());
            first = false;
        }
        return sb.toString();
    }

    public void sign(byte[] pairingKey) {
        this.authTag = hmacHex(pairingKey, canonical());
    }

    /** Signs with a non-exportable Android Keystore SecretKey. */
    public void sign(SecretKey pairingKey) {
        this.authTag = hmacHex(pairingKey, canonical());
    }

    public boolean verifyAuth(byte[] pairingKey) {
        if (pairingKey == null || authTag == null || authTag.isEmpty()) return false;
        String expected = hmacHex(pairingKey, canonical());
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                authTag.getBytes(StandardCharsets.UTF_8));
    }

    /** Verifies using a non-exportable Android Keystore SecretKey. */
    public boolean verifyAuth(SecretKey pairingKey) {
        if (pairingKey == null || authTag == null || authTag.isEmpty()) return false;
        String expected = hmacHex(pairingKey, canonical());
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                authTag.getBytes(StandardCharsets.UTF_8));
    }

    static String hmacHex(byte[] key, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            byte[] raw = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(raw.length * 2);
            for (byte b : raw) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (Exception e) {
            throw new IllegalStateException("HmacSHA256 unavailable", e);
        }
    }

    static String hmacHex(SecretKey key, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            byte[] raw = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(raw.length * 2);
            for (byte b : raw) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (Exception e) {
            throw new IllegalStateException("HmacSHA256 unavailable", e);
        }
    }

    /** Minimal JSON rendering for logs/debug views. Never includes key material. */
    public String toJson() {
        StringBuilder sb = new StringBuilder();
        sb.append("{ \"protocol\": \"").append(protocol).append("\", ")
          .append("\"message_id\": \"").append(messageId).append("\", ")
          .append("\"sender_unit_id\": \"").append(senderUnitId).append("\", ")
          .append("\"recipient_unit_id\": \"").append(recipientUnitId).append("\", ")
          .append("\"message_type\": \"").append(messageType.name()).append("\", ")
          .append("\"created_at_ms\": ").append(createdAtMillis).append(", ")
          .append("\"expires_at_ms\": ").append(expiresAtMillis).append(", ")
          .append("\"sequence\": ").append(sequence).append(", ")
          .append("\"payload\": {");
        boolean first = true;
        for (Map.Entry<String, String> e : payload.entrySet()) {
            if (!first) sb.append(", ");
            sb.append("\"").append(escape(e.getKey())).append("\": \"")
              .append(escape(e.getValue())).append("\"");
            first = false;
        }
        sb.append("} }");
        return sb.toString();
    }

    private static String escape(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
