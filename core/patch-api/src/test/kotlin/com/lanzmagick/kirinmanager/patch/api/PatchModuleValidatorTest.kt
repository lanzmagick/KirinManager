package com.lanzmagick.kirinmanager.patch.api

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertTrue

class PatchModuleValidatorTest {
    private data class TestModule(
        override val descriptor: PatchModuleDescriptor,
    ) : AppPatchModule

    @Test
    fun acceptsModulesThatReferenceKnownProfilesAndMatchingPatchTargets() {
        val modules = listOf(
            TestModule(
                PatchModuleDescriptor(
                    id = "youtube",
                    displayName = "YouTube",
                    targetProfileIds = setOf(AppTargetIds.YOUTUBE_PLAY),
                    patches = listOf(
                        PatchDescriptor(
                            id = "youtube.sample",
                            targetPackage = "com.google.android.youtube",
                            name = "Sample",
                            description = "Test patch metadata.",
                            version = "1",
                        ),
                    ),
                ),
            ),
        )

        assertTrue(PatchModuleValidator.validate(modules).isEmpty())
    }

    @Test
    fun rejectsUnknownTargetProfiles() {
        val errors = PatchModuleValidator.validate(
            listOf(
                TestModule(
                    PatchModuleDescriptor(
                        id = "unknown",
                        displayName = "Unknown",
                        targetProfileIds = setOf("missing-profile"),
                    ),
                ),
            ),
        )

        assertContains(errors.joinToString(), "unknown target profile 'missing-profile'")
    }

    @Test
    fun rejectsPatchTargetsOutsideTheirOwningModule() {
        val errors = PatchModuleValidator.validate(
            listOf(
                TestModule(
                    PatchModuleDescriptor(
                        id = "youtube",
                        displayName = "YouTube",
                        targetProfileIds = setOf(AppTargetIds.YOUTUBE_PLAY),
                        patches = listOf(
                            PatchDescriptor(
                                id = "wrong.target",
                                targetPackage = "com.instagram.android",
                                name = "Wrong target",
                                description = "Must not cross target modules.",
                                version = "1",
                            ),
                        ),
                    ),
                ),
            ),
        )

        assertContains(errors.joinToString(), "is not declared by module 'youtube'")
    }

    @Test
    fun rejectsProfileAssignedToMultipleModules() {
        val modules = listOf(
            TestModule(
                PatchModuleDescriptor(
                    id = "youtube",
                    displayName = "YouTube",
                    targetProfileIds = setOf(AppTargetIds.YOUTUBE_PLAY),
                ),
            ),
            TestModule(
                PatchModuleDescriptor(
                    id = "another-youtube",
                    displayName = "Duplicate YouTube",
                    targetProfileIds = setOf(AppTargetIds.YOUTUBE_PLAY),
                ),
            ),
        )

        val errors = PatchModuleValidator.validate(modules)
        assertContains(errors.joinToString(), "registered by both")
    }

    @Test
    fun rejectsDuplicateModuleAndPatchIds() {
        val first = TestModule(
            PatchModuleDescriptor(
                id = "shared",
                displayName = "First",
                targetProfileIds = setOf(AppTargetIds.YOUTUBE_PLAY),
                patches = listOf(
                    PatchDescriptor(
                        id = "same.patch",
                        targetPackage = "com.google.android.youtube",
                        name = "First patch",
                        description = "First declaration.",
                        version = "1",
                    ),
                ),
            ),
        )
        val second = TestModule(
            PatchModuleDescriptor(
                id = "shared",
                displayName = "Second",
                targetProfileIds = setOf(AppTargetIds.YOUTUBE_PLAY),
                patches = listOf(
                    PatchDescriptor(
                        id = "same.patch",
                        targetPackage = "com.google.android.youtube",
                        name = "Second patch",
                        description = "Duplicate declaration.",
                        version = "1",
                    ),
                ),
            ),
        )

        val errors = PatchModuleValidator.validate(listOf(first, second)).joinToString()

        assertContains(errors, "Duplicate patch module ID: shared")
        assertContains(errors, "Duplicate patch ID across modules: same.patch")
    }
}
