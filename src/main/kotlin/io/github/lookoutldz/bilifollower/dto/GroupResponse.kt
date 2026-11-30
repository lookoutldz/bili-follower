package io.github.lookoutldz.bilifollower.dto

/** [tagId] is null for virtual items; the special-follow group has tagId -10. */
data class GroupResponse(val kind: GroupKind, val tagId: Long?, val name: String, val count: Int)
