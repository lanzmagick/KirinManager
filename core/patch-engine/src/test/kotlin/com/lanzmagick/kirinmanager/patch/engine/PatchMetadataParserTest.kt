package com.lanzmagick.kirinmanager.patch.engine

import com.lanzmagick.kirinmanager.patch.api.ChoicePatchOption
import com.lanzmagick.kirinmanager.patch.api.ColorPatchOption
import com.lanzmagick.kirinmanager.patch.api.PatchApkType
import com.lanzmagick.kirinmanager.patch.api.PatchFormFactor
import com.lanzmagick.kirinmanager.patch.api.SliderPatchOption
import com.lanzmagick.kirinmanager.patch.api.TextPatchOption
import com.lanzmagick.kirinmanager.patch.api.TogglePatchOption
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class PatchMetadataParserTest {
    @Test
    fun parsesCompatibilityAndEverySupportedOptionType() {
        val json = """
            {
              "schemaVersion": 1,
              "name": "Target catalog",
              "patches": [{
                "id": "youtube.sample",
                "targetPackage": "com.google.android.youtube",
                "name": "Sample",
                "description": "Typed metadata test",
                "version": "1.0.0",
                "compatibility": {
                  "minVersionCode": 20000000,
                  "maxVersionCode": 20999999,
                  "versionNames": ["20.10.42"],
                  "signerSha256": ["AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"],
                  "minAndroidSdk": 26,
                  "maxAndroidSdk": 36,
                  "supportedAbis": ["arm64-v8a"],
                  "supportedApkTypes": ["APK_FILE"],
                  "supportedFormFactors": ["PHONE"]
                },
                "options": [
                  {"id":"hide-ads","label":"Hide ads","type":"toggle","defaultValue":true},
                  {"id":"title","label":"Custom title","type":"text","defaultValue":"Kirin","minLength":1,"maxLength":40},
                  {"id":"quality","label":"Quality","type":"choice","defaultValue":"1080","choices":[{"value":"1080","label":"1080p"},{"value":"720","label":"720p"}]},
                  {"id":"volume","label":"Volume","type":"slider","defaultValue":50,"minValue":0,"maxValue":100,"step":5},
                  {"id":"accent","label":"Accent","type":"color","defaultValue":"#FF336699"}
                ]
              }]
            }
        """.trimIndent()

        val result = PatchCatalogParser.parse(json)
        assertTrue(result.isSuccess, result.errors.joinToString())

        val patch = result.catalog!!.patches.single()
        val compatibility = patch.compatibility!!
        assertEquals(20_000_000L, compatibility.minVersionCode)
        assertEquals(20_999_999L, compatibility.maxVersionCode)
        assertEquals(setOf(PatchApkType.APK_FILE), compatibility.supportedApkTypes)
        assertEquals(setOf(PatchFormFactor.PHONE), compatibility.supportedFormFactors)
        assertEquals(5, patch.options.size)
        assertIs<TogglePatchOption>(patch.options[0])
        assertIs<TextPatchOption>(patch.options[1])
        assertIs<ChoicePatchOption>(patch.options[2])
        assertIs<SliderPatchOption>(patch.options[3])
        assertIs<ColorPatchOption>(patch.options[4])
    }

    @Test
    fun rejectsInvalidCompatibilityFingerprintAndVersionRange() {
        val json = """
            {
              "schemaVersion": 1,
              "patches": [{
                "id": "bad.compatibility",
                "targetPackage": "com.google.android.youtube",
                "name": "Bad",
                "description": "Invalid signer",
                "version": "1",
                "compatibility": {
                  "minVersionCode": 99,
                  "maxVersionCode": 10,
                  "signerSha256": ["not-a-fingerprint"]
                }
              }]
            }
        """.trimIndent()

        val result = PatchCatalogParser.parse(json)
        assertFalse(result.isSuccess)
        assertTrue(result.errors.any { "must not exceed maxVersionCode" in it })
        assertTrue(result.errors.any { "64-character SHA-256" in it })
    }

    @Test
    fun rejectsUnsupportedOptionTypesAndUnknownFields() {
        val json = """
            {
              "schemaVersion": 1,
              "patches": [{
                "id": "bad.option",
                "targetPackage": "com.google.android.youtube",
                "name": "Bad option",
                "description": "Unknown option type",
                "version": "1",
                "options": [{
                  "id": "custom",
                  "label": "Custom",
                  "type": "script",
                  "defaultValue": "run",
                  "payload": "unsafe"
                }]
              }]
            }
        """.trimIndent()

        val result = PatchCatalogParser.parse(json)
        assertFalse(result.isSuccess)
        assertTrue(result.errors.any { "unsupported field 'payload'" in it })
        assertTrue(result.errors.any { "must be one of: toggle, text, choice, slider, color" in it })
    }

    @Test
    fun oldMetadataOnlyCatalogsRemainCompatible() {
        val result = PatchCatalogParser.parse(
            """
                {
                  "schemaVersion": 1,
                  "name": "Legacy",
                  "patches": [{
                    "id": "legacy.patch",
                    "targetPackage": "com.google.android.youtube",
                    "name": "Legacy patch",
                    "description": "No new metadata fields",
                    "version": "1"
                  }]
                }
            """.trimIndent(),
        )

        assertTrue(result.isSuccess, result.errors.joinToString())
        assertEquals(null, result.catalog?.patches?.single()?.compatibility)
        assertTrue(result.catalog?.patches?.single()?.options.orEmpty().isEmpty())
    }
}
