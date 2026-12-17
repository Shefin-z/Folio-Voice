package dev.folio.voice

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.Locale

@Composable fun MainActivity.Settings(){
    val p=options
    val n=player
    var restore by remember { mutableStateOf<Uri?>(null) }
    val save=rememberLauncherForActivityResult(CreateDocument("application/json")){u -> if(u!=null) task {app.exportData(u);message("Backup saved")} }
    val load=rememberLauncherForActivityResult(OpenDocument()){restore=it}
    val bt=rememberLauncherForActivityResult(RequestPermission()){if(!it) message("Nearby device access is required for automatic Bluetooth playback.")}
    fun bluetooth(key:String,checked:Boolean){
        if(checked && Build.VERSION.SDK_INT>=31) bt.launch(android.Manifest.permission.BLUETOOTH_CONNECT)
        app.set(key,checked)
    }
    Panel {
        Choose("Theme",p["theme"] ?: "Dark",listOf("System","Light","Dark").associateWith {it}){app.set("theme",it)}
        Link(icons.TextFields,"Reading style"){nav(Page.Appearance)}
        Link(icons.RecordVoiceOver,"Narration"){nav(Page.Voice)}
        Link(icons.Spellcheck,"Pronunciation"){nav(Page.Rules)}
        Link(icons.School,"Learn mode"){nav(Page.Learn)}
        Link(icons.Bedtime,"Sleep timer"){nav(Page.Sleep)}
        Link(icons.Equalizer,"Equalizer"){nav(Page.Audio)}
        Link(icons.Bookmarks,"Bookmarks"){nav(Page.Marks)}
        Label("Headphones")
        Toggle("Play on Bluetooth connection",p.on("autoPlay")){bluetooth("autoPlay",it)}
        Toggle("Stop on Bluetooth disconnect",p.on("autoStop",true)){bluetooth("autoStop",it)}
        Hint("Android may limit automatic starts. Audio pauses when headphones are unplugged to avoid playing through the speaker.")
        Label("Your data")
        Link(icons.SaveAlt,"Export backup","Settings, library details, positions, rules and bookmarks. Book files stay on this phone."){save.launch("Folio-backup.json")}
        Link(icons.Restore,"Restore backup"){load.launch(arrayOf("application/json","text/*","application/octet-stream"))}
        Label("Background playback • ColorOS")
        Hint("If audio stops when the screen locks, open App info for Folio Voice and allow notifications. Under battery usage, allow background activity. Check the speech engine’s battery settings too. Some ColorOS versions offer Auto launch and a lock in Recent apps. Names vary by version.")
        Link(icons.Info,"Open app info"){system(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:$packageName")))}
        Label("Folio Voice ${BuildConfig.VERSION_NAME}")
        Hint("Books stay in app storage. OCR uses the bundled Google ML Kit Latin model. Its SDK may collect usage metrics through Google services. Folio Voice has no internet permission. Speech is handled by your selected Android engine. To check its offline behavior, try a preview in airplane mode.")
    }
    restore?.let { uri ->
        AlertDialog({restore=null},title={Text("Merge this backup?")},text={Text("Only use a backup you trust. Saved options and reading positions replace matching values. Rules and bookmarks are merged. Reimport missing files to reconnect them.")},
            confirmButton={TextButton({
                restore=null
                task {
                    n.close()
                    app.restoreData(uri)
                    n.changeEngine(app.settings.data.first()[androidx.datastore.preferences.core.stringPreferencesKey("engine")].orEmpty())
                    nav(Page.Library);message("Backup restored")
                }
            }){Text("Restore")}},dismissButton={TextButton({restore=null}){Text("Cancel")}})
    }
}
