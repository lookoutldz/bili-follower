package io.github.lookoutldz.bilifollower.service.job

/** What a step sees: the job's params JSON and the cursor left by the previous step (null before the first). */
data class JobContext(val jobId: Long, val params: String, val cursor: String?)
