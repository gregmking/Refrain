package com.gregmking.refrain

import android.app.Activity
import android.content.Intent
import android.os.Bundle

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
            startActivity(
                Intent(this, MainActivity::class.java)
                    .setAction(MainActivity.ACTION_OPEN_FILE)
                    .setDataAndType(uri, intent.type)
                    .addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    ),
            )
        }
        finish()
    }
}
