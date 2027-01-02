package com.saif.downloader

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val groups=linkedMapOf(
    "General" to listOf("Search","Tabs","Homepage","Customize","Passwords","Autofill","Accessibility","Language","Translations","Page summaries","AI controls","Set as default browser"),
    "Privacy and security" to listOf("Private browsing","HTTPS-Only Mode","DNS over HTTPS","Network","Ad blocking",
        "Enhanced Tracking Protection","Site settings","Cache","Delete browsing data","Delete browsing data on quit","Notifications","Data collection"),
    "Advanced" to listOf("Extensions","Open links in apps","Download Settings","Backup and restore","Browser engine","Browser Labs","Remote updates","Remote debugging via USB","Local Network Access / Nearby Devices"),
    "About" to listOf("Feedback","About Velox")
)
private val searchTerms=mapOf(
    "Customize" to "theme dark night light glass toolbar gestures address bar app icon",
    "Search" to "voice Google Lens clipboard autocomplete suggestions YouTube Reddit",
    "Passwords" to "saved logins password manager provider",
    "Autofill" to "credit card payment address excluded domains",
    "AI controls" to "listen to page speech voice",
    "Homepage" to "wallpaper shortcuts continue opening screen stories rss feed",
    "Site settings" to "DRM persistent storage autoplay desktop cross-site cookies local network",
    "Tabs" to "previews grid list inactive restore tab groups organize",
    "Private browsing" to "lock shortcut screenshots",
    "Page summaries" to "shake sensitivity highlights",
    "Translations" to "languages download exceptions",
    "Enhanced Tracking Protection" to "fingerprinting global privacy control trackers",
    "Browser Labs" to "preload parallel media website isolation",
    "Remote updates" to "remote improvements filters automatic update checks"
)

@Composable
internal fun Modifier.settingsCapsule():Modifier {
    val height=with(androidx.compose.ui.platform.LocalDensity.current){78.sp.toDp().coerceAtLeast(78.dp)}
    return fillMaxWidth().glassRow().heightIn(min=height)
}

@Composable
private fun Option(label:String, detail:String="", onOrigin: ((Float) -> Unit)? = null, click:()->Unit){
    val center = remember { floatArrayOf(.5f) }
    val track = if (onOrigin == null) Modifier else Modifier.onGloballyPositioned {
        center[0] = (it.positionInRoot().y + it.size.height * .5f) /
            it.findRootCoordinates().size.height.coerceAtLeast(1)
    }
    Column(Modifier.settingsCapsule().then(track).clickable {
        onOrigin?.invoke(center[0])
        click()
    }.padding(horizontal=18.dp),verticalArrangement=Arrangement.Center){
        Text(uiLabel(label),style=MaterialTheme.typography.bodyLarge,maxLines=if(detail.isBlank())2 else 1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        if(detail.isNotBlank())Text(uiLabel(detail),style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines=2,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}

@Composable
internal fun BrowserPreferences(settings:AppSettings,theme:String,browser:GeckoBrowser,exit:()->Unit,legacy:@Composable (String)->Unit){
    val context=LocalContext.current
    val labels = LocalLabels.current
    var section by rememberSaveable{mutableStateOf(browser.startSection)}
    LaunchedEffect(Unit){browser.startSection=""}
    var searching by rememberSaveable{mutableStateOf(false)}
    var query by rememberSaveable{mutableStateOf("")}
    var sheet by remember{mutableStateOf("")}

    var anchor by remember { mutableFloatStateOf(.5f) }
    val scroll=rememberScrollState()
    var parents by rememberSaveable{mutableStateOf(arrayListOf<String>())}
    fun nested(target:String){parents=ArrayList(parents+section);section=target}
    fun back(){
        when{
            section in listOf("Default search engine","Manage alternative search engines")->section="Search"
            section=="Auto convert to MP4"->section="Download Settings"
            parents.isNotEmpty()->{section=parents.last();parents=ArrayList(parents.dropLast(1))}
            section.isNotEmpty()->section=""
            searching->{searching=false;query=""}
            else->exit()
        }
    }
    val screen = Modifier.previewBack { back() }
    fun launch(action:String,packageUri:Boolean=false){
        val intent=Intent(action)
        if(packageUri)intent.data=Uri.parse("package:"+context.packageName)
        if(action==Settings.ACTION_APP_NOTIFICATION_SETTINGS)intent.putExtra(Settings.EXTRA_APP_PACKAGE,context.packageName)
        runCatching{context.startActivity(intent)}.onFailure{context.startActivity(Intent(Settings.ACTION_SETTINGS))}
    }
    fun detail(name:String)=when(name){
        "AI controls"->if(settings.flag("blockTools",false))"Blocked" else "Translations, highlights, listening and search"
        "Ad blocking"->if(settings.adBlock)"On · Filters and blocked domains" else "Off · Manage ad filters"

        "Private browsing"->"Private tabs and screenshot permissions"
        "Site settings"->"Autoplay, permissions, cookies and exceptions"
        "Delete browsing data"->"Choose which local data to remove"
        "Data collection"->"Review data sharing"
        "Local Network Access / Nearby Devices"->"Manage nearby device access in Android"
        "Browser Labs"->"Website isolation, preloading and media checks"
        "Remote updates"->"Release checks and ad filter downloads"
        "Browser engine"->if(settings.geckoEnabled)"GeckoView" else "Android WebView"
        "Passwords"->"Login forms and Android password manager"
        "Autofill"->"Addresses, payment cards and exceptions"
        "Accessibility"->"Text size and website zoom"
        "Translations"->"Language and translation tools"
        "Page summaries"->"On-device highlights and gestures"
        "Feedback"->"Report a problem on GitHub"
        "Cache"->"Website files, tab previews and temporary media details"
        "Backup and restore"->"Export or merge bookmarks and shortcuts"
        "About Velox"->"Version, updates and licenses"
        "Search"->settings.defaultEngine()
        "Tabs"->if(settings.restoreTabs)listOf("Close", settings.choice("expire","Manually")).joinToString(" · ") { labels[it] ?: it } else "Start fresh"
        "Homepage"->if(settings.flag("private_start",false))"Private tab" else if(settings.restoreTabs)settings.openingScreen() else "Homepage"
        "Customize"->theme
        "Language"->appLanguageName(settings.appLanguage)
        "HTTPS-Only Mode"->settings.httpsMode
        "Enhanced Tracking Protection"->settings.choice("protection","Standard")
        "DNS over HTTPS"->if(!settings.geckoEnabled)"Use GeckoView for secure DNS" else settings.dnsLevel()+ (Uri.parse(settings.geckoDns).host?.let{" · $it"}?:"")
        "Delete browsing data on quit"->if(settings.flag("quit_clear",false))"On" else "Off"
        "Open links in apps"->settings.linkMode()
        "Notifications"->if(context.getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled())"Allowed" else "Not allowed"
        "Network"->"IKEv2 · Android VPN"
        "Download Settings"->"Storage, Wi-Fi, history and MP4 conversion"
        "Extensions"->"Velox Extensions · Explore, install and manage"
        else->""
    }
    @Composable fun toggle(label:String,key:String,default:Boolean=false,save:(Boolean)->Unit={settings.setFlag(key,it)}){
        var checked by remember(key){mutableStateOf(settings.flag(key,default))}
        Row(Modifier.settingsCapsule().padding(horizontal=18.dp),verticalAlignment=Alignment.CenterVertically){
            Text(uiLabel(label),Modifier.weight(1f))
            Switch(checked,{checked=it;save(it)})
        }
    }
    @Composable fun options(key:String,values:List<String>,default:String=values.first()){
        var current by remember(key){mutableStateOf(settings.choice(key,default))}
        values.forEach{value->
            Row(Modifier.fillMaxWidth().glassRow().clickable{
                current=value;settings.choose(key,value);browser.applyPreferences()
            }.padding(horizontal=18.dp,vertical=16.dp),verticalAlignment=Alignment.CenterVertically){
                RadioButton(selected=current==value,onClick=null)
                Spacer(Modifier.width(16.dp))
                Text(if(key=="zoom"&&value!="System")value+"%" else if(key=="language"&&value!="System")java.util.Locale.forLanguageTag(value).displayName else uiLabel(value))
            }
        }
    }
    if(section=="Network"){Box(Modifier.fillMaxSize().sectionEntrance(section,anchor)){NetworkScreen(settings){back()}};return}
    if(section=="DNS over HTTPS"){Box(Modifier.fillMaxSize().sectionEntrance(section,anchor)){GeckoDnsDialog(browser,settings){back()}};return}
    if(sheet=="Extensions"||sheet=="TranslateStore"){GeckoExtensions(browser,if(sheet=="TranslateStore")"translate" else ""){sheet=""};return}
    GlassHeaderScreen(modifier = screen.sectionEntrance(section, anchor), header={
        Row(Modifier.fillMaxWidth().heightIn(min=62.dp).padding(horizontal=6.dp),verticalAlignment=Alignment.CenterVertically){
            IconButton(onClick={back()}){Icon(Icons.Default.ArrowBack,"Back")}
            if(searching&&section.isBlank()){
                OutlinedTextField(query,{query=it},Modifier.weight(1f),placeholder={Text(uiLabel("Search settings"))},singleLine=true)
                IconButton(onClick={query="";searching=false}){Icon(Icons.Default.Close,"Close search")}
            }else{
                Text(uiLabel(if(section=="Network") "VPN" else section.ifBlank{"Settings"}),Modifier.weight(1f).padding(horizontal=8.dp),style=MaterialTheme.typography.headlineSmall)
                if(section.isEmpty())IconButton(onClick={searching=true}){Icon(Icons.Default.Search,"Search settings")}
            }
        }
    }){inset->
        if(section.isEmpty()){
            Column(Modifier.fillMaxWidth().verticalScroll(scroll).then(inset)){
                var matches=0
                if(query.isBlank())Option("Move data between devices","Back up bookmarks and shortcuts, including regular tabs as bookmarks"){section="Backup and restore"}
                val visibleGroups=groups
                visibleGroups.forEach{(heading,entries)->
                    val visible=entries.filter{(query.isNotBlank() || it!="Backup and restore") && (labels[heading].orEmpty()+" "+labels[it].orEmpty()+" "+(if(it=="Network") "VPN " else "")+heading+" "+it+" "+searchTerms[it].orEmpty()+" "+detail(it)+if(it=="DNS over HTTPS")" Secure DNS" else if(it=="Ad blocking")" ad blocker adblocker" else "").contains(query.trim(),true)}
                    matches+=visible.size
                    if(visible.isNotEmpty()){
                        HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
                        Text(uiLabel(heading),Modifier.padding(18.dp),style=MaterialTheme.typography.labelLarge)
                        visible.forEach{name->
                            if(name=="Set as default browser"){
                                val roles=context.getSystemService(android.app.role.RoleManager::class.java)
                                var held by remember{mutableStateOf(roles.isRoleHeld(android.app.role.RoleManager.ROLE_BROWSER))}
                                androidx.lifecycle.compose.LifecycleResumeEffect(context){held=roles.isRoleHeld(android.app.role.RoleManager.ROLE_BROWSER);onPauseOrDispose{}}
                                Option(name,if(held)"Velox is the default" else "Choose Velox for web links"){defaultBrowser(context)}

                            }else if(name=="Remote debugging via USB"){
                                var debug by remember{mutableStateOf(browser.runtime.settings.getRemoteDebuggingEnabled())}
                                Row(Modifier.settingsCapsule().padding(horizontal=18.dp),verticalAlignment=Alignment.CenterVertically){
                                    Column(Modifier.weight(1f)){
                                        Text(uiLabel(name),maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                        Text(uiLabel("Inspect tabs from a computer"),style=MaterialTheme.typography.bodyMedium)
                                    }
                                    Switch(debug,{debug=it;browser.runtime.settings.setRemoteDebuggingEnabled(it)})
                                }
                            }else Option(when(name){"Network"->"VPN";"Local Network Access / Nearby Devices"->"Local network access";else->name},detail(name), onOrigin = { anchor = it }){
                                when(name){
                                    "Set as default browser"->defaultBrowser(context)
                                    "Extensions"->sheet=name
                                    "Notifications"->launch(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    "Local Network Access / Nearby Devices"->launch(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,true)
                                    else->section=name
                                }
                            }
                        }
                    }
                }
                if(matches==0)Text(uiLabel("No settings found"),Modifier.padding(18.dp))
            }
        }else key(section){
            if(section in listOf("Download Settings","Feedback","Browser engine","Ad blocking","Customize","Auto convert to MP4") || (section=="Delete browsing data" && !settings.geckoEnabled)){
                if(section=="Download Settings"||section=="Ad blocking")Spacer(inset)
                
                if(section=="Ad blocking")Option("Manage browser extensions","Install or enable a website blocker"){sheet="Extensions"}
                Box(Modifier.weight(1f).then(if(section=="Download Settings"||section=="Ad blocking")Modifier else inset)){legacy(section)}
            }else Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).then(inset)){
                when(section){
                    "Cache"->{
                        CacheControls(browser)
                        toggle("Clear website cache on quit","quitCache",true)
                    }
                    "Backup and restore"->BackupScreen(settings,browser)
                    "Remote updates"->{
                        toggle("Check GitHub for Velox updates","checkUpdates",true)
                        toggle("Fetch missing ad filter lists","autoFilters",true)
                        Text("Manual checks in About Velox and individual filter updates remain available. Extensions and translation downloads are managed separately.",Modifier.padding(16.dp))
                    }
                    "Browser Labs"->{
                        var isolation by remember{mutableStateOf(settings.flag("siteIsolation",false))}
                        var pending by remember{mutableStateOf<Boolean?>(null)}
                        Row(Modifier.settingsCapsule().padding(16.dp),verticalAlignment=Alignment.CenterVertically){
                            Text("Website isolation",Modifier.weight(1f))
                            Switch(isolation,{pending=it})
                        }
                        if(isolation)Option("Restore default isolation"){pending=false}
                        pending?.let{value->
                            AlertDialog(onDismissRequest={pending=null},title={Text("Restart required")},
                                text={Text("This change takes effect after a full restart. Finish active downloads and close private tabs before restarting Velox.")},
                                confirmButton={TextButton(onClick={
                                    isolation=value
                                    settings.setFlag("siteIsolation",value)
                                    pending=null
                                }){Text("Save for next restart")}},
                                dismissButton={TextButton(onClick={pending=null}){Text(uiLabel("Cancel"))}})
                        }
                        Text("Request separate website processes on the next full app restart. Turning this off restores the Gecko default. May use more memory.",Modifier.padding(16.dp))
                        Text("Parallel media checks",Modifier.padding(18.dp),style=MaterialTheme.typography.titleMedium)
                        Text("Choose how many sources the browser verifies at once. All results stay available.",Modifier.padding(horizontal=18.dp))
                        options("parallel",listOf("1","2","3","4"),"3")
                        toggle("Preload pages","preload",true)
                        Text("Allow up to two nearby article links to load early on the same HTTPS site. Uses extra data. Excludes private tabs. Applies on the next page.",Modifier.padding(horizontal=18.dp))
                    }
                    "Default search engine"->{
                        var normal by remember{mutableStateOf(settings.defaultEngine())}
                        var privateName by remember{mutableStateOf(settings.choice("privateEngine","Same as normal"))}
                        var providers by remember{mutableStateOf(settings.providers())}
                        var add by remember{mutableStateOf(false)}
                        for(privateTab in listOf(false,true)){
                            if(privateTab)Text("Private browsing default search engine",Modifier.padding(18.dp),style=MaterialTheme.typography.titleMedium)
                            val names=if(privateTab)listOf("Same as normal")+providers.keys else providers.keys.toList()
                            names.forEach{name->
                                Row(Modifier.fillMaxWidth().clickable{
                                    if(privateTab){privateName=name;settings.choose("privateEngine",name)}
                                    else{normal=name;settings.choose("engine",name)}
                                }.padding(16.dp),verticalAlignment=Alignment.CenterVertically){
                                    RadioButton(name==(if(privateTab)privateName else normal),null)
                                    Spacer(Modifier.width(20.dp))
                                    if(name in providers)ProviderIcon(name,providers[name])
                                    Text(name,Modifier.padding(start=16.dp))
                                }
                            }
                            HorizontalDivider()
                        }
                        Option("+  Add search engine"){add=true}
                        if(add){
                            var label by remember{mutableStateOf("")}
                            var url by remember{mutableStateOf("")}
                            val valid=label.isNotBlank()&&label==label.trim()&&label.none{it.isISOControl()}&&label !in listOf("Same as normal","Bookmarks","Tabs","History","Search settings")&&label !in providers&&'|' !in label&&
                                url.startsWith("https://")&&"%s" in url.substringAfter("://","").substringAfter('/',"")&&
                                validatedUrl(url.replace("%s","test"))!=null
                            AlertDialog(onDismissRequest={add=false},title={Text("Add search engine")},text={Column{
                                OutlinedTextField(label,{label=it.take(40)},singleLine=true,label={Text("Name")})
                                OutlinedTextField(url,{url=it.trim()},singleLine=true,label={Text("Search URL")})
                                Text("Use %s for the query, e.g. https://example.org/search?q=%s")
                            }},confirmButton={TextButton(enabled=valid,onClick={
                                settings.save("customProviders",listOf(label+"|"+url)+settings.values("customProviders"))
                                providers=settings.providers();add=false
                            }){Text(uiLabel("Add"))}},dismissButton={TextButton(onClick={add=false}){Text(uiLabel("Cancel"))}})
                        }
                    }
                    "Manage alternative search engines"->{
                        var providers by remember { mutableStateOf(settings.providers()) }
                        var remove by remember { mutableStateOf<String?>(null) }
                        providers.forEach{(name,url)->key(name){
                            Row(Modifier.fillMaxWidth().padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically){
                                ProviderIcon(name,url)
                                Box(Modifier.weight(1f)){
                                    if(name==settings.defaultEngine()||name==settings.defaultEngine(true))Text(name+" · Default",Modifier.padding(16.dp))
                                    else toggle(name,"show_"+name,defaultProviderVisibility(name,url))
                                }
                                if(settings.values("customProviders").any{it.substringBefore('|')==name}){
                                    IconButton(onClick={remove=name},enabled=name!=settings.defaultEngine() && name!=settings.defaultEngine(true)){
                                        Icon(Icons.Default.Delete,"Remove "+name)
                                    }
                                }
                            }
                        }}
                        Option("Add or change a default search engine"){section="Default search engine"}
                        remove?.let{name->
                            AlertDialog(onDismissRequest={remove=null},title={Text("Remove "+name+"?")},
                                text={Text("This removes the custom search engine from Velox.")},
                                confirmButton={TextButton(onClick={
                                    settings.save("customProviders",settings.values("customProviders").filterNot{it.substringBefore('|')==name})
                                    providers=settings.providers()
                                    remove=null
                                }){Text(uiLabel("Remove"))}},
                                dismissButton={TextButton(onClick={remove=null}){Text(uiLabel("Cancel"))}})
                        }
                    }
                    "Search"->{
                        Option("Default search engine",settings.defaultEngine()){section="Default search engine"}
                        Option("Manage alternative search engines","Edit engines visible in the search menu"){section="Manage alternative search engines"}
                        if(!settings.flag("blockTools",false))toggle("Google Lens shortcut when using Google","lens",false)
                        Option("Add search widget to Home screen","Opens Velox with the keyboard ready"){
                            val manager=android.appwidget.AppWidgetManager.getInstance(context)
                            if(!manager.isRequestPinAppWidgetSupported||!manager.requestPinAppWidget(android.content.ComponentName(context,VeloxWidget::class.java),null,null))
                                android.widget.Toast.makeText(context,"Add Velox from your launcher’s Widgets menu", android.widget.Toast.LENGTH_LONG).show()
                        }
                        HorizontalDivider()
                        Text("Online suggestions",Modifier.padding(18.dp),style=MaterialTheme.typography.titleMedium)
                        Text("Send typed search words to Google, Bing, Wikipedia or DuckDuckGo when selected. Other engines use local suggestions only.",Modifier.padding(horizontal=18.dp))
                        var online by remember{mutableStateOf(settings.flag("online",false))}
                        toggle("Show search suggestions","online"){online=it;settings.setFlag("online",it)}
                        if(online){
                            toggle("Allow online suggestions in private tabs","onlinePrivate")
                            toggle("Show Google trending searches on empty input","trends")
                        }
                        HorizontalDivider()
                        Text("Address bar",Modifier.padding(18.dp),style=MaterialTheme.typography.titleMedium)
                        toggle("Show recent searches","recent",true)
                        toggle("Search browsing history","suggestHistory",true)
                        toggle("Search bookmarks","suggestBookmarks",true)
                        toggle("Search open tabs","suggestTabs",true)
                        toggle("Show clipboard links","clipboard")
                        if(!settings.flag("blockTools",false))toggle("Voice search","voice",true)
                        toggle("Autocomplete URLs","complete",true)
                    }
                    "Accessibility"->{
                        toggle("Keyboard compatibility for website search","searchIme",true)
                        Text("Reduces autocorrect interference in web search boxes. Turn off to use normal keyboard suggestions.",Modifier.padding(horizontal=18.dp),style=MaterialTheme.typography.bodySmall)
                        var auto by remember{mutableStateOf(settings.choice("zoom","System")=="System")}
                        var scale by remember{mutableFloatStateOf(settings.choice("zoom","100").toFloatOrNull()?:100f)}
                        fun applySize(){settings.choose("zoom",if(auto)"System" else scale.toInt().toString());browser.applyPreferences()}
                        Row(Modifier.padding(18.dp),verticalAlignment=Alignment.CenterVertically){
                            Text("Automatic font sizing",Modifier.weight(1f))
                            Switch(auto,{auto=it;applySize()})
                        }
                        Text("Website font size · "+if(auto)"Device default" else scale.toInt().toString()+"%",Modifier.padding(horizontal=18.dp))
                        Slider(scale,{scale=it},Modifier.padding(horizontal=18.dp),enabled=!auto,valueRange=50f..200f,steps=29,onValueChangeFinished={applySize()})
                        Text("This is how text will look on websites.",Modifier.padding(18.dp),fontSize=(if(auto)16f else scale*.16f).sp)
                        toggle("Zoom on all websites","forceZoom"){settings.setFlag("forceZoom",it);browser.applyPreferences()}
                    }
                    "Passwords","Autofill"->{
                        val passwords=section=="Passwords"
                        val manager=context.getSystemService(android.view.autofill.AutofillManager::class.java)
                        var active by remember{mutableStateOf(manager?.isEnabled==true)}
                        androidx.lifecycle.compose.LifecycleResumeEffect(context){
                            active=manager?.isEnabled==true
                            onPauseOrDispose{}
                        }
                        if(passwords){
                            toggle("Allow Autofill on login forms","fillLogins",true)
                            Text("Android's password provider handles saving, prompting and using logins across apps. Passwords are not stored in Velox.",Modifier.padding(16.dp))
                        }else{
                            toggle("Use Android Autofill in GeckoView","autofill",true)
                            toggle("Allow Autofill in private tabs","privateFill")
                            toggle("Allow address and contact forms","fillAddresses",true)
                            toggle("Allow payment card forms","fillCards",true)
                        }
                        Option(if(passwords)"Android password manager" else "Manage Android Autofill provider",
                            if(active)"Android Autofill is active" else "Choose a provider in Android settings"){
                            val actions=listOf("android.settings.CREDENTIAL_PROVIDER","android.settings.AUTOFILL_SETTINGS",Settings.ACTION_SECURITY_SETTINGS)
                            actions.firstOrNull{action->runCatching{context.startActivity(Intent(action))}.isSuccess}
                        }
                        Text("If a category is off, Velox also skips mixed forms containing it and unidentified fields. The Android provider manages saved values.",Modifier.padding(16.dp))
                        if(passwords)Option("Autofill and site exceptions","Manage private tabs and blocked domains"){nested("Autofill")}
                        else {
                        Text("Never autofill these sites",Modifier.padding(18.dp))
                        var hosts by remember{mutableStateOf(settings.values("excludedFill"))}
                        var host by remember{mutableStateOf("")}
                        OutlinedTextField(host,{host=it},Modifier.padding(horizontal=18.dp),singleLine=true,label={Text("Domain, e.g. example.com")})
                        TextButton(onClick={
                            val address=host.trim().lowercase().removePrefix("https://").removePrefix("http://")
                            val domain=externalWebUrl("https://"+address)?.let{Uri.parse(it).host}.orEmpty()
                            if(domain.isNotEmpty()){hosts=(listOf(domain)+hosts).distinct().take(100);settings.save("excludedFill",hosts);host=""}
                        }){Text(uiLabel("Add exception"))}
                        hosts.forEach{h->Option(h,"Tap to remove"){hosts=hosts-h;settings.save("excludedFill",hosts)}}
                        }
                    }
                    "Tabs"->{
                        Text("Tab view",Modifier.padding(18.dp))
                        options("tabsLayout",listOf("Grid","List"))
                        Text("Close inactive tabs when restoring",Modifier.padding(16.dp))
                        options("expire",listOf("Manually","After one day","After one week","After one month"))
                        toggle("Restore tabs on startup","restore_tabs",true){settings.restoreTabs=it;browser.persist()}
                        toggle("Show tab previews","previews",true){
                            settings.setFlag("previews",it)
                            if(!it)browser.clearPreviews()
                        }
                        Text("Tab organization", Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
                        toggle("Inactive tabs", "inactiveTabs", true)
                        Text("Separate tabs not viewed in two weeks without closing them.", Modifier.padding(horizontal=16.dp))
                        toggle("Tab groups", "tabGroups", true)
                        Text("Name groups in the tab overview. Regular tab groups are saved with restored tabs.", Modifier.padding(horizontal=16.dp))
                        toggle("Privacy report in tab manager","tabReport",true)
                    }
                    "AI controls"->{
                        var blocked by remember{mutableStateOf(settings.flag("blockTools",false))}
                        toggle("Block smart tools","blockTools"){
                            blocked=it;settings.setFlag("blockTools",it);browser.applyPreferences()
                        }
                        Text("Disables translation, local page highlights, listening, voice input and the Lens shortcut. Your individual choices are kept.",Modifier.padding(16.dp))
                        if(!blocked){
                            listOf("translations" to "Translations","summaries" to "Page summaries","voice" to "Voice search").forEach{(id,label)->
                                toggle(label,id,true){
                                    settings.setFlag(id,it)
                                    browser.applyPreferences()
                                }
                            }
                            toggle("Listen to page","listen",true){
                                settings.setFlag("listen",it)
                                browser.applyPreferences()
                            }
                            Text("Use an installed offline voice from Menu → More. Reload existing pages after enabling.",Modifier.padding(16.dp))
                            listOf("Translations","Page summaries","Search").forEach{target->
                                Option("More "+target.lowercase()+" settings",if(target=="Search")"Voice search and Lens" else detail(target)){nested(target)}
                            }
                        }
                    }
                    "Page summaries"->{
                        if(settings.flag("blockTools",false))Text("Disabled in AI controls",Modifier.padding(16.dp))
                        else {
                            var enabled by remember{mutableStateOf(settings.toolEnabled("summaries"))}
                            toggle("Summarize pages","summaries",true){enabled=it;settings.setFlag("summaries",it);browser.applyPreferences()}
                            if(enabled){
                                Text("Velox selects sentences locally. Reload existing pages after enabling highlights.",Modifier.padding(18.dp))
                                var shake by remember{mutableStateOf(settings.flag("shake",false))}
                                toggle("Shake to summarize","shake"){shake=it;settings.setFlag("shake",it)}
                                if(shake){
                                    Text("Shake sensitivity",Modifier.padding(16.dp))
                                    options("sensitivity",listOf("Low","Medium","High"),"Medium")
                                }
                            }
                        }
                    }
                    "Homepage"->{
                        Text(uiLabel("Wallpapers"),Modifier.padding(18.dp),style=MaterialTheme.typography.titleLarge)
                        WallpaperPicker(settings)
                        HorizontalDivider()
                        Text(uiLabel("Opening screen"),Modifier.padding(16.dp))
                        options("opening",listOf("Homepage","Last tab","After four hours"),settings.openingScreen())
                        Text("After four hours away, start on Home. Last tab requires tab restore. Private startup takes priority.",Modifier.padding(16.dp))
                        toggle("Continue browsing","continueTabs")
                        toggle("Recently visited","home_history")
                        StorySettings(settings)
                        toggle("Bookmarks","home_bookmarks")
                        toggle("Show site shortcuts","shortcuts_visible",true)
                        toggle("Privacy report","protection_button",true)
                    }
                    "Language"->{
                        AppLanguagePicker(settings)
                        HorizontalDivider()
                        Option("Preferred website language",appLanguageName(settings.choice("language","System"))) {
                            nested("Preferred website language")
                        }
                    }
                    "Preferred website language" -> {
                        LanguagePicker(settings,browser)
                    }
                    "Translations"->{
                        if(settings.flag("blockTools",false))Text("Disabled in AI controls",Modifier.padding(16.dp))
                        else {
                            var enabled by remember{mutableStateOf(settings.toolEnabled("translations"))}
                            toggle("Translate pages on device","translations",true){
                                enabled=it;settings.setFlag("translations",it);browser.applyPreferences()
                            }
                            if(enabled){
                                toggle("Offer to translate when possible","offerTranslation"){
                                    settings.setFlag("offerTranslation",it);browser.applyPreferences()
                                }
                                toggle("Download missing files when translating","downloadTranslation",true)
                                toggle("Only download languages on unmetered networks","translationUnmetered")
                                Text("Automatic translations only use installed files. The network preference also applies to manual language downloads in Velox. Extensions have their own settings.",Modifier.padding(16.dp))
                                Option("Automatic translation and downloads","Language files and site exceptions"){nested("Translation files")}
                                Option("Find translation extensions"){sheet="TranslateStore"}
                            }
                        }
                    }
                    "Translation files"->TranslationFiles(settings)
                    "Private browsing"->{
                        Option("Add private browsing shortcut","Pin to your Home screen"){pinPrivateTab(context)}
                        val lock=context.getSystemService(android.app.KeyguardManager::class.java)
                        if(lock.isDeviceSecure){
                            toggle("Require screen lock on return","privateLock")
                            Text("Locks Velox after it goes into the background with any private tab open.",Modifier.padding(16.dp))
                        }else Option("Set up a device lock"){launch(Settings.ACTION_SECURITY_SETTINGS)}
                        toggle("Start in a private tab","private_start")
                        toggle("Open external web links in private tabs","privateLinks")
                        toggle("Allow screenshots when unlocked","privateScreens")
                        Option("Open private tab","Private tabs are excluded from saved tabs and history"){browser.newTab(privateMode=true);exit()}
                    }
                    "HTTPS-Only Mode"->{
                        var mode by remember{mutableStateOf(settings.httpsMode)}
                        fun select(value:String){
                            if(value!="Off")settings.choose("lastHttps",value)
                            mode=value
                            settings.choose("https",value)
                            browser.applyPreferences()
                        }
                        Row(Modifier.settingsCapsule().padding(16.dp),verticalAlignment=Alignment.CenterVertically){
                            Text(uiLabel("HTTPS-Only Mode"),Modifier.weight(1f))
                            Switch(mode!="Off",{select(if(it)settings.choice("lastHttps",DEFAULT_HTTPS_MODE) else "Off")})
                        }
                        Text("Upgrade website connections to HTTPS and warn when a secure connection is unavailable.",Modifier.padding(16.dp))
                        if(mode!="Off")listOf("All tabs","Private tabs").forEach{value->
                            Row(Modifier.settingsCapsule().clickable{select(value)}.padding(16.dp),verticalAlignment=Alignment.CenterVertically){
                                RadioButton(mode==value,null)
                                Text(value,Modifier.padding(start=14.dp))
                            }
                        }
                    }
                    "Tracking exceptions"->SiteExceptions(browser,trackingOnly=true)
                    "Enhanced Tracking Protection"->{
                        var mode by remember{mutableStateOf(settings.choice("protection","Standard"))}
                        fun select(value:String){
                            if(value!="Off")settings.choose("lastProtection",value)
                            mode=value;settings.choose("protection",value);browser.applyPreferences()
                        }
                        Row(Modifier.fillMaxWidth().glassRow().padding(16.dp),verticalAlignment=Alignment.CenterVertically){
                            Text(uiLabel("Enhanced Tracking Protection"),Modifier.weight(1f))
                            Switch(mode!="Off",{select(if(it)settings.choice("lastProtection","Standard") else "Off")})
                        }
                        if(mode!="Off"){
                            listOf("Standard" to "Block common trackers and isolate cross-site cookies.",
                                "Strict" to "Also block tracking content, fingerprinting and cryptomining. Some sites may break.",
                                "Custom" to "Choose categories to block.").forEach{(level,description)->
                                Row(Modifier.fillMaxWidth().glassRow().clickable{select(level)}.padding(16.dp),verticalAlignment=Alignment.CenterVertically){
                                    RadioButton(mode==level,null)
                                    Column(Modifier.padding(start=14.dp)){
                                        Text(level)
                                        Text(description,style=MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                            if(mode=="Strict" || mode=="Custom"){
                                var major by remember{mutableStateOf(settings.flag("fixMajor",true))}
                                toggle("Fix major site issues","fixMajor",true){
                                    major=it
                                    settings.setFlag("fixMajor",it)
                                    browser.applyPreferences()
                                }
                                if(major)toggle("Fix minor site issues","fixMinor",false){
                                    settings.setFlag("fixMinor",it)
                                    browser.applyPreferences()
                                }
                                Text("Allow selected resources to keep sites working. This can reduce protection.",Modifier.padding(16.dp))
                            }
                            if(mode=="Custom"){
                                trackerTypes.keys.forEach{name->
                                    toggle(if(name=="Fingerprinters")"Known fingerprinters" else name,"block_$name",true){settings.setFlag("block_$name",it);browser.applyPreferences()}
                                }
                                toggle("Block redirect trackers","redirectProtection"){
                                    settings.setFlag("redirectProtection",it)
                                    browser.applyPreferences()
                                }
                                Text("Gecko can clear site data from redirect trackers. This may sign you out of some sites.",Modifier.padding(16.dp))
                                Text("Cookies",Modifier.padding(16.dp),style=MaterialTheme.typography.titleMedium)
                                if(settings.cookies) options("cookiePolicy",listOf(
                                    "Isolate cross-site cookies","Block tracker cookies",
                                    "Block cookies from unvisited sites","Block all third-party cookies",
                                    "Block all cookies","Allow all cookies"
                                ),settings.defaultCookiePolicy())
                                else Text("All cookies are disabled in Site settings.",Modifier.padding(16.dp))
                            }
                        }
                        Option("Exceptions","Sites with protection disabled"){nested("Tracking exceptions")}
                        Text("Suspected fingerprinters",Modifier.padding(16.dp),style=MaterialTheme.typography.titleMedium)
                        options("fingerprintScope",listOf("All tabs","Private tabs only","Off"),settings.fingerprintScope())
                        toggle("Tell websites not to share or sell data","gpc"){settings.setFlag("gpc",it);browser.applyPreferences()}
                        Text("Reload open pages to apply changes. Extensions can also block content.",Modifier.padding(16.dp))
                    }
                    "Site settings"->{
                        Text("Ask before access on secure sites. Turn off to block new requests. Reload to end an active session.",Modifier.padding(16.dp))
                        toggle("Desktop mode for new tabs","desktopDefault")
                        Text("Autoplay",Modifier.padding(16.dp))
                        options("autoplay",listOf("Browser default","Block audio","Block audio and video","Allow audio and video"))
                        Text("Ask before allowing",Modifier.padding(16.dp))
                        val devicePermissions=mapOf(
                            "Camera" to android.Manifest.permission.CAMERA,
                            "Microphone" to android.Manifest.permission.RECORD_AUDIO,
                            "Location" to android.Manifest.permission.ACCESS_COARSE_LOCATION
                        )
                        var granted by remember{mutableStateOf(emptySet<String>())}
                        androidx.lifecycle.compose.LifecycleResumeEffect(context){
                            granted=devicePermissions.filterValues{
                                context.checkSelfPermission(it)==android.content.pm.PackageManager.PERMISSION_GRANTED
                            }.keys
                            onPauseOrDispose{}
                        }
                        devicePermissions.keys.forEach{name->
                            toggle(name+if(name in granted)" · Android access granted" else " · Android permission needed","ask"+name,true)
                        }
                        webPermissions.values.forEach{toggle(it,"ask"+it,false)}
                        Text("Saved permissions may take priority. Reset them to apply new defaults. Website notifications require a push service and are unavailable.",Modifier.padding(16.dp))
                        Option("Android permissions","Review or revoke device access"){launch(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,true)}
                        Option("Exceptions","Review or reset saved website decisions"){nested("Site exceptions")}
                        toggle("Allow cookies","cookies",true){settings.cookies=it;browser.applyCookies()}

                    }
                    "Site exceptions"->SiteExceptions(browser)
                    "Delete browsing data"->BrowsingDataControls(settings,browser)
                    "Delete browsing data on quit"->BrowsingDataControls(settings,browser,onQuit=true)
                    "Open links in apps"->{
                        Text("Phone, email, SMS, maps and store links tapped on websites. Private tabs always ask unless blocked. Web links stay in Velox.",Modifier.padding(16.dp))
                        options("linkMode",listOf("Always","Ask before opening","Never"),settings.linkMode())
                    }
                    "Data collection"->Text("History, bookmarks and preferences are stored locally. Searches go to the selected provider. Extensions and filter updates contact their publishers. Downloads use Android networking.",Modifier.padding(18.dp))
                    "About Velox"->{
                        Option("Check for updates","Check the latest Velox release",click = LocalUpdateCheck.current)
                        Text("Velox "+context.packageManager.getPackageInfo(context.packageName,0).versionName,Modifier.padding(18.dp),style=MaterialTheme.typography.titleLarge)
                        Option("FFmpegKit 6.1.1", "Android fork · Source and build information") {
                            browser.newTab("https://github.com/moizhassankh/ffmpeg-kit-android-16KB/tree/0ea7de70ceb270dadb15e4468d94a7648babe1b3", browser.current.privateMode)
                            exit()
                        }
                        Option("Bundled FFmpeg", "GNU GPL v3 or later · View license") {
                            browser.newTab("https://www.gnu.org/licenses/gpl-3.0.html", browser.current.privateMode)
                            exit()
                        }
                        Option("FFmpegKit wrapper", "GNU LGPL v3 · View license") {
                            browser.newTab("https://www.gnu.org/licenses/lgpl-3.0.html", browser.current.privateMode)
                            exit()
                        }
                        Option("Mozilla GeckoView","Mozilla Public License 2.0"){browser.newTab("https://www.mozilla.org/MPL/2.0/");exit()}
                        Option("Source code"){browser.newTab("https://github.com/saifalisew1508/Velox");exit()}
                    }
                }
            }
        }
    }
}
