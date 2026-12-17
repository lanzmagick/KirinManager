package com.lanzmagick.kirinmanager.patch.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PatchCatalogParserTest {
    @Test
    fun parsesValidCatalog() {
        val json = """
            {
              "schemaVersion": 1,
              "name": "Community catalog",
              "patches": [{
                "id": "sample.base",
                "targetPackage": "com.example.video",
                "name": "Base patch",
                "description": "Metadata-only example",
                "version": "1.0.0",
                "category": "Playback",
                "author": "Kirin",
                "supportedAppVersions": ["5.2.0"],
                "dependencies": [],
                "conflicts": [],
                "enabledByDefault": false
              }]
            }
        """.trimIndent()
        val result = PatchCatalogParser.parse(json)
        assertTrue(result.isSuccess, result.errors.joinToString())
        assertEquals("Community catalog", result.catalog?.name)
        assertEquals("Playback", result.catalog?.patches?.single()?.category)
    }

    @Test
    fun rejectsUnsupportedSchemaVersion() {
        val result = PatchCatalogParser.parse("""{"schemaVersion":2,"name":"Catalog","patches":[]}""")
        assertFalse(result.isSuccess)
        assertTrue(result.errors.any { "Unsupported schemaVersion" in it })
    }

    @Test
    fun rejectsUnknownDependencies() {
        val json = """
            {
              "schemaVersion": 1,
              "patches": [{
                "id": "sample.dependent",
                "targetPackage": "com.example.video",
                "name": "Dependent",
                "description": "Test",
                "version": "1.0.0",
                "dependencies": ["missing.patch"]
              }]
            }
        """.trimIndent()
        val result = PatchCatalogParser.parse(json)
        assertFalse(result.isSuccess)
        assertTrue(result.errors.any { "unknown dependency" in it })
    }

    @Test
    fun rejectsFieldsOutsideTheSchema() {
        val result = PatchCatalogParser.parse(
            """{"schemaVersion":1,"name":"Bad","patches":[],"commands":["run"]}""",
        )
        assertFalse(result.isSuccess)
        assertTrue(result.errors.any { "unsupported field" in it })
    }

    @Test
    fun allowsAnEmptyCatalog() {
        val result = PatchCatalogParser.parse("""{"schemaVersion":1,"name":"Empty","patches":[]}""")
        assertTrue(result.isSuccess, result.errors.joinToString())
        assertEquals(0, result.catalog?.patches?.size)
    }
}
