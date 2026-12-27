package com.blinkcatch.app.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class JobStatus { QUEUED, RUNNING, DONE, FAILED, CANCELLED }

data class DownloadJobState(
    val jobId: String,
    val title: String,
    val status: JobStatus,
    /** 0..100, or -1 while the size is unknown. */
    val progress: Int = -1,
    val statusText: String = "",
    val savedPaths: List<String> = emptyList(),
    val error: String? = null
) {
    val isActive: Boolean get() = status == JobStatus.QUEUED || status == JobStatus.RUNNING
}

/**
 * In-process source of truth for download progress, shared by the service, the chat and the
 * downloads screen so the UI can show live status even when notifications are disabled.
 */
object DownloadTracker {

    private val _jobs = MutableStateFlow<Map<String, DownloadJobState>>(emptyMap())
    val jobs: StateFlow<Map<String, DownloadJobState>> = _jobs.asStateFlow()

    fun get(jobId: String): DownloadJobState? = _jobs.value[jobId]

    fun queued(jobId: String, title: String) {
        _jobs.update { it + (jobId to DownloadJobState(jobId, title, JobStatus.QUEUED, statusText = "Waiting to start…")) }
    }

    fun running(jobId: String, title: String, progress: Int, statusText: String) {
        _jobs.update { current ->
            val existing = current[jobId]
            if (existing?.status == JobStatus.CANCELLED) return@update current
            current + (jobId to DownloadJobState(jobId, title, JobStatus.RUNNING, progress, statusText))
        }
    }

    fun done(jobId: String, title: String, savedPaths: List<String>) {
        _jobs.update { it + (jobId to DownloadJobState(jobId, title, JobStatus.DONE, 100, "Saved", savedPaths)) }
    }

    fun failed(jobId: String, title: String, error: String) {
        _jobs.update { it + (jobId to DownloadJobState(jobId, title, JobStatus.FAILED, error = error)) }
    }

    fun cancelled(jobId: String, title: String) {
        _jobs.update { it + (jobId to DownloadJobState(jobId, title, JobStatus.CANCELLED, statusText = "Cancelled")) }
    }

    fun isCancelled(jobId: String): Boolean = _jobs.value[jobId]?.status == JobStatus.CANCELLED

    fun activeCount(): Int = _jobs.value.values.count { it.isActive }
}
