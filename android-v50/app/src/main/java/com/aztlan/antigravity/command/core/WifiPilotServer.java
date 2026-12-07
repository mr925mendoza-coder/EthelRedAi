package com.aztlan.antigravity.command.core;

import com.aztlan.antigravity.command.protocol.RedEyeMessage;

import javax.crypto.SecretKey;
import java.io.*;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** V1.4.1 Android Pilot-side LAN server. SIMULATION ONLY. */
public final class WifiPilotServer implements AutoCloseable {
    private static final int MAX_FRAME_CHARS = 64 * 1024;
    private static final int SOCKET_READ_TIMEOUT_MS = 5000;
    private final PilotAgent pilot;
    private final SecretKey pairingKey;
    private final EventLog log;
    private final int port;
    private final ExecutorService workers=Executors.newCachedThreadPool();
    private volatile boolean running;
    private ServerSocket server;

    public WifiPilotServer(PilotAgent pilot, SecretKey pairingKey, EventLog log, int port) {
        if(pilot==null || pairingKey==null) throw new IllegalArgumentException();
        this.pilot=pilot; this.pairingKey=pairingKey; this.pilot.setPairingKey(pairingKey); this.log=log; this.port=port;
    }
    public synchronized void start() throws IOException {
        if(running) return;
        server=new ServerSocket(port); running=true;
        workers.submit(() -> { while(running) { try { Socket s=server.accept(); s.setSoTimeout(SOCKET_READ_TIMEOUT_MS); workers.submit(() -> handle(s)); } catch(IOException e){ if(running && log!=null) log.add(System.currentTimeMillis(),"WIFI_SERVER_ERROR",pilot.unitId(),e.toString()); } } });
        if(log!=null) log.add(System.currentTimeMillis(),"WIFI_SERVER_STARTED",pilot.unitId(),"port="+port);
    }
    private void handle(Socket socket) {
        try(Socket s=socket; BufferedReader in=new BufferedReader(new InputStreamReader(s.getInputStream(),StandardCharsets.UTF_8)); BufferedWriter out=new BufferedWriter(new OutputStreamWriter(s.getOutputStream(),StandardCharsets.UTF_8))) {
            String line=readLimitedLine(in); if(line==null) return;
            RedEyeMessage msg=WifiWireCodec.decodeRequest(line,pairingKey);
            PilotAgent.Result result=pilot.receive(msg,System.currentTimeMillis(),log);
            out.write(WifiWireCodec.encodeResponse(result,pairingKey)); out.newLine(); out.flush();
        } catch(Exception e) { if(log!=null) log.add(System.currentTimeMillis(),"WIFI_REQUEST_REJECTED",pilot.unitId(),e.getClass().getSimpleName()); }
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

    public boolean isRunning(){return running;}
    public int port(){return port;}
    public int boundPort(){ return server == null ? -1 : server.getLocalPort(); }
    @Override public synchronized void close(){ running=false; try{if(server!=null)server.close();}catch(IOException ignored){} workers.shutdownNow(); if(log!=null)log.add(System.currentTimeMillis(),"WIFI_SERVER_STOPPED",pilot.unitId(),""); }
}
