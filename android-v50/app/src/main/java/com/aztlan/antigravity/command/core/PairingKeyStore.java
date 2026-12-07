package com.aztlan.antigravity.command.core;

import javax.crypto.SecretKey;
import java.util.Set;

/**
 * Storage boundary for per-Pilot authentication keys.
 *
 * The core never decides where secrets live. JVM tests can use an in-memory
 * implementation; Android production code uses Android Keystore-backed keys.
 */
public interface PairingKeyStore {
    SecretKey get(String unitId);
    void put(String unitId, SecretKey key);
    SecretKey create(String unitId);
    boolean contains(String unitId);
    Set<String> ids();
}
