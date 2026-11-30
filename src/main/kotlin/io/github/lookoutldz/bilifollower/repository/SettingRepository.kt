package io.github.lookoutldz.bilifollower.repository

import io.github.lookoutldz.bilifollower.entity.Setting
import org.springframework.data.jpa.repository.JpaRepository

interface SettingRepository : JpaRepository<Setting, String>
