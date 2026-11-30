package io.github.lookoutldz.bilifollower.component.bilibili.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

/** [type] is `MAJOR_TYPE_ARCHIVE` for a video; only then is [archive] present. */
@JsonIgnoreProperties(ignoreUnknown = true)
data class BiliFeedMajor(val type: String? = null, val archive: BiliFeedArchive? = null)
