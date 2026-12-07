package com.aztlan.antigravity.command.core;

import com.aztlan.antigravity.command.protocol.MessageType;
import com.aztlan.antigravity.command.protocol.RedEyeMessage;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * Encrypted line protocol for the RED EYE Wi-Fi laboratory.
 *
 * The pairing key is a pre-shared 256-bit key established out-of-band for the
 * lab. AES-GCM provides confidentiality and integrity on the LAN. The RED EYE
 * message itself retains its HMAC authentication tag as a second protocol
 * layer. This is a development transport, not a replacement for a reviewed
 * production PKI/TLS deployment.
 */
public final class WifiWireCodec {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String REQ = "REQ1";
    private static final String RESP = "RESP1";

    private WifiWireCodec() {}

    public static String encodeRequest(RedEyeMessage msg, SecretKey pairingKey) {
        StringBuilder plain = new StringBuilder();
        plain.append(msg.protocol).append('\n')
             .append(msg.messageId).append('\n')
             .append(msg.senderUnitId).append('\n')
             .append(msg.recipientUnitId).append('\n')
             .append(msg.messageType.name()).append('\n')
             .append(msg.createdAtMillis).append('\n')
             .append(msg.expiresAtMillis).append('\n')
             .append(msg.sequence).append('\n')
             .append(msg.authTag).append('\n');
        Map<String,String> sorted = new TreeMap<>(msg.payload);
        plain.append(sorted.size()).append('\n');
        for (Map.Entry<String,String> e : sorted.entrySet()) {
            plain.append(b64(e.getKey())).append('\n').append(b64(e.getValue())).append('\n');
        }
        return REQ + ":" + encrypt(plain.toString().getBytes(StandardCharsets.UTF_8), pairingKey);
    }

    public static RedEyeMessage decodeRequest(String line, SecretKey pairingKey) {
        String plain = decryptLine(line, REQ, pairingKey);
        String[] a = plain.split("\\n", -1);
        int i=0;
        String protocol=a[i++];
        String id=a[i++], sender=a[i++], recipient=a[i++];
        MessageType type=MessageType.valueOf(a[i++]);
        long created=Long.parseLong(a[i++]), expires=Long.parseLong(a[i++]), seq=Long.parseLong(a[i++]);
        String auth=a[i++];
        int n=Integer.parseInt(a[i++]);
        Map<String,String> payload=new LinkedHashMap<>();
        for(int k=0;k<n;k++) payload.put(unb64(a[i++]), unb64(a[i++]));
        if(!RedEyeMessage.PROTOCOL.equals(protocol)) throw new IllegalArgumentException("protocol");
        RedEyeMessage m = new RedEyeMessage(id, sender, recipient, type, created, expires, seq, payload);
        m.authTag=auth;
        return m;
    }

    public static String encodeResponse(PilotAgent.Result result, SecretKey pairingKey) {
        StringBuilder plain=new StringBuilder();
        plain.append(result.accepted).append('\n').append(result.code).append('\n');
        Map<String,String> sorted=new TreeMap<>(result.payload);
        plain.append(sorted.size()).append('\n');
        for(Map.Entry<String,String> e:sorted.entrySet()) plain.append(b64(e.getKey())).append('\n').append(b64(e.getValue())).append('\n');
        return RESP+":"+encrypt(plain.toString().getBytes(StandardCharsets.UTF_8), pairingKey);
    }

    public static PilotAgent.Result decodeResponse(String line, SecretKey pairingKey) {
        String plain=decryptLine(line, RESP, pairingKey);
        String[] a=plain.split("\\n",-1); int i=0;
        boolean accepted=Boolean.parseBoolean(a[i++]); String code=a[i++]; int n=Integer.parseInt(a[i++]);
        Map<String,String> payload=new LinkedHashMap<>();
        for(int k=0;k<n;k++) payload.put(unb64(a[i++]),unb64(a[i++]));
        return PilotAgent.Result.fromWire(accepted,code,payload);
    }

    private static String encrypt(byte[] plain, SecretKey key) {
        try {
            byte[] nonce=new byte[12]; RANDOM.nextBytes(nonce);
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, aesKey(key), new GCMParameterSpec(128,nonce));
            byte[] ct=c.doFinal(plain);
            byte[] out=new byte[nonce.length+ct.length];
            System.arraycopy(nonce,0,out,0,nonce.length); System.arraycopy(ct,0,out,nonce.length,ct.length);
            return Base64.getEncoder().encodeToString(out);
        } catch(Exception e){ throw new IllegalStateException("Wi-Fi encryption failed",e); }
    }
    private static String decryptLine(String line,String prefix,SecretKey key){
        if(line==null || !line.startsWith(prefix+":")) throw new IllegalArgumentException("bad wire prefix");
        try{
            byte[] all=Base64.getDecoder().decode(line.substring(prefix.length()+1));
            if(all.length<28) throw new IllegalArgumentException("short frame");
            byte[] nonce=new byte[12]; System.arraycopy(all,0,nonce,0,12);
            byte[] ct=new byte[all.length-12]; System.arraycopy(all,12,ct,0,ct.length);
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE,aesKey(key),new GCMParameterSpec(128,nonce));
            return new String(c.doFinal(ct),StandardCharsets.UTF_8);
        }catch(Exception e){ throw new IllegalArgumentException("invalid encrypted Wi-Fi frame",e); }
    }
    // LAB-ONLY KEY DERIVATION (flagged in the V1.4.1 fix list, 2026-10-29):
    // the XOR-with-a-fixed-hash derivation below is NOT a standard KDF.
    // It is acceptable only inside this development lab. Before any non-lab
    // use, replace it with HKDF-SHA256 over the raw key (and record the
    // change in the build status). Do not present this as production crypto.
    private static SecretKey aesKey(SecretKey k){
        try{
            byte[] raw=k.getEncoded();
            if(raw==null) throw new IllegalArgumentException("pairing key is non-exportable; use a lab transport key copy");
            byte[] digest=MessageDigest.getInstance("SHA-256").digest(("RED-EYE-WIFI-AES-V1".getBytes(StandardCharsets.UTF_8)));
            byte[] derived=new byte[32]; for(int i=0;i<32;i++) derived[i]=(byte)(raw[i%raw.length]^digest[i]);
            return new SecretKeySpec(derived,"AES");
        }catch(Exception e){ throw new IllegalStateException(e); }
    }
    private static String b64(String s){return Base64.getEncoder().encodeToString((s==null?"":s).getBytes(StandardCharsets.UTF_8));}
    private static String unb64(String s){return new String(Base64.getDecoder().decode(s),StandardCharsets.UTF_8);}

}
