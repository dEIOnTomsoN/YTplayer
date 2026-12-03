package com.privatestream.app.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState

/** Returns a function that opens the system file picker for a Google Takeout CSV/JSON file. */
@Composable
fun rememberSubscriptionFilePicker(onPicked: (Uri) -> Unit): () -> Unit {
    val callback by rememberUpdatedState(onPicked)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) callback(uri)
    }
    return {
        launcher.launch(
            arrayOf(
                "text/csv",
                "text/comma-separated-values",
                "application/json",
                "text/plain",
                "application/octet-stream"
            )
        )
    }
}
