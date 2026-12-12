package dev.kotlingo.devclient

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Process

/**
 * Runs in its own process for a moment: ends the app's process, then starts the app's launcher
 * activity in a fresh one, which loads the newest code before anything else.
 */
class RestartActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent.getIntExtra(EXTRA_PID, 0).takeIf { it > 0 }?.let(Process::killProcess)
        packageManager.getLaunchIntentForPackage(packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            ?.let(::startActivity)
        finish()
        Runtime.getRuntime().exit(0)
    }

    internal companion object {
        const val EXTRA_PID = "pid"
    }
}
