package com.aztlan.antigravity.command.protocol.payload;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Typed pairing-handshake payloads (V1.2 fix — these were missing from the
 * AI Studio Phase 1 output and from V1.1).
 *
 * Pairing flow (spec section 13): the Command unit sends a PairRequest; the
 * Pilot answers PairResponse only after explicit operator approval on the
 * Pilot side; the AuthProof then binds the pairing to the per-unit key
 * established during pairing WITHOUT ever putting key material in a message.
 * A public-key fingerprint (a hash label, not secret material) may travel;
 * raw keys never do.
 *
 * Every payload validates on construction-from-map: missing or malformed
 * fields throw IllegalArgumentException so a bad handshake fails closed.
 */
public final class PairingPayloads {

    private PairingPayloads() {}

    // ---------- PairRequest ----------

    public static final class PairRequest {
        public final String pairingId;
        public final String requesterUnitId;
        public final String targetUnitId;
        /** COMMAND or PILOT — the role the target will serve. */
        public final String targetRole;
        public final long expiresAtMillis;

        public PairRequest(String pairingId, String requesterUnitId, String targetUnitId,
                           String targetRole, long expiresAtMillis) {
            this.pairingId = require(pairingId, "pairing_id");
            this.requesterUnitId = require(requesterUnitId, "requester_unit_id");
            this.targetUnitId = require(targetUnitId, "target_unit_id");
            if (!"COMMAND".equals(targetRole) && !"PILOT".equals(targetRole)) {
                throw new IllegalArgumentException("target_role must be COMMAND or PILOT");
            }
            this.targetRole = targetRole;
            this.expiresAtMillis = expiresAtMillis;
        }

        public Map<String, String> toMap() {
            Map<String, String> m = new LinkedHashMap<>();
            m.put("pairing_id", pairingId);
            m.put("requester_unit_id", requesterUnitId);
            m.put("target_unit_id", targetUnitId);
            m.put("target_role", targetRole);
            m.put("expires_at", String.valueOf(expiresAtMillis));
            return m;
        }

        public static PairRequest fromMap(Map<String, String> m) {
            return new PairRequest(
                    require(m.get("pairing_id"), "pairing_id"),
                    require(m.get("requester_unit_id"), "requester_unit_id"),
                    require(m.get("target_unit_id"), "target_unit_id"),
                    require(m.get("target_role"), "target_role"),
                    parseLong(m.get("expires_at"), "expires_at"));
        }

        public boolean isExpired(long nowMillis) { return nowMillis > expiresAtMillis; }
    }

    // ---------- PairResponse ----------

    public static final class PairResponse {
        public final String pairingId;
        public final String responderUnitId;
        public final boolean accepted;
        /** e.g. OPERATOR_APPROVED, OPERATOR_DECLINED, EXPIRED, WRONG_TARGET */
        public final String reason;
        /** Hash label of the responder's public identity. NOT key material. */
        public final String identityFingerprint;

        public PairResponse(String pairingId, String responderUnitId, boolean accepted,
                            String reason, String identityFingerprint) {
            this.pairingId = require(pairingId, "pairing_id");
            this.responderUnitId = require(responderUnitId, "responder_unit_id");
            this.accepted = accepted;
            this.reason = require(reason, "reason");
            this.identityFingerprint = identityFingerprint == null ? "" : identityFingerprint;
            if (accepted && this.identityFingerprint.isEmpty()) {
                throw new IllegalArgumentException("accepted pairing requires identity_fingerprint");
            }
        }

        public Map<String, String> toMap() {
            Map<String, String> m = new LinkedHashMap<>();
            m.put("pairing_id", pairingId);
            m.put("responder_unit_id", responderUnitId);
            m.put("accepted", String.valueOf(accepted));
            m.put("reason", reason);
            m.put("identity_fingerprint", identityFingerprint);
            return m;
        }

        public static PairResponse fromMap(Map<String, String> m) {
            String acc = require(m.get("accepted"), "accepted");
            if (!"true".equals(acc) && !"false".equals(acc)) {
                throw new IllegalArgumentException("accepted must be true or false");
            }
            return new PairResponse(
                    require(m.get("pairing_id"), "pairing_id"),
                    require(m.get("responder_unit_id"), "responder_unit_id"),
                    Boolean.parseBoolean(acc),
                    require(m.get("reason"), "reason"),
                    m.getOrDefault("identity_fingerprint", ""));
        }
    }

    // ---------- AuthProof ----------

    /**
     * Challenge-response proof for the pairing handshake: the responder
     * proves possession of the pairing key by returning an HMAC tag over the
     * challenge nonce. The key itself is never transmitted.
     */
    public static final class AuthProof {
        public final String pairingId;
        public final String challengeNonce;
        public final String algorithm; // HMAC-SHA256 in redeye-msg-v1
        public final String responseTagHex;

        public AuthProof(String pairingId, String challengeNonce, String algorithm, String responseTagHex) {
            this.pairingId = require(pairingId, "pairing_id");
            this.challengeNonce = require(challengeNonce, "challenge_nonce");
            if (!"HMAC-SHA256".equals(algorithm)) {
                throw new IllegalArgumentException("algorithm must be HMAC-SHA256");
            }
            this.algorithm = algorithm;
            this.responseTagHex = require(responseTagHex, "response_tag");
        }

        public Map<String, String> toMap() {
            Map<String, String> m = new LinkedHashMap<>();
            m.put("pairing_id", pairingId);
            m.put("challenge_nonce", challengeNonce);
            m.put("algorithm", algorithm);
            m.put("response_tag", responseTagHex);
            return m;
        }

        public static AuthProof fromMap(Map<String, String> m) {
            return new AuthProof(
                    require(m.get("pairing_id"), "pairing_id"),
                    require(m.get("challenge_nonce"), "challenge_nonce"),
                    require(m.get("algorithm"), "algorithm"),
                    require(m.get("response_tag"), "response_tag"));
        }
    }

    // ---------- validation helpers ----------

    static String require(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("missing or blank field: " + field);
        }
        return value;
    }

    static long parseLong(String value, String field) {
        require(value, field);
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("field is not a valid long: " + field);
        }
    }
}
