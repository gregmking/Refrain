package com.gregmking.refrain

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.util.Log

/**
 * Receives "Open with Refrain" for an audio file and hands it to [MainActivity], then closes;
 * it never shows. Going through here means every open reaches the app: Android would otherwise
 * just bring back an app window already opened with the same file, without saying it was asked
 * again. The read permission for the file comes along, so the app can keep playing it.
 */
class OpenFileActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent?.data?.let { uri ->
            val baseFlags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            val forward = Intent(this, MainActivity::class.java)
                .setAction(MainActivity.ACTION_OPEN_FILE)
                .setDataAndType(uri, intent.type)
                .addFlags(baseFlags or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            try {
                startActivity(forward)
            } catch (_: SecurityException) {
                // Caller omitted FLAG_GRANT_READ_URI_PERMISSION or the provider disallows grants:
                // still forward without re-granting so MediaStore resolution can find library tracks.
                try {
                    startActivity(Intent(forward).setFlags(baseFlags))
                } catch (e: SecurityException) {
                    Log.w("OpenFileActivity", "Couldn't open shared audio URI", e)
                }
            }
        }
        finish()
    }
}
