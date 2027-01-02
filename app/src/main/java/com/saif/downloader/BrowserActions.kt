package com.saif.downloader

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.util.Locale
import org.mozilla.geckoview.GeckoSession.PermissionDelegate as Delegate
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission as Permission

internal const val PRIVATE_SHORTCUT="com.saif.downloader.OPEN_PRIVATE_TAB"

internal fun pinPrivateTab(context:Context){
    val pinned=runCatching{
        val manager=context.getSystemService(ShortcutManager::class.java)
        val shortcut=ShortcutInfo.Builder(context,"velox-private")
            .setShortLabel("Private tab")
            .setIcon(Icon.createWithResource(context,R.drawable.velox))
            .setIntent(Intent(context,MainActivity::class.java).setAction(PRIVATE_SHORTCUT))
            .build()
        manager.isRequestPinShortcutSupported && manager.requestPinShortcut(shortcut,null)
    }.getOrDefault(false)
    if(!pinned)Toast.makeText(context,"Launcher could not pin the shortcut",Toast.LENGTH_SHORT).show()
}

internal fun isAppLink(uri:Uri)=uri.scheme in setOf("mailto","tel","sms","geo","market")

internal fun openAppLink(context:Context,settings:AppSettings,uri:Uri,privateTab:Boolean){
    val activity=context as? MainActivity ?: return
    if(!isAppLink(uri)||activity.isFinishing||activity.isDestroyed||!activity.siteAccess.browsing)return
    val mode=settings.linkMode()
    if(mode=="Never")return
    fun launch(){
        if(activity.isFinishing || activity.isDestroyed || !activity.siteAccess.browsing)return
        val intent=Intent(Intent.ACTION_VIEW,uri).addCategory(Intent.CATEGORY_BROWSABLE)
        runCatching{activity.startActivity(intent)}.onFailure{
            Toast.makeText(context,"No app could open this link",Toast.LENGTH_SHORT).show()
        }
    }
    if(mode=="Always" && !privateTab)launch()
    else AlertDialog.Builder(activity).setTitle("Open another app?")
        .setMessage("The other app may save this link.\n\n"+uri.toString().take(300))
        .setNegativeButton("Cancel",null).setPositiveButton("Open"){_,_->launch()}.show()
}

@Composable
internal fun LanguagePicker(settings:AppSettings,browser:GeckoBrowser){
    val languages=remember{
        Locale.getAvailableLocales().map{it.language}.filter{it.length in 2..3 && it!="und"}
            .distinct().map{code->
                val language=Locale.forLanguageTag(code)
                val native=language.getDisplayLanguage(language)
                val label=language.displayLanguage
                code to if(native==label)label else "$native · $label"
            }.sortedBy{it.second.lowercase()}
    }
    var selected by remember{mutableStateOf(settings.choice("language","System"))}
    var query by remember{mutableStateOf("")}
    OutlinedTextField(query,{query=it},Modifier.fillMaxWidth().padding(12.dp),
        label={Text(uiLabel("Search languages"))},singleLine=true)
    val results=languages.filter{(code,label)->label.contains(query.trim(),true)||code.startsWith(query.trim(),true)}
    var limit by remember(query){mutableIntStateOf(30)}
    (listOf("System" to "Follow device")+results.take(limit)).forEach{(code,label)->
        Row(Modifier.fillMaxWidth().clickable{
            selected=code
            settings.choose("language",code)
            browser.applyPreferences()
        }.padding(16.dp),verticalAlignment=Alignment.CenterVertically){
            RadioButton(selected==code,onClick=null)
            Text(label,Modifier.padding(start=12.dp))
        }
    }
    if(results.size>limit)TextButton(onClick={limit+=30}){Text(uiLabel("Show more languages"))}
}

@Composable
internal fun SiteExceptions(browser:GeckoBrowser, trackingOnly:Boolean=false){
    val storage=browser.runtime.storageController
    var items by remember{mutableStateOf(emptyList<Permission>())}
    var status by remember{mutableStateOf("Loading…")}
    var confirm by remember{mutableStateOf(false)}
    var query by remember{mutableStateOf("")}
    var revision by remember{mutableIntStateOf(0)}
    LaunchedEffect(revision){
        storage.getAllPermissions().accept({list->
            items=list.orEmpty().filter{
                !it.privateMode && when(it.permission){
                    Delegate.PERMISSION_TRACKING -> it.value==Permission.VALUE_ALLOW
                    else -> !trackingOnly && it.value!=Permission.VALUE_PROMPT
                }
            }.sortedBy{it.uri}
            status=if(items.isEmpty())"No saved decisions" else "Tap a decision to reset it. Reload the site afterwards."
        },{status="Could not read site permissions."})
    }
    Text(status,Modifier.padding(16.dp))
    OutlinedTextField(query,{query=it},Modifier.fillMaxWidth().padding(horizontal=16.dp),singleLine=true,label={Text("Search sites")})
    val visible=items.filter{it.uri.contains(query.trim(),true)||it.thirdPartyOrigin?.contains(query.trim(),true)==true}
    var count by remember(query){mutableIntStateOf(25)}
    visible.take(count).forEach{item->
        val label=webPermissions[item.permission]?:when(item.permission){
            Delegate.PERMISSION_GEOLOCATION->"Location"
            Delegate.PERMISSION_DESKTOP_NOTIFICATION->"Notifications"
            Delegate.PERMISSION_AUTOPLAY_AUDIBLE->"Audible autoplay"
            Delegate.PERMISSION_AUTOPLAY_INAUDIBLE->"Silent autoplay"
            Delegate.PERMISSION_TRACKING->"Tracking exception"
            else->"Site permission"
        }
        Column(Modifier.settingsCapsule().clickable{
            storage.setPermission(item,if(item.permission==Delegate.PERMISSION_TRACKING)Permission.VALUE_DENY else Permission.VALUE_PROMPT)
            if(item.permission==Delegate.PERMISSION_TRACKING){
                browser.tabs.filter{it.trackingPermission?.uri==item.uri}.forEach{it.trackingPermission=null}
            }
            items=items-item
            if(items.isEmpty())status="No saved decisions"
        }.padding(16.dp)){
            Text(listOfNotNull(item.uri,item.thirdPartyOrigin).joinToString(" → "))
            Text(label+if(item.value==Permission.VALUE_ALLOW)" · Allowed" else " · Blocked")
        }
    }
    if(visible.size>count)TextButton(onClick={count+=25}){Text("Show more")}
    if(!trackingOnly)TextButton(onClick={confirm=true}){Text("Reset all site permissions")}
    if(confirm) androidx.compose.material3.AlertDialog(onDismissRequest={confirm=false},
        title={Text("Forget all site decisions?")},text={Text("This clears saved site settings for every site, including sites outside these results.")},
        confirmButton={TextButton(onClick={
            confirm=false
            storage.clearData(org.mozilla.geckoview.StorageController.ClearFlags.SITE_SETTINGS)
                .accept({revision++},{status="Reset failed."})
        }){Text("Reset all")}},
        dismissButton={TextButton(onClick={confirm=false}){Text(uiLabel("Cancel"))}})
}
