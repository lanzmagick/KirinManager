package com.lanzmagick.kirinmanager.patch.api

data class PatchSource(
    val id: String,
    val name: String,
    val url: String,
    val enabled: Boolean = true,
    val lastFetchedAt: Long? = null,
)
