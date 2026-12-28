package app.shizutalk.work

import android.content.Context
import androidx.annotation.StringRes
import app.shizutalk.R
import app.shizutalk.transcription.Resume
import java.io.IOException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

class ShownError(@StringRes val text: Int) : IOException()

fun Throwable.shownText(context: Context): String = when {
    this is ShownError -> context.getString(text)
    Resume.unreadable(this) -> context.getString(R.string.error_audio_unreadable)
    this is UnknownHostException || this is SocketException || this is SocketTimeoutException || this is SSLException -> context.getString(R.string.error_network)
    else -> message ?: javaClass.simpleName
}
