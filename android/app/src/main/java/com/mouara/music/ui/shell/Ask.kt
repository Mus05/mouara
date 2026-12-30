package com.mouara.music.ui.shell

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.mouara.music.core.tr
import com.mouara.music.ui.components.Overlay

/** Asks the phone for a picture, a file or a scanned code, from anywhere: a sheet that has already closed cannot wait for the answer itself. */
object Ask {
    internal sealed interface Want
    internal class Photo(val done: (Uri) -> Unit) : Want
    internal class Open(val types: List<String>, val done: (Uri) -> Unit) : Want
    internal class Scan(val say: String, val done: (String) -> Unit) : Want
    internal class Permit(val name: String, val done: (Boolean) -> Unit) : Want
    internal var want by mutableStateOf<Want?>(null)

    fun photo(done: (Uri) -> Unit) { want = Photo(done) }
    fun file(vararg types: String, done: (Uri) -> Unit) { want = Open(types.toList(), done) }
    fun scan(say: String, done: (String) -> Unit) { want = Scan(say, done) }
    fun permission(name: String, done: (Boolean) -> Unit) { want = Permit(name, done) }
}

@Composable
internal fun AskHost() {
    var asked by remember { mutableStateOf<Ask.Want?>(null) }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> (asked as? Ask.Photo)?.let { if (u != null) it.done(u) }; asked = null }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> (asked as? Ask.Open)?.let { if (u != null) it.done(u) }; asked = null }
    val scan = rememberLauncherForActivityResult(ScanContract()) { r -> val a = asked as? Ask.Scan; asked = null; r.contents?.let { a?.done?.invoke(it) } }
    val permit = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> val a = asked as? Ask.Permit; asked = null; a?.done?.invoke(ok) }
    LaunchedEffect(Ask.want) {
        val w = Ask.want ?: return@LaunchedEffect
        Ask.want = null; asked = w
        runCatching {
            when (w) {
                is Ask.Photo -> photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                is Ask.Open -> open.launch(w.types.toTypedArray())
                is Ask.Scan -> scan.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setPrompt(w.say).setBeepEnabled(false).setOrientationLocked(true))
                is Ask.Permit -> permit.launch(w.name)
            }
        }.onFailure { asked = null; Overlay.toast(tr("Telefon ini tak dapat membukanya", "This phone cannot open that")) }
    }
}
