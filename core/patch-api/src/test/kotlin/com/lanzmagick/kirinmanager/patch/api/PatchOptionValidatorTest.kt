package com.lanzmagick.kirinmanager.patch.api

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PatchOptionValidatorTest {
    private val definitions = listOf(
        TogglePatchOption(
            id = "hide-ads",
            label = "Hide ads",
            defaultValue = true,
        ),
        TextPatchOption(
            id = "custom-title",
            label = "Custom title",
            defaultValue = "Kirin",
            minLength = 1,
            maxLength = 40,
        ),
        ChoicePatchOption(
            id = "quality",
            label = "Preferred quality",
            choices = listOf(
                PatchOptionChoice("1080", "1080p"),
                PatchOptionChoice("720", "720p"),
            ),
            defaultValue = "1080",
        ),
        SliderPatchOption(
            id = "volume",
            label = "Volume",
            minValue = 0.0,
            maxValue = 100.0,
            step = 5.0,
            defaultValue = 50.0,
        ),
        ColorPatchOption(
            id = "accent",
            label = "Accent color",
            defaultValue = "#FF336699",
        ),
    )

    @Test
    fun acceptsValidTypedDefinitions() {
        assertTrue(PatchOptionValidator.validateDefinitions(definitions).isValid)
    }

    @Test
    fun rejectsDuplicateIdsAndInvalidDefaults() {
        val invalid = listOf(
            ChoicePatchOption(
                id = "quality",
                label = "Duplicate",
                choices = listOf(PatchOptionChoice("low", "Low")),
                defaultValue = "missing",
            ),
            SliderPatchOption(
                id = "quality",
                label = "Bad range",
                minValue = 10.0,
                maxValue = 1.0,
                step = 0.0,
                defaultValue = 5.0,
            ),
            ColorPatchOption(
                id = "tint",
                label = "Bad color",
                defaultValue = "red",
            ),
        )

        val result = PatchOptionValidator.validateDefinitions(invalid)
        assertFalse(result.isValid)
        assertTrue(result.errors.any { "Duplicate option ID" in it })
        assertTrue(result.errors.any { "default is not one" in it })
        assertTrue(result.errors.any { "invalid bounds" in it })
        assertTrue(result.errors.any { "must be #RRGGBB" in it })
    }

    @Test
    fun createsTypedDefaultsForAllOptions() {
        val defaults = PatchOptionValidator.defaultValues(definitions)

        assertEquals(PatchOptionValue.Toggle(true), defaults["hide-ads"])
        assertEquals(PatchOptionValue.Text("Kirin"), defaults["custom-title"])
        assertEquals(PatchOptionValue.Choice("1080"), defaults["quality"])
        assertEquals(PatchOptionValue.Slider(50.0), defaults["volume"])
        assertEquals(PatchOptionValue.Color("#FF336699"), defaults["accent"])
    }

    @Test
    fun acceptsValidOverridesForDifferentOptionTypes() {
        val result = PatchOptionValidator.validateValues(
            definitions,
            mapOf(
                "hide-ads" to PatchOptionValue.Toggle(false),
                "custom-title" to PatchOptionValue.Text("Kirin Manager"),
                "quality" to PatchOptionValue.Choice("720"),
                "volume" to PatchOptionValue.Slider(65.0),
                "accent" to PatchOptionValue.Color("#112233"),
            ),
        )

        assertTrue(result.isValid, result.errors.joinToString())
    }

    @Test
    fun rejectsWrongTypesUnknownIdsAndOutOfRangeValues() {
        val result = PatchOptionValidator.validateValues(
            definitions,
            mapOf(
                "hide-ads" to PatchOptionValue.Text("not a boolean"),
                "quality" to PatchOptionValue.Choice("144"),
                "volume" to PatchOptionValue.Slider(51.0),
                "accent" to PatchOptionValue.Color("transparent"),
                "not-defined" to PatchOptionValue.Toggle(true),
            ),
        )

        assertFalse(result.isValid)
        assertTrue(result.errors.any { "Unknown option value" in it })
        assertTrue(result.errors.any { "wrong type or is outside" in it })
    }
}
