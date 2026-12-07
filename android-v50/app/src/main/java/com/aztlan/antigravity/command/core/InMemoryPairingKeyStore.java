package com.aztlan.antigravity.command.core;

import javax.crypto.SecretKey;
import javax.crypto.KeyGenerator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** JVM/test implementation. Production Android builds should use KeystorePairingKeyStore. */
public final class InMemoryPairingKeyStore implements PairingKeyStore {
    private final Map<String, SecretKey> keys = new LinkedHashMap<>();
    @Override public synchronized SecretKey get(String unitId) { return keys.get(unitId); }
    @Override public synchronized void put(String unitId, SecretKey key) { keys.put(unitId, key); }
    @Override public synchronized SecretKey create(String unitId) {
        try {
            KeyGenerator g = KeyGenerator.getInstance("HmacSHA256");
            g.init(256);
            SecretKey key = g.generateKey();
            keys.put(unitId, key);
            return key;
        } catch (Exception e) { throw new IllegalStateException(e); }
    }
    @Override public synchronized boolean contains(String unitId) { return keys.containsKey(unitId); }
    @Override public synchronized Set<String> ids() { return Set.copyOf(keys.keySet()); }
}
