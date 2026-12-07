package com.aztlan.antigravity.data.shadow;

/* JADX INFO: loaded from: classes.dex */
class StlModel {
    final float centerX;
    final float centerY;
    final float centerZ;
    final float[] normals;
    final float radius;
    final float sizeX, sizeY, sizeZ;
    final int vertexCount;
    final float[] vertices;

    StlModel(float[] fArr, float[] fArr2, float f, float f2, float f3, float f4, float sx, float sy, float sz) {
        this.vertices = fArr;
        this.normals = fArr2;
        this.vertexCount = fArr.length / 3;
        this.centerX = f;
        this.centerY = f2;
        this.centerZ = f3;
        this.radius = f4;
        this.sizeX = sx;
        this.sizeY = sy;
        this.sizeZ = sz;
    }
}
