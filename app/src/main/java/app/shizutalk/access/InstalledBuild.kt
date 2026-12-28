package app.shizutalk.access

import android.content.Context
import app.shizutalk.BuildConfig

fun installedBuild(context: Context): Int {
    val installed = runCatching { context.packageManager.getPackageInfo(BuildConfig.APPLICATION_ID, 0).lastUpdateTime }.getOrDefault(0L)
    return ((installed / 1000) % 1_000_000_000L).toInt() + BuildConfig.VERSION_CODE
}
