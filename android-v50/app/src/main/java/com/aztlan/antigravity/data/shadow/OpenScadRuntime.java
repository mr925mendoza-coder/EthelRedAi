package com.aztlan.antigravity.data.shadow;

import android.content.Context;
import android.content.res.AssetManager;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/* JADX INFO: loaded from: classes.dex */
class OpenScadRuntime {
    private final Context appContext;
    private volatile boolean prepared;
    private final File projectsDir;
    private final File rendersDir;
    private final File runtimeBin;
    private final File runtimeFontConfig;
    private final File runtimeHome;
    private final File runtimeLib;
    private final File runtimeOpenScadPath;
    private final File runtimeRoot;
    private final File userLibrariesDir;
    private final File userLibrarySourcesDir;

    static class RenderResult {
        final long durationMs;
        final String error;
        final String log;
        final File pngFile;
        final File stlFile;
        final boolean success;

        RenderResult(boolean z, File file, File file2, String str, String str2, long j) {
            this.success = z;
            this.stlFile = file;
            this.pngFile = file2;
            this.log = str;
            this.error = str2;
            this.durationMs = j;
        }
    }

    private static class ExecResult {
        final int exitCode;
        final String output;
        final boolean timedOut;

        ExecResult(int i, String str, boolean z) {
            this.exitCode = i;
            this.output = str;
            this.timedOut = z;
        }
    }

    private static class StreamDrainer implements Runnable {
        private final InputStream input;
        private final ByteArrayOutputStream output;

        StreamDrainer(InputStream inputStream, ByteArrayOutputStream byteArrayOutputStream) {
            this.input = inputStream;
            this.output = byteArrayOutputStream;
        }

        @Override // java.lang.Runnable
        public void run() {
            byte[] bArr = new byte[8192];
            while (true) {
                try {
                    int i = this.input.read(bArr);
                    if (i != -1) {
                        this.output.write(bArr, 0, i);
                    } else {
                        return;
                    }
                } catch (IOException e) {
                    return;
                }
            }
        }
    }

    OpenScadRuntime(Context context) {
        this.appContext = context.getApplicationContext();
        this.runtimeRoot = new File(this.appContext.getFilesDir(), "runtime");
        this.runtimeBin = new File(this.runtimeRoot, "bin");
        this.runtimeLib = new File(this.runtimeRoot, "lib");
        this.runtimeHome = new File(this.runtimeRoot, "home");
        this.runtimeFontConfig = new File(this.runtimeRoot, "etc/fonts");
        this.runtimeOpenScadPath = new File(this.runtimeRoot, "share/openscad/libraries");
        this.userLibrariesDir = new File(this.appContext.getFilesDir(), "libraries");
        this.userLibrarySourcesDir = new File(this.appContext.getFilesDir(), "library_sources");
        this.projectsDir = new File(this.appContext.getFilesDir(), "projects");
        this.rendersDir = new File(this.appContext.getFilesDir(), "renders");
        this.userLibrariesDir.mkdirs();
        this.userLibrarySourcesDir.mkdirs();
        this.projectsDir.mkdirs();
        this.rendersDir.mkdirs();
    }

    File getProjectsDir() {
        return this.projectsDir;
    }

    File getRuntimeRoot() {
        return this.runtimeRoot;
    }

    File getRuntimeBinDir() {
        return this.runtimeBin;
    }

    synchronized void markRuntimeUnprepared() {
        this.prepared = false;
    }

    synchronized void resetRuntimeToBundled() throws IOException {
        this.prepared = false;
        deleteRecursively(this.runtimeRoot);
        prepareRuntime();
    }

    File getRendersDir() {
        return this.rendersDir;
    }

    File getUserLibrariesDir() {
        return this.userLibrariesDir;
    }

    File getUserLibrarySourcesDir() {
        return this.userLibrarySourcesDir;
    }

    synchronized void prepareRuntime() throws IOException {
        File file = new File(this.runtimeRoot, ".ready");
        File file2 = new File(this.runtimeBin, "openscad");
        if (!this.prepared || !file.exists() || !file2.exists() || !file2.canExecute()) {
            this.prepared = false;
            if (file.exists() && file2.exists() && file2.canExecute()) {
                this.prepared = true;
            } else {
                deleteRecursively(this.runtimeRoot);
                if (!this.runtimeRoot.mkdirs()) {
                    throw new IOException("Could not create runtime directory: " + this.runtimeRoot);
                }
                copyAssetTree(this.appContext.getAssets(), "runtime", this.runtimeRoot);
                if (!this.runtimeHome.exists()) {
                    this.runtimeHome.mkdirs();
                }
                if (!file2.exists()) {
                    throw new IOException("Bundled openscad binary missing after extraction");
                }
                if (!file2.setExecutable(true, true)) {
                    throw new IOException("Could not mark openscad binary as executable");
                }
                FileOutputStream fileOutputStream = new FileOutputStream(file);
                fileOutputStream.write(Long.toString(System.currentTimeMillis()).getBytes(StandardCharsets.UTF_8));
                fileOutputStream.close();
                this.prepared = true;
            }
        }
    }

    RenderResult render(String str, String str2) {
        long jCurrentTimeMillis = System.currentTimeMillis();
        try {
            prepareRuntime();
            String strSanitizeName = sanitizeName(str2);
            if (strSanitizeName.isEmpty()) {
                strSanitizeName = "model";
            }
            String strMd5Short = md5Short(str);
            File file = new File(this.rendersDir, strSanitizeName + "_" + strMd5Short + ".scad");
            File file2 = new File(this.rendersDir, strSanitizeName + "_" + strMd5Short + ".stl");
            writeText(file, str);
            ArrayList arrayList = new ArrayList();
            arrayList.add("-q");
            arrayList.add("--export-format=binstl");
            arrayList.add("-o");
            arrayList.add(file2.getAbsolutePath());
            arrayList.add(file.getAbsolutePath());
            ExecResult execResultRunOpenScad = runOpenScad(arrayList, 180L);
            if (execResultRunOpenScad.timedOut) {
                return new RenderResult(false, null, null, execResultRunOpenScad.output, "Render timed out", System.currentTimeMillis() - jCurrentTimeMillis);
            }
            if (execResultRunOpenScad.exitCode != 0 || !file2.exists()) {
                return new RenderResult(false, null, null, execResultRunOpenScad.output, (execResultRunOpenScad.output == null || execResultRunOpenScad.output.trim().isEmpty()) ? "OpenSCAD failed to produce STL" : execResultRunOpenScad.output, System.currentTimeMillis() - jCurrentTimeMillis);
            }
            StringBuilder sb = new StringBuilder();
            if (execResultRunOpenScad.output != null && !execResultRunOpenScad.output.trim().isEmpty()) {
                sb.append(execResultRunOpenScad.output.trim());
                sb.append('\n');
            }
            sb.append("STL generated for native viewer.");
            return new RenderResult(true, file2, null, sb.toString(), null, System.currentTimeMillis() - jCurrentTimeMillis);
        } catch (Exception e) {
            return new RenderResult(false, null, null, "", e.getMessage(), System.currentTimeMillis() - jCurrentTimeMillis);
        }
    }

    private ExecResult runOpenScad(List<String> list, long j) throws InterruptedException, IOException {
        File file = new File(this.runtimeBin, "openscad");
        ArrayList arrayList = new ArrayList();
        arrayList.add(file.getAbsolutePath());
        arrayList.addAll(list);
        try {
            return runCommand(arrayList, j);
        } catch (IOException e) {
            if (!isPermissionDenied(e)) {
                throw e;
            }
            File file2 = new File("/system/bin/linker64");
            if (!file2.exists()) {
                throw e;
            }
            ArrayList arrayList2 = new ArrayList();
            arrayList2.add(file2.getAbsolutePath());
            arrayList2.add(file.getAbsolutePath());
            arrayList2.addAll(list);
            try {
                return runCommand(arrayList2, j);
            } catch (IOException e2) {
                throw new IOException("OpenSCAD launch failed. Direct exec denied and linker fallback failed: " + e2.getMessage(), e2);
            }
        }
    }

    private ExecResult runCommand(List<String> list, long j) throws InterruptedException, IOException {
        ProcessBuilder processBuilder = new ProcessBuilder(list);
        processBuilder.directory(this.runtimeRoot);
        processBuilder.redirectErrorStream(true);
        Map<String, String> mapEnvironment = processBuilder.environment();
        mapEnvironment.put("LD_LIBRARY_PATH", this.runtimeLib.getAbsolutePath() + ":" + this.appContext.getApplicationInfo().nativeLibraryDir);
        mapEnvironment.put("HOME", this.runtimeHome.getAbsolutePath());
        String absolutePath = this.runtimeOpenScadPath.getAbsolutePath();
        if (this.userLibrariesDir.exists()) {
            absolutePath = this.userLibrariesDir.getAbsolutePath() + ":" + absolutePath;
        }
        mapEnvironment.put("OPENSCADPATH", absolutePath);
        mapEnvironment.put("TMPDIR", this.appContext.getCacheDir().getAbsolutePath());
        mapEnvironment.put("FONTCONFIG_PATH", this.runtimeFontConfig.getAbsolutePath());
        mapEnvironment.put("FONTCONFIG_FILE", new File(this.runtimeFontConfig, "fonts.conf").getAbsolutePath());
        mapEnvironment.put("LANG", "C.UTF-8");
        Process processStart = processBuilder.start();
        ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
        Thread thread = new Thread(new StreamDrainer(processStart.getInputStream(), byteArrayOutputStream), "openscad-output-drainer");
        thread.start();
        if (!processStart.waitFor(j, TimeUnit.SECONDS)) {
            processStart.destroyForcibly();
            thread.join(1000L);
            return new ExecResult(-1, byteArrayOutputStream.toString(StandardCharsets.UTF_8.name()), true);
        }
        thread.join(1000L);
        return new ExecResult(processStart.exitValue(), byteArrayOutputStream.toString(StandardCharsets.UTF_8.name()), false);
    }

    private static boolean isPermissionDenied(IOException iOException) {
        String message = iOException.getMessage();
        if (message == null) {
            return false;
        }
        String lowerCase = message.toLowerCase();
        return lowerCase.contains("permission denied") || lowerCase.contains("error=13");
    }

    private static void writeText(File file, String str) throws IOException {
        File parentFile = file.getParentFile();
        if (parentFile != null && !parentFile.exists()) {
            parentFile.mkdirs();
        }
        FileOutputStream fileOutputStream = new FileOutputStream(file, false);
        fileOutputStream.write(str.getBytes(StandardCharsets.UTF_8));
        fileOutputStream.close();
    }

    private static String sanitizeName(String str) {
        if (str == null) {
            return "";
        }
        if (str.endsWith(".scad")) {
            str = str.substring(0, str.length() - 5);
        }
        return str.replaceAll("[^a-zA-Z0-9_-]", "_");
    }

    private static String md5Short(String str) {
        try {
            byte[] bArrDigest = MessageDigest.getInstance("MD5").digest(str.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : bArrDigest) {
                sb.append(String.format("%02x", Byte.valueOf(b)));
            }
            return sb.substring(0, 10);
        } catch (NoSuchAlgorithmException e) {
            return Long.toHexString(System.currentTimeMillis());
        }
    }

    private static void copyAssetTree(AssetManager assetManager, String str, File file) throws IOException {
        String[] list = assetManager.list(str);
        if (list == null || list.length == 0) {
            copyAssetFile(assetManager, str, file);
            return;
        }
        if (!file.exists() && !file.mkdirs()) {
            throw new IOException("Could not create directory " + file);
        }
        for (String str2 : list) {
            String str3 = str + "/" + str2;
            File file2 = new File(file, str2);
            String[] list2 = assetManager.list(str3);
            if (list2 != null && list2.length > 0) {
                copyAssetTree(assetManager, str3, file2);
            } else {
                copyAssetFile(assetManager, str3, file2);
            }
        }
    }

    private static void copyAssetFile(AssetManager assetManager, String str, File file) throws IOException {
        File parentFile = file.getParentFile();
        if (parentFile != null && !parentFile.exists() && !parentFile.mkdirs()) {
            throw new IOException("Could not create parent dir for " + file);
        }
        InputStream inputStreamOpen = assetManager.open(str);
        FileOutputStream fileOutputStream = new FileOutputStream(file);
        byte[] bArr = new byte[8192];
        while (true) {
            int i = inputStreamOpen.read(bArr);
            if (i != -1) {
                fileOutputStream.write(bArr, 0, i);
            } else {
                fileOutputStream.flush();
                fileOutputStream.close();
                inputStreamOpen.close();
                return;
            }
        }
    }

    private static void deleteRecursively(File file) throws IOException {
        File[] fileArrListFiles;
        if (file.exists()) {
            if (file.isDirectory() && (fileArrListFiles = file.listFiles()) != null) {
                for (File file2 : fileArrListFiles) {
                    deleteRecursively(file2);
                }
            }
            if (!file.delete()) {
                throw new IOException("Failed deleting " + file);
            }
        }
    }

    String readProject(String str) throws IOException {
        int i;
        File file = new File(this.projectsDir, str);
        FileInputStream fileInputStream = new FileInputStream(file);
        byte[] bArr = new byte[(int) file.length()];
        int i2 = 0;
        while (i2 < bArr.length && (i = fileInputStream.read(bArr, i2, bArr.length - i2)) >= 0) {
            i2 += i;
        }
        fileInputStream.close();
        return new String(bArr, 0, i2, StandardCharsets.UTF_8);
    }

    void writeProject(String str, String str2) throws IOException {
        writeText(new File(this.projectsDir, str), str2);
    }

    boolean deleteProject(String str) {
        File file = new File(this.projectsDir, str);
        return !file.exists() || file.delete();
    }
}
