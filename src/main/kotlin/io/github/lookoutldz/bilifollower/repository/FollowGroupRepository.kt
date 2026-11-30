package io.github.lookoutldz.bilifollower.repository

import io.github.lookoutldz.bilifollower.entity.FollowGroup
import org.springframework.data.jpa.repository.JpaRepository

interface FollowGroupRepository : JpaRepository<FollowGroup, Long>
