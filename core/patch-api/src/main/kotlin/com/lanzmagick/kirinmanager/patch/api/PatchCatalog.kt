package com.lanzmagick.kirinmanager.patch.api

data class PatchCatalog(
    val schemaVersion: Int,
    val name: String,
    val patches: List<PatchDescriptor>,
)
