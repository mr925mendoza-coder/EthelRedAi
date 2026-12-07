package com.aztlan.antigravity.command.core;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

import java.security.KeyStore;

/**
 * Android Keystore-backed HMAC keys. Keys are non-exportable: RED EYE asks the
 * keystore to perform HMAC operations instead of copying raw key bytes into
 * app persistence.
 */
public final class KeystorePairingKeyStore implements PairingKeyStore {
    private static final String ANDROID_KEYSTORE = "AndroidKeyStore";
    private static final String PREFIX = "redeye_pair_";

    private final KeyStore keyStore;

    public KeystorePairingKeyStore() {
        try {
            keyStore = KeyStore.getInstance(ANDROID_KEYSTORE);
            keyStore.load(null);
        } catch (Exception e) {
            throw new IllegalStateException("Unable to open Android Keystore", e);
        }
    }

    @Override public synchronized SecretKey get(String unitId) {
        try {
            java.security.Key key = keyStore.getKey(alias(unitId), null);
            return key instanceof SecretKey ? (SecretKey) key : null;
        } catch (Exception e) {
            throw new IllegalStateException("Unable to read pairing key", e);
        }
    }

    @Override public synchronized void put(String unitId, SecretKey ignored) {
        try {
            if (get(unitId) != null) return;
            KeyGenerator generator = KeyGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_HMAC_SHA256, ANDROID_KEYSTORE);
            generator.init(new KeyGenParameterSpec.Builder(alias(unitId),
                    KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .build());
            generator.generateKey();
        } catch (Exception e) {
            throw new IllegalStateException("Unable to create pairing key", e);
        }
    }

    @Override public synchronized SecretKey create(String unitId) { return generate(unitId); }

    /** Generates a new key and replaces any existing alias. */
    public synchronized SecretKey generate(String unitId) {
        try {
            keyStore.deleteEntry(alias(unitId));
            KeyGenerator generator = KeyGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_HMAC_SHA256, ANDROID_KEYSTORE);
            generator.init(new KeyGenParameterSpec.Builder(alias(unitId),
                    KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .build());
            return generator.generateKey();
        } catch (Exception e) {
            throw new IllegalStateException("Unable to generate pairing key", e);
        }
    }

    @Override public synchronized boolean contains(String unitId) { return get(unitId) != null; }

    @Override public synchronized Set<String> ids() {
        try {
            Set<String> result = new HashSet<>();
            java.util.Enumeration<String> aliases = keyStore.aliases();
            while (aliases.hasMoreElements()) {
                String alias = aliases.nextElement();
                if (alias.startsWith(PREFIX)) result.add(alias.substring(PREFIX.length()));
            }
            return Collections.unmodifiableSet(result);
        } catch (Exception e) {
            throw new IllegalStateException("Unable to enumerate pairing keys", e);
        }
    }

    private static String alias(String unitId) {
        return PREFIX + unitId.replaceAll("[^A-Za-z0-9_.-]", "_");
    }
}
