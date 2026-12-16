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

@Composable fun MainActivity.Rules(){
    val n=player
    val rules by n.rules.collectAsStateWithLifecycle()
    var draft by remember { mutableStateOf<Rule?>(null) }
    val item=draft
    if(item==null){
        LazyColumn(contentPadding=PaddingValues(18.dp)){
            item {
                Button({draft=Rule(pattern="")}){Icon(icons.Add,null);Text("New rule")}
                Hint("Rules run in order before speech. Leave the replacement empty to silence just the matched text.")
            }
            items(rules,key={it.id}){rule ->
                Row(Modifier.fillMaxWidth().padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically){
                    Switch(rule.enabled,{task {app.dao.save(rule.copy(enabled=it))}})
                    Column(Modifier.weight(1f).clickable {draft=rule}.padding(12.dp)){
                        Text(rule.pattern,fontWeight=FontWeight.Bold)
                        Hint(if(rule.silence) "Skip sentence" else rule.replacement.ifBlank {"Silence match"})
                    }
                    Action(icons.Edit,"Edit rule"){draft=rule}
                    Action(icons.Delete,"Delete rule"){task {app.dao.delete(rule)}}
                }
            }
        }
    } else {
        BackHandler {draft=null}
        var test by remember {mutableStateOf("")}
        val valid=item.pattern.isNotBlank() && runCatching { item.compile() }.isSuccess
        Panel {
            OutlinedTextField(item.pattern,{draft=item.copy(pattern=it)},label={Text("Word, phrase or pattern")},modifier=Modifier.fillMaxWidth(),isError=item.pattern.isNotBlank() && !valid)
            if(!item.silence) OutlinedTextField(item.replacement,{draft=item.copy(replacement=it)},label={Text("Speak instead")},modifier=Modifier.fillMaxWidth())
            Toggle("Whole words",item.whole){draft=item.copy(whole=it)}
            Toggle("Case sensitive",item.sensitive){draft=item.copy(sensitive=it)}
            Toggle("Regular expression",item.regex){draft=item.copy(regex=it)}
            Toggle("Skip matching sentence",item.silence){draft=item.copy(silence=it)}
            OutlinedTextField(test,{test=it},label={Text("Example sentence")},modifier=Modifier.fillMaxWidth())
            TextButton({n.preview(test.ifBlank { item.pattern },listOf(item.copy(enabled=true)))},enabled=valid){Text("Test pronunciation")}
            Row {
                Button({task {app.dao.save(item)};draft=null},enabled=valid){Text("Save rule")}
                TextButton({draft=null}){Text("Cancel")}
            }
        }
    }
}