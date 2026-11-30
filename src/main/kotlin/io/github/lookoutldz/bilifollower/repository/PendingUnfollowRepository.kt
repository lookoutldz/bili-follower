package io.github.lookoutldz.bilifollower.repository

import io.github.lookoutldz.bilifollower.entity.PendingUnfollow
import org.springframework.data.jpa.repository.JpaRepository

interface PendingUnfollowRepository : JpaRepository<PendingUnfollow, Long>
