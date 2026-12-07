package com.aztlan.antigravity.data.shadow;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

/* JADX INFO: loaded from: classes.dex */
class StlParser {
    StlParser() {
    }

    static StlModel parse(File file) throws IOException {
        byte[] all = readAll(file);
        return looksBinary(all) ? parseBinary(all) : parseAscii(all);
    }

    private static StlModel parseBinary(byte[] bArr) throws IOException {
        if (bArr.length < 84) {
            throw new IOException("STL too small");
        }
        ByteBuffer byteBufferOrder = ByteBuffer.wrap(bArr).order(ByteOrder.LITTLE_ENDIAN);
        byteBufferOrder.position(80);
        long j = ((long) byteBufferOrder.getInt()) & 4294967295L;
        if (j <= 0 || j > 2147483647L) {
            throw new IOException("Invalid STL triangle count: " + j);
        }
        int i = (int) j;
        if (84 + (((long) i) * 50) > bArr.length) {
            throw new IOException("Binary STL truncated");
        }
        float[] fArr = new float[i * 9];
        float[] fArr2 = new float[i * 9];
        float fMin = Float.POSITIVE_INFINITY;
        float fMin2 = Float.POSITIVE_INFINITY;
        float fMin3 = Float.POSITIVE_INFINITY;
        float fMax = Float.NEGATIVE_INFINITY;
        float fMax2 = Float.NEGATIVE_INFINITY;
        float fMax3 = Float.NEGATIVE_INFINITY;
        int i2 = 0;
        int i3 = 0;
        while (true) {
            int i4 = i3;
            int i5 = i2;
            if (i4 < i) {
                float f = byteBufferOrder.getFloat();
                float f2 = byteBufferOrder.getFloat();
                float f3 = byteBufferOrder.getFloat();
                float f4 = byteBufferOrder.getFloat();
                float f5 = byteBufferOrder.getFloat();
                float f6 = byteBufferOrder.getFloat();
                float f7 = byteBufferOrder.getFloat();
                float f8 = byteBufferOrder.getFloat();
                float f9 = byteBufferOrder.getFloat();
                float f10 = byteBufferOrder.getFloat();
                float f11 = byteBufferOrder.getFloat();
                float f12 = byteBufferOrder.getFloat();
                byteBufferOrder.getShort();
                fArr[i5] = f4;
                fArr[i5 + 1] = f5;
                fArr[i5 + 2] = f6;
                fArr[i5 + 3] = f7;
                fArr[i5 + 4] = f8;
                fArr[i5 + 5] = f9;
                fArr[i5 + 6] = f10;
                fArr[i5 + 7] = f11;
                fArr[i5 + 8] = f12;
                if (isZeroVector(f, f2, f3)) {
                    float f13 = f7 - f4;
                    float f14 = f8 - f5;
                    float f15 = f9 - f6;
                    float f16 = f10 - f4;
                    float f17 = f11 - f5;
                    float f18 = f12 - f6;
                    float f19 = (f14 * f18) - (f15 * f17);
                    float f20 = (f15 * f16) - (f18 * f13);
                    float f21 = (f13 * f17) - (f14 * f16);
                    float fSqrt = (float) Math.sqrt((f19 * f19) + (f20 * f20) + (f21 * f21));
                    if (fSqrt > 1.0E-8f) {
                        f = f19 / fSqrt;
                        f2 = f20 / fSqrt;
                        f3 = f21 / fSqrt;
                    } else {
                        f = 0.0f;
                        f2 = 0.0f;
                        f3 = 1.0f;
                    }
                }
                for (int i6 = 0; i6 < 3; i6++) {
                    fArr2[(i6 * 3) + i5] = f;
                    fArr2[(i6 * 3) + i5 + 1] = f2;
                    fArr2[(i6 * 3) + i5 + 2] = f3;
                }
                fMin = min(fMin, f4, f7, f10);
                fMin2 = min(fMin2, f5, f8, f11);
                fMin3 = min(fMin3, f6, f9, f12);
                fMax = max(fMax, f4, f7, f10);
                fMax2 = max(fMax2, f5, f8, f11);
                fMax3 = max(fMax3, f6, f9, f12);
                i2 = i5 + 9;
                i3 = i4 + 1;
            } else {
                return buildModel(fArr, fArr2, fMin, fMin2, fMin3, fMax, fMax2, fMax3);
            }
        }
    }

    private static StlModel parseAscii(byte[] bArr) throws IOException {
        String[] strArrSplit = new String(bArr, StandardCharsets.UTF_8).split("\\r?\\n");
        ArrayList arrayList = new ArrayList();
        ArrayList arrayList2 = new ArrayList();
        float fMin = Float.POSITIVE_INFINITY;
        float fMin2 = Float.POSITIVE_INFINITY;
        float fMin3 = Float.POSITIVE_INFINITY;
        float fMax = Float.NEGATIVE_INFINITY;
        float fMax2 = Float.NEGATIVE_INFINITY;
        float fMax3 = Float.NEGATIVE_INFINITY;
        float floatSafe = 0.0f;
        float floatSafe2 = 0.0f;
        float floatSafe3 = 1.0f;
        for (String str : strArrSplit) {
            String strTrim = str.trim();
            if (strTrim.startsWith("facet normal")) {
                String[] strArrSplit2 = strTrim.split("\\s+");
                if (strArrSplit2.length >= 5) {
                    floatSafe = parseFloatSafe(strArrSplit2[2]);
                    floatSafe2 = parseFloatSafe(strArrSplit2[3]);
                    floatSafe3 = parseFloatSafe(strArrSplit2[4]);
                }
            } else if (strTrim.startsWith("vertex")) {
                String[] strArrSplit3 = strTrim.split("\\s+");
                if (strArrSplit3.length >= 4) {
                    float floatSafe4 = parseFloatSafe(strArrSplit3[1]);
                    float floatSafe5 = parseFloatSafe(strArrSplit3[2]);
                    float floatSafe6 = parseFloatSafe(strArrSplit3[3]);
                    arrayList.add(Float.valueOf(floatSafe4));
                    arrayList.add(Float.valueOf(floatSafe5));
                    arrayList.add(Float.valueOf(floatSafe6));
                    arrayList2.add(Float.valueOf(floatSafe));
                    arrayList2.add(Float.valueOf(floatSafe2));
                    arrayList2.add(Float.valueOf(floatSafe3));
                    fMin = Math.min(fMin, floatSafe4);
                    fMin2 = Math.min(fMin2, floatSafe5);
                    fMin3 = Math.min(fMin3, floatSafe6);
                    fMax = Math.max(fMax, floatSafe4);
                    fMax2 = Math.max(fMax2, floatSafe5);
                    fMax3 = Math.max(fMax3, floatSafe6);
                }
            }
        }
        if (arrayList.isEmpty()) {
            throw new IOException("ASCII STL has no vertices");
        }
        float[] fArr = new float[arrayList.size()];
        float[] fArr2 = new float[arrayList2.size()];
        int i = 0;
        while (true) {
            int i2 = i;
            if (i2 < arrayList.size()) {
                fArr[i2] = ((Float) arrayList.get(i2)).floatValue();
                fArr2[i2] = ((Float) arrayList2.get(i2)).floatValue();
                i = i2 + 1;
            } else {
                return buildModel(fArr, fArr2, fMin, fMin2, fMin3, fMax, fMax2, fMax3);
            }
        }
    }

    private static StlModel buildModel(float[] fArr, float[] fArr2, float f, float f2, float f3, float f4, float f5, float f6) throws IOException {
        if (fArr.length == 0) {
            throw new IOException("Empty STL mesh");
        }
        float f7 = (f + f4) * 0.5f;
        float f8 = (f2 + f5) * 0.5f;
        float f9 = (f3 + f6) * 0.5f;
        float fMax = Math.max(f4 - f, Math.max(f5 - f2, f6 - f3)) * 0.6f;
        if (fMax < 0.001f) {
            fMax = 1.0f;
        }
        return new StlModel(fArr, fArr2, f7, f8, f9, fMax, f4 - f, f5 - f2, f6 - f3);
    }

    private static byte[] readAll(File file) throws IOException {
        int i;
        if (!file.exists()) {
            throw new IOException("File not found: " + file);
        }
        long length = file.length();
        if (length <= 0 || length > 2147483647L) {
            throw new IOException("Invalid STL file size");
        }
        byte[] bArr = new byte[(int) length];
        FileInputStream fileInputStream = new FileInputStream(file);
        int i2 = 0;
        while (i2 < bArr.length && (i = fileInputStream.read(bArr, i2, bArr.length - i2)) >= 0) {
            i2 += i;
        }
        fileInputStream.close();
        if (i2 != bArr.length) {
            throw new IOException("Could not read STL fully");
        }
        return bArr;
    }

    private static boolean looksBinary(byte[] bArr) {
        if (bArr.length < 84) {
            return false;
        }
        ByteBuffer byteBufferOrder = ByteBuffer.wrap(bArr).order(ByteOrder.LITTLE_ENDIAN);
        byteBufferOrder.position(80);
        return ((((long) byteBufferOrder.getInt()) & 4294967295L) * 50) + 84 == ((long) bArr.length) || !new String(bArr, 0, Math.min(80, bArr.length), StandardCharsets.US_ASCII).trim().startsWith("solid");
    }

    private static boolean isZeroVector(float f, float f2, float f3) {
        return Math.abs(f) < 1.0E-8f && Math.abs(f2) < 1.0E-8f && Math.abs(f3) < 1.0E-8f;
    }

    private static float parseFloatSafe(String str) {
        try {
            return Float.parseFloat(str);
        } catch (Exception e) {
            return 0.0f;
        }
    }

    private static float min(float f, float f2, float f3, float f4) {
        return Math.min(f, Math.min(f2, Math.min(f3, f4)));
    }

    private static float max(float f, float f2, float f3, float f4) {
        return Math.max(f, Math.max(f2, Math.max(f3, f4)));
    }
}
