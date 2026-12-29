package com.desarrollodroide.pagekeeper.extensions

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.desarrollodroide.pagekeeper.R

internal fun Context.findActivity(): Activity? {
    var context = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        val base = context.baseContext
        if (base === context) break
        context = base
    }
    return null
}

private fun Context.launchExternal(intent: Intent, unavailableMessage: Int) {
    if (findActivity() == null) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        showUnavailable(unavailableMessage)
    } catch (_: SecurityException) {
        showUnavailable(unavailableMessage)
    }
}

private fun Context.showUnavailable(message: Int) {
    Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}

fun Context.shareText(text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        putExtra(Intent.EXTRA_TEXT, text)
        type = "text/plain"
    }
    launchExternal(Intent.createChooser(intent, null), R.string.external_share_unavailable)
}

fun Context.openUrlInBrowser(url: String) {
    val uri = Uri.parse(url.trim()).normalizeScheme()
    if (!uri.isHierarchical || uri.scheme !in setOf("https", "http", "ftp") || uri.host.isNullOrBlank()) {
        showUnavailable(R.string.external_link_invalid)
        return
    }
    val view = Intent(Intent.ACTION_VIEW, uri)
    // Keep the chooser when a handler is visible. Android can hide eligible apps
    // from resolution, so a missing result still gets a direct launch attempt.
    val launch = if (view.resolveActivity(packageManager) != null) {
        Intent.createChooser(view, getString(R.string.external_open_with))
    } else {
        view
    }
    launchExternal(launch, R.string.external_link_unavailable)
}

