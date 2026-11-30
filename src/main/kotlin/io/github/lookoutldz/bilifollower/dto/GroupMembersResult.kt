package io.github.lookoutldz.bilifollower.dto

/** [failed] holds every mid that was not applied; [error] says why the first failing batch failed. */
data class GroupMembersResult(val succeeded: List<Long>, val failed: List<Long>, val error: ErrorResponse?)
