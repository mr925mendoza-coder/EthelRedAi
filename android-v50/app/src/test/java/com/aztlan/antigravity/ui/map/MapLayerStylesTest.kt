package com.aztlan.antigravity.ui.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * LAYERS switcher: the Topo AI v0.4 set. Each of the four specs must resolve to the
 * right source — VECTOR to the Liberty style, TOPO / SAT to their raster tiles
 * (as a full raster style JSON), 3D to Liberty plus the terrarium DEM — and the
 * LIGHTING slider must map onto the hillshade paint.
 */
class MapLayerStylesTest {

    private fun spec(id: String): MapLayerSpec = MapLayerStyles.layers.first { it.id == id }

    @Test fun exactlyFourLayersInTopoOrder() {
        assertEquals(listOf("VECTOR", "TOPO", "SAT", "3D"), MapLayerStyles.layers.map { it.label })
        assertEquals(listOf("vector", "topo", "sat", "3d"), MapLayerStyles.layers.map { it.id })
        assertEquals(4, MapLayerStyles.layers.size)
        assertEquals("3d", MapLayerStyles.layers[MapLayerStyles.THREE_D_INDEX].id)
    }

    @Test fun vectorResolvesToTheLibertyStyleUri() {
        val vector = spec("vector")
        assertEquals(MapBaseKind.VECTOR_URI, vector.kind)
        assertEquals("https://tiles.openfreemap.org/styles/liberty", vector.styleUri)
    }

    @Test fun topoResolvesToOpenTopoMapRasterTiles() {
        val topo = spec("topo")
        assertEquals(MapBaseKind.RASTER_TILES, topo.kind)
        assertEquals("https://tile.opentopomap.org/{z}/{x}/{y}.png", topo.rasterTilesUrl)
        val json = MapLayerStyles.rasterStyleJson(topo)
        assertTrue(json.contains("\"version\":8"))
        assertTrue(json.contains("\"type\":\"raster\""))
        assertTrue(json.contains("https://tile.opentopomap.org/{z}/{x}/{y}.png"))
    }

    @Test fun satResolvesToEsriWorldImageryRasterTiles() {
        val sat = spec("sat")
        assertEquals(MapBaseKind.RASTER_TILES, sat.kind)
        // Esri's template is z/y/x — the y-before-x order is part of the address, not a typo.
        assertEquals(
            "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}",
            sat.rasterTilesUrl
        )
        val json = MapLayerStyles.rasterStyleJson(sat)
        assertTrue(json.contains("\"type\":\"raster\""))
        assertTrue(json.contains("World_Imagery/MapServer/tile/{z}/{y}/{x}"))
    }

    @Test fun threeDResolvesToLibertyPlusTerrariumDem() {
        val threeD = spec("3d")
        assertEquals(MapBaseKind.VECTOR_PLUS_DEM, threeD.kind)
        assertEquals("https://tiles.openfreemap.org/styles/liberty", threeD.styleUri)
        assertEquals("https://elevation-tiles-prod.s3.amazonaws.com/terrarium/{z}/{x}/{y}.png", threeD.demTilesUrl)
        assertEquals("terrarium", threeD.demEncoding)
        assertTrue("3D must lean the camera in", threeD.pitchDeg > 0.0)
    }

    @Test fun lightingSliderMapsOntoHillshadeExaggeration() {
        val low = MapLayerStyles.hillshadeExaggeration(0f)
        val mid = MapLayerStyles.hillshadeExaggeration(0.5f)
        val high = MapLayerStyles.hillshadeExaggeration(1f)
        assertTrue(low < mid && mid < high)
        assertEquals(0.15f, low, 0.001f)
        assertEquals(1.0f, high, 0.001f)
        // Out-of-range slider values clamp instead of painting nonsense.
        assertEquals(low, MapLayerStyles.hillshadeExaggeration(-1f), 0.001f)
        assertEquals(high, MapLayerStyles.hillshadeExaggeration(2f), 0.001f)
    }
}
