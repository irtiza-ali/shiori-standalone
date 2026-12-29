package com.desarrollodroide.data.website

import androidx.work.Data
import androidx.work.ListenableWorker
import androidx.work.workDataOf
import java.io.IOException
import javax.net.ssl.SSLException

enum class WebsiteFailureReason { ADDRESS, CONNECTION, TLS, HTTP, CONTENT, LOCAL }

data class WebsiteFailure(val reason: WebsiteFailureReason, val httpStatus: Int? = null)

internal class TemporaryWebsiteResponse(val status: Int) : IOException("Website returned HTTP $status")

internal fun websiteFailure(error: Exception): WebsiteFailure = when (error) {
    is UnsupportedWebsiteAddress -> WebsiteFailure(WebsiteFailureReason.ADDRESS)
    is TemporaryWebsiteResponse -> WebsiteFailure(WebsiteFailureReason.HTTP, error.status)
    is WebsiteUnavailable -> error.httpStatus?.let { WebsiteFailure(WebsiteFailureReason.HTTP, it) }
        ?: WebsiteFailure(WebsiteFailureReason.CONTENT)
    is SSLException -> WebsiteFailure(WebsiteFailureReason.TLS)
    is IOException -> WebsiteFailure(WebsiteFailureReason.CONNECTION)
    else -> WebsiteFailure(WebsiteFailureReason.LOCAL)
}

internal fun WebsiteFailure.workerResult() = ListenableWorker.Result.failure(
    workDataOf(FAILURE_REASON to reason.name, HTTP_STATUS to (httpStatus ?: 0)),
)

internal fun Data.websiteFailure(): WebsiteFailure? {
    val reason = WebsiteFailureReason.entries.firstOrNull { it.name == getString(FAILURE_REASON) } ?: return null
    return WebsiteFailure(reason, getInt(HTTP_STATUS, 0).takeIf { it in 100..599 })
}

private const val FAILURE_REASON = "website_failure"
private const val HTTP_STATUS = "website_http_status"
