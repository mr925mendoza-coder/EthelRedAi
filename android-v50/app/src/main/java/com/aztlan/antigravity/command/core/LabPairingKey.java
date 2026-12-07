package com.aztlan.antigravity.command.core;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.security.SecureRandom;

/** Utilities for V1.4.1 lab-only pre-shared keys. Never use these as production identity management. */
public final class LabPairingKey {
    private LabPairingKey() {}
    public static SecretKey fromHex(String hex) {
        if (hex == null || hex.length() != 64) throw new IllegalArgumentException("pairing key must be 64 hex characters");
        byte[] b=new byte[32];
        for(int i=0;i<32;i++) b[i]=(byte)Integer.parseInt(hex.substring(i*2,i*2+2),16);
        return new SecretKeySpec(b,"HmacSHA256");
    }
    public static String randomHex() {
        byte[] b=new byte[32]; new SecureRandom().nextBytes(b); StringBuilder s=new StringBuilder(64);
        for(byte x:b) s.append(String.format("%02x",x)); return s.toString();
    }
}
