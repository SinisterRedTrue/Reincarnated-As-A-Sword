package com.intelligentevolution.client.vfx.geom;

import it.unimi.dsi.fastutil.floats.FloatArrayList;

/** Quad mesh in effect-local space: 4 vertices per quad, each with position, uv, normal and an opacity weight. */
public final class VfxMesh {
    final FloatArrayList data = new FloatArrayList();
    public static final int STRIDE = 9; // x y z u v nx ny nz alpha

    public VfxMesh vertex(float x, float y, float z, float u, float v, float nx, float ny, float nz, float alpha) {
        data.add(x); data.add(y); data.add(z);
        data.add(u); data.add(v);
        data.add(nx); data.add(ny); data.add(nz);
        data.add(alpha);
        return this;
    }

    public int vertexCount() {
        return data.size() / STRIDE;
    }

    public float get(int vertex, int component) {
        return data.getFloat(vertex * STRIDE + component);
    }
}
