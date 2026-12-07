package com.aztlan.antigravity.command.core;

import com.aztlan.antigravity.command.protocol.RedEyeMessage;

import javax.crypto.SecretKey;
import java.io.*;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.concurrent.TimeUnit;

/**
 * RED EYE V1.4.1 real local-network transport.
 *
 * It connects to a Pilot Lab endpoint over TCP, sends one encrypted RED EYE
 * frame, and waits for one encrypted response. The pairing key is a lab
 * pre-shared key. V1.4.1 is intentionally request/response and local-LAN only;
 * production fleet networking should move to a reviewed TLS/mTLS service.
 */
public final class WifiTransport implements Transport {
    private static final int MAX_FRAME_CHARS = 64 * 1024;
    public static final int DEFAULT_PORT = 47821;
    private final String peerId;
    private final String host;
    private final int port;
    private final SecretKey pairingKey;
    private int connectTimeoutMs = 2500;
    private int readTimeoutMs = 5000;

    public WifiTransport(String peerId) {
        throw new IllegalArgumentException("V1.4.1 requires host, port, and lab pairing key");
    }

    public WifiTransport(String peerId, String host, int port, SecretKey pairingKey) {
        if (peerId == null || peerId.isBlank()) throw new IllegalArgumentException("peerId required");
        if (host == null || host.isBlank()) throw new IllegalArgumentException("host required");
        if (port < 1 || port > 65535) throw new IllegalArgumentException("invalid port");
        if (pairingKey == null) throw new IllegalArgumentException("pairingKey required");
        this.peerId=peerId; this.host=host; this.port=port; this.pairingKey=pairingKey;
    }

    public WifiTransport timeouts(int connectMs, int readMs) {
        this.connectTimeoutMs=connectMs; this.readTimeoutMs=readMs; return this;
    }

    @Override public PilotAgent.Result deliver(PilotAgent unusedLocalPilot, RedEyeMessage msg, long nowMillis, EventLog log) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), connectTimeoutMs);
            socket.setSoTimeout(readTimeoutMs);
            BufferedWriter out=new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), java.nio.charset.StandardCharsets.UTF_8));
            BufferedReader in=new BufferedReader(new InputStreamReader(socket.getInputStream(), java.nio.charset.StandardCharsets.UTF_8));
            out.write(WifiWireCodec.encodeRequest(msg,pairingKey)); out.newLine(); out.flush();
            String line=readLimitedLine(in);
            if(line==null) {
                if(log!=null) log.add(nowMillis,"WIFI_NO_ACK",peerId,"connection closed before response");
                return PilotAgent.Result.noAck();
            }
            PilotAgent.Result result=WifiWireCodec.decodeResponse(line,pairingKey);
            if(log!=null) log.add(nowMillis,"WIFI_RESPONSE",peerId,result.code);
            return result;
        } catch (IOException | RuntimeException e) {
            if(log!=null) log.add(nowMillis,"WIFI_TRANSPORT_ERROR",peerId,e.getClass().getSimpleName()+": "+e.getMessage());
            return PilotAgent.Result.noAck();
        }
    }

    private static String readLimitedLine(BufferedReader in) throws IOException {
        StringBuilder sb = new StringBuilder();
        int ch;
        while ((ch = in.read()) != -1) {
            if (ch == '\n') return sb.toString();
            if (ch != '\r') {
                if (sb.length() >= MAX_FRAME_CHARS) throw new IOException("frame too large");
                sb.append((char) ch);
            }
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    public String getPeerId(){return peerId;}
    public String getHost(){return host;}
    public int getPort(){return port;}
}
