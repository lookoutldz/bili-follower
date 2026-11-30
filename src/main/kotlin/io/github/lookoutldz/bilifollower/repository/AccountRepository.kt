package io.github.lookoutldz.bilifollower.repository

import io.github.lookoutldz.bilifollower.entity.Account
import org.springframework.data.jpa.repository.JpaRepository

interface AccountRepository : JpaRepository<Account, Int>
