package io.github.lookoutldz.bilifollower.repository

import io.github.lookoutldz.bilifollower.entity.Follower
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.JpaSpecificationExecutor

interface FollowerRepository : JpaRepository<Follower, Long>, JpaSpecificationExecutor<Follower>
