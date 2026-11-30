package io.github.lookoutldz.bilifollower.dto

/** [incomplete] is true when fewer followers were fetched than Bilibili reported; nothing was deleted then. */
data class SyncResultResponse(val followers: Int, val groups: Int, val removed: Int, val incomplete: Boolean = false)
