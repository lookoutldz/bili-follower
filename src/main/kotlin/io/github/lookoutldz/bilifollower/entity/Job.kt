package io.github.lookoutldz.bilifollower.entity

import io.github.lookoutldz.bilifollower.enumeration.JobStatus
import io.github.lookoutldz.bilifollower.enumeration.JobType
import io.github.lookoutldz.bilifollower.enumeration.Pace
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.Instant

@Entity
class Job(
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@JdbcTypeCode(SqlTypes.INTEGER)
	var id: Long?,
	@Enumerated(EnumType.STRING)
	val type: JobType,
	@Enumerated(EnumType.STRING)
	var status: JobStatus,
	@Enumerated(EnumType.STRING)
	val pace: Pace,
	val params: String,
	var cursor: String?,
	var total: Int?,
	var done: Int,
	var failed: Int,
	var message: String?,
	val createdAt: Instant,
	var startedAt: Instant?,
	var finishedAt: Instant?,
	var updatedAt: Instant,
)
