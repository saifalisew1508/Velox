package com.saif.downloader

import android.content.Intent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import android.widget.Toast
import androidx.compose.material3.Surface
import androidx.activity.compose.BackHandler
import android.os.Bundle
import android.text.format.Formatter
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    internal val siteAccess=SiteAccess(this)
    private val browserRequest=registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()){
        val roles=getSystemService(android.app.role.RoleManager::class.java)
        if(roles.isRoleHeld(android.app.role.RoleManager.ROLE_BROWSER))Toast.makeText(this,"Velox is your default browser", Toast.LENGTH_SHORT).show()
        else Toast.makeText(this,"Default browser unchanged. You can also choose Velox in Default apps.", Toast.LENGTH_LONG).show()
    }
    internal fun chooseBrowser(){
        val roles=getSystemService(android.app.role.RoleManager::class.java)
        val role=android.app.role.RoleManager.ROLE_BROWSER
        if(!roles.isRoleAvailable(role)||roles.isRoleHeld(role))openDefaults(this)
        else runCatching{browserRequest.launch(roles.createRequestRoleIntent(role))}.onFailure{openDefaults(this)}
    }
    private fun offerManager(url:String):Boolean{
        if(validatedUrl(url)==null||!AppSettings(this).flag("externalManager",false))return false
        val view=Intent(Intent.ACTION_VIEW,android.net.Uri.parse(url))
        val chooser=Intent.createChooser(view,"Choose a download app").putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS,arrayOf(componentName,android.content.ComponentName(this,MainActivity::class.java)))
        return runCatching{startActivity(chooser);true}.getOrDefault(false)
    }
    private val transfersFlow=MutableStateFlow<List<Transfer>>(emptyList())
    private val requests=Channel<Unit>(Channel.CONFLATED)

    private var formatRequest: String? = null
    private fun openSharedPage(url: String) {
        formatRequest = youtubeId(url)
        externalPage = sharedVideoPage(url)
    }
    private var externalPage by mutableStateOf("")
    private var privateShortcut by mutableStateOf(false)
    private var locked by mutableStateOf(false)
    private var resumeHome by mutableStateOf(false)
    override fun onStart(){
        super.onStart()
        val settings=AppSettings(this)
        if(hasStarted && settings.openingScreen()=="After four hours" && settings.openHome(System.currentTimeMillis()))resumeHome=true
        hasStarted=true
    }
    private var hasStarted=false
    private var hasPrivateTabs:()->Boolean={false}
    private val unlock=registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()){
        if(it.resultCode==android.app.Activity.RESULT_OK)locked=false
    }
    override fun onStop(){
        val prefs=AppSettings(this)
        prefs.backgrounded()
        if(hasPrivateTabs() && prefs.flag("privateLock",false))locked=true
        super.onStop()
    }
    private var widgetSearch by mutableStateOf(false)
    private var incoming by mutableStateOf("")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        accept(intent)
        val engine = DownloadEngine(this)
        setContent {
            val settings = remember { AppSettings(this) }
            val theme=settings.theme
            var page by rememberSaveable { mutableStateOf("Browser") }
            androidx.compose.runtime.SideEffect{siteAccess.browsing=!locked && page=="Browser"}
            var pendingDownload by remember { mutableStateOf("") }
            val browser = remember { BrowserSession(this, settings) }
            var geckoEnabled by remember { mutableStateOf(settings.geckoEnabled) }
            val gecko=remember { lazy { GeckoBrowser(this,settings) } }
            DisposableEffect(gecko){
                hasPrivateTabs={gecko.isInitialized() && gecko.value.tabs.any{it.privateMode}}
                onDispose{hasPrivateTabs={false};if(gecko.isInitialized())gecko.value.close()}
            }
            LaunchedEffect(resumeHome,locked){
                if(!locked && resumeHome){
                    resumeHome=false
                    if(page=="Browser" && geckoEnabled && !privateShortcut && !widgetSearch && externalPage.isEmpty() && incoming.isEmpty()){
                        val b=gecko.value
                        if(!b.current.privateMode && b.current.url.isNotEmpty()){
                            val home=b.tabs.firstOrNull{!it.privateMode && it.surface==TabSurface.HOME}
                            if(home!=null)b.activate(home) else if(b.tabs.count{!it.privateMode}<20)b.newTab()
                        }
                    }
                }
            }
            LaunchedEffect(privateShortcut,locked){
                if(locked)return@LaunchedEffect
                if(privateShortcut){
                    page="Browser";geckoEnabled=true
                    val b=gecko.value
                    val existing=b.tabs.firstOrNull{it.privateMode && it.url.isBlank()}
                    if(existing!=null)b.activate(existing) else b.newTab(privateMode=true)
                    if(b.current.privateMode && b.current.url.isBlank())b.focusAddress=true
                    privateShortcut=false
                }
            }
            LaunchedEffect(externalPage,locked){
                if(locked)return@LaunchedEffect
                if(externalPage.isNotBlank()){
                    page="Browser";geckoEnabled=true
                    val b=gecko.value
                    val privateLink=b.current.privateMode||settings.flag("privateLinks",false)
                    if(b.tabs.count{it.privateMode==privateLink}<20){
                        b.newTab(externalPage,privateMode=privateLink)
                        val id = formatRequest
                        if (id != null && id == youtubeId(externalPage)) b.current.requestedVideo = id
                        else if(socialPage(externalPage))Toast.makeText(this@MainActivity,"Play the post, then tap the download arrow to see available media", Toast.LENGTH_LONG).show()
                    }else android.widget.Toast.makeText(this@MainActivity,"Close a tab before opening another link", android.widget.Toast.LENGTH_LONG).show()
                    formatRequest = null
                    externalPage=""
                }
            }
            LaunchedEffect(widgetSearch,locked){if(widgetSearch && !locked){
                page="Browser";geckoEnabled=true
                val b=gecko.value
                if(b.current.url.isNotEmpty()&&b.tabs.count{it.privateMode==b.current.privateMode}<20)b.newTab(privateMode=b.current.privateMode)
                b.focusAddress=true;widgetSearch=false
            }}

            val appScope=rememberCoroutineScope()
            val approveBrowserDownload = rememberDownloadApproval(locked)
            fun queue(link:String,title:String?=null,request:MediaRequestContext=MediaRequestContext(),direct:MediaLinkResult?=null) {
                val tab = if (geckoEnabled) gecko.value.current else null
                val privateMode = tab?.privateMode == true || (direct?.request ?: request).privateMode
                val source = if (privateMode) null else tab?.url ?: browser.url
                val icon = if (privateMode) null else tab?.favicon
                val headers = (direct?.request ?: request).copy(privateMode = privateMode)
                approveBrowserDownload(usesHttp(link, headers.audioTrack, direct?.url)) gate@{
                    val external = title == null && direct?.playerFile != true && mediaSuffix(link) !in setOf("m3u8", "mpd")
                    if (!privateMode && external && offerManager(link)) return@gate
                    appScope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                val jobId = when {
                                    direct?.playerFile == true -> engine.enqueuePlayer(direct.copy(request = headers))
                                    title != null -> engine.enqueueStream(link, title, headers)
                                    else -> engine.enqueue(link, headers, direct?.title, direct?.mime)
                                }
                                if (!privateMode) {
                                    StreamStore(this@MainActivity).source(jobId, source, icon)
                                    LiveTransfers.links[jobId] = LiveTransfers.Links(link, source?.let(::validatedUrl),
                                        direct?.thumbnail, direct?.thumbnailFrame)
                                }
                            }
                            requests.trySend(Unit)
                            page = "Downloads"
                        } catch (e: Exception) {
                            if (e is kotlinx.coroutines.CancellationException) throw e
                            Toast.makeText(this@MainActivity, "Download could not start", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
            DisposableEffect(browser) { onDispose { browser.close() } }
            LaunchedEffect(settings.adBlock) {
                if(!settings.adBlock)return@LaunchedEffect
                withContext(Dispatchers.IO) {
                    FilterProfile.entries.forEach { profile ->
                        if(!settings.adBlock||!settings.filterEnabled(profile))return@forEach
                        val count=AdBlock.load(this@MainActivity,profile)
                        if(settings.adBlock&&settings.filterEnabled(profile)&&count==0&&settings.flag("autoFilters",true))
                            runCatching{AdBlock.refresh(this@MainActivity,profile)}
                    }
                }
            }
            LaunchedEffect(engine){
                if(!settings.flag("indexedAttachments21",false)){
                    withContext(Dispatchers.IO){
                        runCatching{engine.restoreSavedFiles()}.onSuccess{settings.setFlag("indexedAttachments21",true)}
                    }
                    requests.trySend(Unit)
                }
            }
            LaunchedEffect(engine) {
                this@MainActivity.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    launch(Dispatchers.IO) {
                        TransferDatabase.get(applicationContext).invalidationTracker
                            .createFlow("transfers", "transfer_flags")
                            .collect {
                                requests.trySend(Unit)
                                // Coalesce bursts of segment completions into one UI refresh.
                                kotlinx.coroutines.delay(250)
                            }
                    }
                    while (true) {
                        val snapshot = withContext(Dispatchers.IO) { runCatching { engine.list() }.getOrNull() }
                        if (snapshot != null) transfersFlow.value = snapshot
                        // Room notifies us about worker writes. Only system downloads
                        // and stale speed readings need another timed sample.
                        if (snapshot == null || snapshot.any { (it.id >= 0 && it.active) || it.speed > 0 }) {
                            withTimeoutOrNull(1000L) { requests.receive() }
                        } else requests.receive()
                    }
                }
            }
            LaunchedEffect(engine){
                transfersFlow.collect{entries->
                    for(entry in entries){
                        if (!entry.complete || !entry.completionPending) continue
                        val claimed = withContext(Dispatchers.IO) {
                            runCatching { engine.claimCompletion(entry.id) }.getOrDefault(false)
                        }
                        if (!claimed) continue
                        if(settings.completionSound)runCatching{
                            android.media.RingtoneManager.getRingtone(this@MainActivity,android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION))?.play()
                        }
                        if(settings.completionVibration)runCatching{
                            @Suppress("DEPRECATION")
                            val vibrator=getSystemService(android.os.Vibrator::class.java)
                            vibrator?.vibrate(android.os.VibrationEffect.createOneShot(180,android.os.VibrationEffect.DEFAULT_AMPLITUDE))
                        }
                        val format=if(entry.stream)"m3u8"else mediaSuffix(entry.url).ifBlank{mediaSuffix(entry.name)}
                        if(settings.autoConvert(format)&&entry.mime!="video/mp4"){
                            val uri = withContext(Dispatchers.IO) { engine.localUri(entry.id) } ?: continue
                            Toast.makeText(this@MainActivity,"Converting to MP4…",Toast.LENGTH_SHORT).show()
                            try{autoExportMp4(this@MainActivity,uri);Toast.makeText(this@MainActivity,"Converted MP4 saved",Toast.LENGTH_LONG).show()}
                            catch(e:Exception){if(e is kotlinx.coroutines.CancellationException)throw e;Toast.makeText(this@MainActivity,"MP4 conversion failed; original kept",Toast.LENGTH_LONG).show()}
                        }
                    }
                }
            }
            LaunchedEffect(theme){
                if(gecko.isInitialized())gecko.value.applyAppearance()
            }
            val dark = when(theme) { "Light" -> false; "Dark" -> true; else -> isSystemInDarkTheme() }
            LaunchedEffect(incoming,locked) {
                if(locked)return@LaunchedEffect
                if(incoming.isNotBlank()){
                    if(socialPage(incoming))openSharedPage(incoming)
                    else {pendingDownload=incoming;page="Downloads"}
                    incoming=""
                }
            }
            if(locked){
                BackHandler{moveTaskToBack(true)}
                MaterialTheme{
                    Surface(Modifier.fillMaxSize()){
                        Column(Modifier.safeDrawingPadding().padding(24.dp),verticalArrangement=Arrangement.Center,
                            horizontalAlignment=Alignment.CenterHorizontally){
                            Text("Private tabs locked",style=MaterialTheme.typography.headlineSmall)
                            Button(onClick={
                                val manager=getSystemService(android.app.KeyguardManager::class.java)
                                val prompt=manager.createConfirmDeviceCredentialIntent("Unlock Velox","Access private tabs")
                                if(prompt!=null)runCatching{unlock.launch(prompt)}.onFailure{
                                    Toast.makeText(this@MainActivity,"Unable to open device lock", Toast.LENGTH_LONG).show()
                                }else Toast.makeText(this@MainActivity,"Device lock unavailable. Close Velox to discard private tabs.", Toast.LENGTH_LONG).show()
                            }){Text("Unlock")}
                            TextButton(onClick={finishAndRemoveTask()}){Text("Close Velox and discard private tabs")}
                        }
                    }
                }
                return@setContent
            }
            SideEffect {
                androidx.core.view.WindowCompat.getInsetsController(window,window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            MaterialTheme(colorScheme = if (dark) darkColorScheme(
                background=Color(0xFF1C1B22),onBackground=Color(0xFFF5F3FF),
                surface=Color(0xFF302F36),onSurface=Color(0xFFF5F3FF),
                surfaceVariant=Color(0xFF393840),onSurfaceVariant=Color(0xFFCBC8D3),
                primary=Color(0xFFC5B4FF),onPrimary=Color(0xFF31166C),
                primaryContainer=Color(0xFF583CA1),onPrimaryContainer=Color(0xFFF5F3FF),
                secondaryContainer=Color(0xFF42365C),onSecondaryContainer=Color(0xFFF5F3FF),
                outline=Color(0xFF687589),outlineVariant=Color(0xFF3C4654),
                surfaceContainer=Color(0xFF232228),surfaceContainerHigh=Color(0xFF302F36))
                else lightColorScheme(
                background=Color(0xFFF8F7FC),onBackground=Color(0xFF17142C),
                surface=Color(0xFFFFFFFF),onSurface=Color(0xFF17142C),
                surfaceVariant=Color(0xFFEFEDF6),onSurfaceVariant=Color(0xFF625F6E),
                primary=Color(0xFF7044D6),onPrimary=Color.White,
                primaryContainer=Color(0xFFE6DCFF),onPrimaryContainer=Color(0xFF17142C),
                secondaryContainer=Color(0xFFE9E2F8),onSecondaryContainer=Color(0xFF17142C),
                outline=Color(0xFF738194),outlineVariant=Color(0xFFC8D0D8),
                surfaceContainer=Color(0xFFF5F3FB),surfaceContainerHigh=Color(0xFFF8F7FC))) {
                AppLanguage(settings) {
                Updates {
                GlassScene(dark,settings,page!="Browser" || (geckoEnabled && gecko.value.current.surface==TabSurface.HOME)) {
                    val screen = if (page == "Downloads" || page == "Files")
                        Modifier.previewBack { page = "Browser" }
                    else Modifier
                    Column(screen.fillMaxSize().safeDrawingPadding().imePadding()) {
                        if(page=="Downloads"||page=="Files")Row(Modifier.fillMaxWidth().height(60.dp),verticalAlignment=Alignment.CenterVertically){
                            IconButton(onClick={page="Browser"}){Icon(Icons.Default.ArrowBack,"Back")}
                            Text(uiLabel(page),Modifier.weight(1f).padding(start=12.dp),style=MaterialTheme.typography.headlineSmall)
                            IconButton(onClick={page=if(page=="Files")"Downloads" else "Files"}){Icon(Icons.Default.List,"Switch files and downloads")}
                            IconButton(onClick={gecko.value.startSection="Download Settings";page="Settings"}){Icon(Icons.Default.Settings,"Download settings")}
                        }
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            when(page) {
                                "Browser" -> if(geckoEnabled)GeckoBrowserPanel(gecko.value,settings,onPage={page=it},onQuit={gecko.value.quit{finishAndRemoveTask()}},onSettings={page="Settings"},onLegacy={settings.geckoEnabled=false;geckoEnabled=false},onVerifiedDownload={media->queue(media.transferUrl(),direct=media)},onStream={link,title,request->queue(link,title,request)})else BrowserPanel(browser,onDownloads={page="Downloads"},onDownload={queue(it)},onStream={link,title,request->queue(link,title,request)},onSettings={page="Settings"},onVerifiedDownload={media->queue(media.transferUrl(),direct=media)})
                                "Downloads" -> Box(Modifier.padding(horizontal=12.dp)){Downloads(engine,pendingDownload,{pendingDownload=""},false)}
                                "Files" -> Box(Modifier.padding(horizontal=12.dp)){Downloads(engine,"",{},true)}
                                else -> BrowserPreferences(settings,theme,gecko.value,{page="Browser"}){section->
                                    SettingsPanel(section,settings,theme,onTheme={settings.theme=it},onClearSites={browser.clearSites();if(gecko.isInitialized())gecko.value.clearSites()},onBrowserEngine={geckoEnabled=it},onClearCookies={if(gecko.isInitialized())gecko.value.clearCookies()})}
                            }
                        }
                    }
                }
                }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); accept(intent) }

    private fun accept(intent: Intent?) {
        // The activity is also the launcher and default-browser entry point.
        // Never forward a received intent, ClipData, grants or arbitrary extras.
        try {
            if (intent == null) return
            when (intent.action) {
                Intent.ACTION_VIEW -> externalWebUrl(intent.dataString)?.let { formatRequest = null; externalPage = it }
                Intent.ACTION_SEND -> if (intent.type?.substringBefore(';')?.trim().equals("text/plain", true)) {
                    val text = runCatching { intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString() }.getOrNull()
                    sharedWebUrl(text)?.let { incoming = it }
                }
                PRIVATE_SHORTCUT -> if (intent.data == null) privateShortcut = true
                Intent.ACTION_SEARCH -> if (intent.data == null) widgetSearch = true
            }
        } finally {
            setIntent(Intent(this, MainActivity::class.java).setAction(Intent.ACTION_MAIN))
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun Downloads(engine: DownloadEngine, shared: String, consumed: () -> Unit, filesOnly: Boolean) {
        val settings=remember{AppSettings(this@MainActivity)}
        var showNew by rememberSaveable{mutableStateOf(false)}
        var batchDraft by remember { mutableStateOf<String?>(null) }
        var url by remember { mutableStateOf("") }
        var statusFilter by rememberSaveable { mutableStateOf(if(filesOnly) "Completed" else "All") }
        var kindFilter by rememberSaveable { mutableStateOf("All types") }
        val transfers by transfersFlow.collectAsState()
        var deleting by remember { mutableStateOf<Transfer?>(null) }
        var submitting by remember { mutableStateOf(false) }
        var converter by remember { mutableStateOf(false) }
        var convertUri by remember { mutableStateOf<android.net.Uri?>(null) }
        val snack = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()
        val clipboard = LocalClipboardManager.current

        fun refresh(){requests.trySend(Unit)}
        var scanning by remember{mutableStateOf(false)}
        fun restoreFiles(){
            if(scanning)return
            scanning=true
            scope.launch{
                val message=try{
                    val count=withContext(Dispatchers.IO){engine.restoreSavedFiles()}
                    refresh()
                    if(count==0)"No additional completed files found in Downloads/Velox" else "Found $count saved files. See Files."
                }catch(e:Exception){
                    if(e is kotlinx.coroutines.CancellationException)throw e
                    "Could not check Downloads/Velox. Open Device downloads."
                }finally{scanning=false}
                snack.showSnackbar(message)
            }
        }
        LaunchedEffect(engine,filesOnly){refresh()}
        LaunchedEffect(shared) { if (shared.isNotBlank()) { url = shared;showNew=true; consumed() } }
        if (!filesOnly) batchDraft?.let { initial ->
            BatchDownloadDialog(
                initial = initial,
                enqueue = { engine.enqueueBatch(it) },
                onRecorded = {
                    url = ""
                    showNew = false
                    refresh()
                },
                onClose = { message ->
                    batchDraft = null
                    if (message != null) scope.launch { snack.showSnackbar(message) }
                },
            )
        }
        val approveDownload = rememberDownloadApproval()
        fun submit(value: String, clear: Boolean, streamTitle: String?) {
            if (submitting) return
            if(socialPage(value.trim())){
                openSharedPage(value.trim());url="";showNew=false;return
            }
            if(streamTitle==null&&mediaSuffix(value) !in setOf("m3u8","mpd")&&offerManager(value))return
            submitting = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) { if(streamTitle!=null)engine.enqueueStream(value,streamTitle)else engine.enqueue(value) }
                    if (clear){url="";showNew=false}
                    refresh()
                    snack.showSnackbar("Download queued")
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    snack.showSnackbar(e.message ?: "Could not start download")
                } finally { submitting = false }
            }
        }
        fun download(value: String, clear: Boolean = false, streamTitle: String? = null) {
            if (submitting) return
            approveDownload(usesHttp(value)) { submit(value, clear, streamTitle) }
        }
        fun forget(entry: Transfer) {
            deleting = null
            scope.launch {
                try {
                    withContext(Dispatchers.IO) { engine.hideFromHistory(entry.id) }
                    refresh()
                } catch (failure: Exception) {
                    if (failure is kotlinx.coroutines.CancellationException) throw failure
                    snack.showSnackbar("Could not remove from history")
                }
            }
        }
        var search by rememberSaveable(filesOnly) { mutableStateOf("") }
        var sort by rememberSaveable(filesOnly) { mutableStateOf(TransferSort.DEFAULT) }
        val history = settings.downloadHistory
        val filtered = remember(transfers, filesOnly, history, search, statusFilter, kindFilter, sort) {
            transfers.filter { entry ->
                if (filesOnly) entry.complete
                else !entry.hiddenFromHistory && (history || entry.active || entry.failed)
            }.matchingTransfers(search, statusFilter, kindFilter, sort)
        }

        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0,0,0,0),
            snackbarHost = { SnackbarHost(snack) }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 2.dp)) {
                if(!filesOnly&&showNew) GlassPanel(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(uiLabel("New download"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                            TextButton(enabled = !submitting, onClick = { batchDraft = url }) {
                                Text(uiLabel("Batch download"))
                            }
                        }
                        OutlinedTextField(value = url, onValueChange = { url = it }, singleLine = true,
                            label = { Text(uiLabel("File, media or social post URL")) },
                            modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(enabled = !submitting, onClick = {
                                val pasted = clipboard.getText()?.text.orEmpty()
                                if (pasted.length > MAX_BATCH_CHARACTERS ||
                                    pasted.lineSequence().filter { it.isNotBlank() }.take(2).count() > 1)
                                    batchDraft = pasted
                                else url = pasted.trim()
                            }) { Text(uiLabel("Paste link")) }
                            Button(onClick = { download(url, true) }, enabled = !submitting && url.isNotBlank(),
                                modifier = Modifier.weight(1f)) { Text(uiLabel(if(socialPage(url.trim()))"Find media" else "Download")) }
                        }
                    }
                }
                if(!filesOnly)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                    TextButton(onClick={showNew=!showNew}){Text(if(showNew)uiLabel("Close") else "＋  "+uiLabel("New download"))}
                    TextButton(onClick={runCatching{startActivity(Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS))}.onFailure{Toast.makeText(this@MainActivity,"Open Downloads in Files", Toast.LENGTH_SHORT).show()}}){Text(uiLabel("Device downloads"))}
                }
                if(filesOnly)TextButton(onClick={restoreFiles()},enabled=!scanning){
                    Text(if(scanning)"Checking Downloads/Velox…" else "Find saved files in Downloads/Velox")
                }
                if(filesOnly||transfers.isNotEmpty()){
                    TransferTools(filtered, filesOnly, engine, { refresh() }, snack, search, { search = it }, sort, { sort = it })
                    var types by remember{mutableStateOf(false)}
                    LazyRow(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                        item{
                            Box{
                                FilterChip(selected=kindFilter!="All types",onClick={types=true},label={Text(uiLabel(kindFilter)+" ▾")})
                                DropdownMenu(expanded=types,onDismissRequest={types=false}){
                                    (listOf("All types")+MediaKind.entries.map{it.label}).forEach{kind->
                                        DropdownMenuItem(text={Text(uiLabel(kind))},onClick={kindFilter=kind;types=false})
                                    }
                                }
                            }
                        }
                        if(filesOnly)item{TextButton(onClick={convertUri=null;converter=true}){Text("Convert to MP4")}}
                        else items(listOf("All","Active","Paused","Queued","Completed","Failed")){status->
                            FilterChip(selected=statusFilter==status,onClick={statusFilter=status},label={Text(status)})
                        }
                    }
                }
                val motion = LocalMotion.current.enabled
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
                    if (filtered.isEmpty()) {
                        item(key = "empty") {
                            val transition = if (motion) Modifier.animateItem() else Modifier
                            Box(transition.fillParentMaxSize(), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(82.dp),
                                        tint = MaterialTheme.colorScheme.primary)
                                    Text(if (transfers.isEmpty()) "No downloads yet" else "No matching downloads",
                                        style = MaterialTheme.typography.titleMedium)
                                    if (transfers.isEmpty() && !filesOnly)
                                        Text("Your Velox transfers will appear here.", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                    items(filtered,key={it.id}){entry->
                        CompactDownload(entry,engine,settings.downloadDetails,!filesOnly,
                            modifier = if (motion) Modifier.animateItem() else Modifier,
                            refresh={refresh()},notice={message->scope.launch{snack.showSnackbar(message)}},
                            retry={if(entry.id>=0)download(entry.url) else {val page=LiveTransfers.links[entry.id]?.page?.takeUnless { entry.privateDownload } ?: entry.site.takeIf{it.isNotEmpty()}?.let{"https://$it"};if(page!=null)externalPage=page else Toast.makeText(this@MainActivity,"Original URL missing. Reopen the website.", Toast.LENGTH_LONG).show()}},
                            convert = {
                                scope.launch {
                                    val uri = withContext(Dispatchers.IO) {
                                        runCatching { engine.localUri(entry.id) }.getOrNull()
                                    }
                                    if (uri == null) snack.showSnackbar("File unavailable")
                                    else {
                                        convertUri = uri
                                        converter = true
                                    }
                                }
                            },
                            forget={forget(entry)},delete={deleting=entry})
                    }
                }
            }
        }
        if(converter) Mp4Converter(convertUri){converter=false;convertUri=null}
        deleting?.let { entry ->
            AlertDialog(onDismissRequest = { deleting = null },
                title = { Text(if (entry.active) "Cancel download?" else "Delete download?") },
                text = { Column{
                    Text("Delete removes the file from your device.")
                    if(entry.complete&&!filesOnly){
                        TextButton(onClick={forget(entry)}){Text("Remove from history only")}
                    }
                } },
                confirmButton = { TextButton(onClick = {
                    deleting = null
                    scope.launch {
                        try { withContext(Dispatchers.IO) { engine.remove(entry.id) }; refresh() }
                        catch (e: Exception) {
                            if (e is kotlinx.coroutines.CancellationException) throw e
                            snack.showSnackbar("Could not remove download")
                        }
                    }
                }) { Text(if(entry.active)"Cancel download" else "Delete file") } },
                dismissButton = { TextButton(onClick = { deleting = null }) { Text("Keep") } })
        }
    }
}
