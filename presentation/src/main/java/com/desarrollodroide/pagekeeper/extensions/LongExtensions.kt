package com.desarrollodroide.pagekeeper.extensions

import java.util.Locale

fun Long.bytesToDisplaySize(): String {
    val kb = this / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format(Locale.getDefault(), "%.2f GiB", gb)
        mb >= 1.0 -> String.format(Locale.getDefault(), "%.2f MiB", mb)
        kb >= 1.0 -> String.format(Locale.getDefault(), "%.2f KiB", kb)
        else -> "$this bytes"
    }
}
