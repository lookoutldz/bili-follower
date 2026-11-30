package io.github.lookoutldz.bilifollower.repository

import io.github.lookoutldz.bilifollower.entity.Job
import io.github.lookoutldz.bilifollower.enumeration.JobStatus
import org.springframework.data.jpa.repository.JpaRepository

interface JobRepository : JpaRepository<Job, Long> {
	fun findFirstByStatusOrderByCreatedAtAscIdAsc(status: JobStatus): Job?

	fun findByStatusIn(statuses: Collection<JobStatus>): List<Job>

	fun findTop50ByOrderByCreatedAtDescIdDesc(): List<Job>
}
