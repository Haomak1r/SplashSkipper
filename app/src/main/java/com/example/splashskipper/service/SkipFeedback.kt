package com.example.splashskipper.service

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast

/** Displays a short user-facing feedback message; production implementation posts to main. */
fun interface SkipFeedbackNotifier {
    fun showToast(message: String)
}

/**
 * Plain system Toast (Toast.makeText, default styling, no custom layout). Callable from the
 * engine thread: the actual Toast is always created and shown on the main looper.
 */
class AndroidSkipToastNotifier(
    context: Context,
    private val mainHandler: Handler = Handler(Looper.getMainLooper())
) : SkipFeedbackNotifier {
    private val appContext = context.applicationContext

    override fun showToast(message: String) {
        mainHandler.post {
            runCatching { Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show() }
        }
    }
}
