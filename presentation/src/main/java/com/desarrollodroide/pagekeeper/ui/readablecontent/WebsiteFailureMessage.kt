package com.desarrollodroide.pagekeeper.ui.readablecontent

import android.content.Context
import com.desarrollodroide.data.website.WebsiteFailure
import com.desarrollodroide.data.website.WebsiteFailureReason
import com.desarrollodroide.pagekeeper.R

internal fun Context.websiteFailureMessage(failure: WebsiteFailure, offlineArticle: Boolean): String =
    when (failure.reason) {
        WebsiteFailureReason.ADDRESS -> getString(R.string.website_address_failed)
        WebsiteFailureReason.CONNECTION -> getString(R.string.website_connection_failed)
        WebsiteFailureReason.TLS -> getString(R.string.website_tls_failed)
        WebsiteFailureReason.HTTP -> getString(R.string.website_http_failed, failure.httpStatus ?: 0)
        WebsiteFailureReason.CONTENT -> getString(
            if (offlineArticle) R.string.offline_download_failed else R.string.website_details_no_content,
        )
        WebsiteFailureReason.LOCAL -> getString(
            if (offlineArticle) R.string.offline_download_local_failed else R.string.website_details_local_failed,
        )
    }
