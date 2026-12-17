package com.lanzmagick.kirinmanager.patch.engine

import com.lanzmagick.kirinmanager.patch.api.PatchDescriptor
import kotlin.test.Test
import kotlin.test.assertTrue

class PatchCatalogValidatorTest {
    @Test
    fun validCatalogHasNoErrors() {
        val patch = PatchDescriptor(
            id = "sample.base",
            targetPackage = "com.example.app",
            name = "Sample",
            description = "Metadata-only test patch",
            version = "1.0.0",
        )
        assertTrue(PatchCatalogValidator.validate(listOf(patch)).isEmpty())
    }

    @Test
    fun duplicateIdsAreReported() {
        val patch = PatchDescriptor(
            id = "sample.duplicate",
            targetPackage = "com.example.app",
            name = "Sample",
            description = "Test",
            version = "1.0.0",
        )
        assertTrue(PatchCatalogValidator.validate(listOf(patch, patch)).any { "duplicated" in it })
    }

    @Test
    fun missingDependenciesAreReported() {
        val patch = PatchDescriptor(
            id = "sample.dependent",
            targetPackage = "com.example.app",
            name = "Dependent",
            description = "Test",
            version = "1.0.0",
            dependencies = setOf("sample.missing"),
        )
        assertTrue(PatchCatalogValidator.validate(listOf(patch)).any { "unknown dependency" in it })
    }
}
