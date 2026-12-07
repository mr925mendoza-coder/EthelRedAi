package com.aztlan.antigravity.data.shadow;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * The Shadow's geometry bench, checked against numbers known
 * independently of the code: the analytic lens volume for two
 * unit spheres one metre apart is 5π/12; a 3×3 height grid meshes
 * into 8 triangles; a flat field under a ceiling has the free
 * volume of a box.
 */
public class EnvGeometryTest {

    @Test
    public void unitSpheresOneMetreApart() {
        double volume = EnvGeometry.sphereIntersectionVolume(1.0, 1.0, 1.0);
        assertEquals(5.0 * Math.PI / 12.0, volume, 1e-9);
    }

    @Test
    public void concentricSmallerSphereIsWhollyShared() {
        double volume = EnvGeometry.sphereIntersectionVolume(5.0, 2.0, 1.0);
        assertEquals(EnvGeometry.sphereVolume(2.0), volume, 1e-9);
    }

    @Test
    public void disjointSpheresShareNothing() {
        assertEquals(0.0, EnvGeometry.sphereIntersectionVolume(3.0, 4.0, 7.0), 1e-12);
        assertEquals(0.0, EnvGeometry.sphereIntersectionVolume(3.0, 4.0, 12.0), 1e-12);
    }

    @Test
    public void tangentSpheresShareNothing() {
        assertEquals(0.0, EnvGeometry.sphereIntersectionVolume(2.0, 3.0, 5.0), 1e-12);
    }

    @Test
    public void whollyInsideNeedsRingToSpare() {
        assertTrue(EnvGeometry.whollyInside(80.0, 5.0, 70.0));
        assertTrue(!EnvGeometry.whollyInside(80.0, 5.0, 76.0));
    }

    @Test
    public void terrainMeshCountsAndRelief() {
        double[] heights = new double[]{
                10, 10, 10,
                10, 14, 10,
                10, 10, 10
        };
        EnvGeometry.TerrainMesh mesh = EnvGeometry.terrainMesh(3, 3, 10.0, heights);
        assertEquals(9, mesh.vertices.size());
        assertEquals(8, mesh.triangleCount());
        assertEquals(4.0, mesh.reliefM(), 1e-9);
        String scad = EnvGeometry.terrainScad(mesh, "fixture hill");
        assertTrue(scad.contains("polyhedron"));
        assertTrue(scad.contains("8 triangles"));
    }

    @Test
    public void badGridBuildsEmptyMesh() {
        EnvGeometry.TerrainMesh mesh = EnvGeometry.terrainMesh(3, 3, 10.0, new double[]{1, 2});
        assertEquals(0, mesh.triangleCount());
    }

    @Test
    public void segmentLengthIsPythagoras() {
        double length = EnvGeometry.segmentLength(
                new double[]{0, 0, 0}, new double[]{3, 4, 0});
        assertEquals(5.0, length, 1e-9);
        String scad = EnvGeometry.segmentScad(new double[]{0, 0, 0}, new double[]{3, 4, 0}, 0.05);
        assertTrue(scad.contains("hull()"));
    }

    @Test
    public void safeVolumeFlatField() {
        double[] heights = new double[]{10, 10, 10, 10};
        EnvGeometry.SafeVolume safe = EnvGeometry.safeVolume(
                2, 2, 10.0, heights, 20.0, new ArrayList<>());
        // 4 columns × 100 m² × 10 m of free height.
        assertEquals(4000.0, safe.freeVolumeM3, 1e-9);
        assertEquals(0, safe.blockedColumns);
        assertEquals(4, safe.totalColumns);
    }

    @Test
    public void safeVolumeObstacleBlocksItsColumn() {
        double[] heights = new double[]{10, 10, 10, 10};
        List<EnvGeometry.ObstacleBox> obstacles = new ArrayList<>();
        // The grid spans east 0..20, north 0..20; this box covers
        // only the south-west column's centre (5, 5).
        obstacles.add(new EnvGeometry.ObstacleBox(5.0, 5.0, 10.0, 10.0, 25.0));
        EnvGeometry.SafeVolume safe = EnvGeometry.safeVolume(
                2, 2, 10.0, heights, 20.0, obstacles);
        assertEquals(3000.0, safe.freeVolumeM3, 1e-9);
        assertEquals(1, safe.blockedColumns);
    }

    @Test
    public void safeVolumeTerrainAboveCeilingBlocks() {
        double[] heights = new double[]{30, 10, 10, 10};
        EnvGeometry.SafeVolume safe = EnvGeometry.safeVolume(
                2, 2, 10.0, heights, 20.0, null);
        assertEquals(1, safe.blockedColumns);
        assertEquals(3000.0, safe.freeVolumeM3, 1e-9);
    }
}
