package com.lanzmagick.kirinmanager.patch.engine

import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class PatchSourceUrlValidatorTest {
    @Test
    fun acceptsRawGithubJsonFile() {
        assertNull(
            PatchSourceUrlValidator.validate(
                "https://raw.githubusercontent.com/example/patches/main/catalog.json",
            ),
        )
    }

    @Test
    fun rejectsPlainHttp() {
        assertNotNull(
            PatchSourceUrlValidator.validate(
                "http://raw.githubusercontent.com/example/patches/main/catalog.json",
            ),
        )
    }

    @Test
    fun rejectsMissingSchemeWithoutCrashing() {
        assertNotNull(
            PatchSourceUrlValidator.validate(
                "raw.githubusercontent.com/example/repo/main/catalog.json",
            ),
        )
    }

    @Test
    fun rejectsNonGithubHost() {
        assertNotNull(PatchSourceUrlValidator.validate("https://example.com/catalog.json"))
    }

    @Test
    fun rejectsPathTraversal() {
        assertNotNull(
            PatchSourceUrlValidator.validate(
                "https://raw.githubusercontent.com/example/repo/main/../catalog.json",
            ),
        )
    }

    @Test
    fun rejectsQueryParameters() {
        assertNotNull(
            PatchSourceUrlValidator.validate(
                "https://raw.githubusercontent.com/example/repo/main/catalog.json?token=x",
            ),
        )
    }
}
