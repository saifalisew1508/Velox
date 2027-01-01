package com.saif.downloader

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.TranslationsController.RuntimeTranslation as Models
import org.mozilla.geckoview.TranslationsController.SessionTranslation as Translator
import java.util.Locale
import androidx.compose.ui.platform.LocalContext

private fun allowModelDownload(context: android.content.Context, settings: AppSettings): Boolean {
    if (!settings.flag("translationUnmetered", false)) return true
    val network = context.getSystemService(android.net.ConnectivityManager::class.java) ?: return false
    return runCatching { network.activeNetwork != null && !network.isActiveNetworkMetered }.getOrDefault(false)
}

internal fun GeckoTab.observeTranslations(settings:AppSettings){
    session.setTranslationsSessionDelegate(object:Translator.Delegate{
        private var attempted=""
        private fun translateIfRequested(){
            val page=url
            if(privateMode || secureOrigin(page)==null || attempted==page || !settings.toolEnabled("translations"))return
            val from=sourceLanguage.substringBefore('-')
            if (from in settings.values("neverLanguages")) return
            val to=settings.values("translationPairs").firstOrNull{it.startsWith("$from|")}?.substringAfter('|')?:return
            val engine=session.sessionTranslation?:return
            attempted=page
            engine.getNeverTranslateSiteSetting().accept({never->
                if(never==false && url==page && settings.toolEnabled("translations") && "$from|$to" in settings.values("translationPairs")){
                    offerTranslation=false
                    // Automatic translation never initiates a language download.
                    val offline=Translator.TranslationOptions.Builder().downloadModel(false).build()
                    engine.translate(from,to,offline).accept({},{if(url==page && settings.flag("offerTranslation",false))offerTranslation=true})
                }
            },{})
        }
        override fun onTranslationStateChange(session:GeckoSession,translationState:Translator.TranslationState?){
            sourceLanguage=translationState?.detectedLanguages?.docLangTag.orEmpty()
            if(sourceLanguage.isNotEmpty() && translationState?.requestedTranslationPair==null)translateIfRequested()
        }
        override fun onOfferTranslate(session:GeckoSession){
            if(!privateMode && settings.toolEnabled("translations") && settings.flag("offerTranslation",false)
                && sourceLanguage.substringBefore('-') !in settings.values("neverLanguages")
                && url.isNotBlank() && offeredUrl!=url && attempted!=url){
                offeredUrl=url
                offerTranslation=true
            }
        }
    })
}

private fun languageName(code:String)=if(code.isBlank())"Choose language" else Locale.forLanguageTag(code).displayName.ifBlank{code}

@Composable
private fun LanguageButton(label:String,value:String,codes:List<String>,choose:(String)->Unit){
    var expanded by remember{mutableStateOf(false)}
    Box{
        OutlinedButton(onClick={expanded=true},enabled=codes.isNotEmpty()){
            Text("$label · "+languageName(value))
        }
        DropdownMenu(expanded,{expanded=false},Modifier.heightIn(max=300.dp)){
            codes.forEach{code->DropdownMenuItem(text={Text(languageName(code))},onClick={choose(code);expanded=false})}
        }
    }
}

@Composable
internal fun TranslatePage(tab:GeckoTab,s:AppSettings,close:()->Unit){
    val context = LocalContext.current
    val translator=tab.session.sessionTranslation
    var sources by remember{mutableStateOf(emptyList<String>())}
    var targets by remember{mutableStateOf(emptyList<String>())}
    var from by remember{mutableStateOf(tab.sourceLanguage)}
    var to by remember{mutableStateOf(s.choice("translateTo",Locale.getDefault().language))}
    var note by remember{mutableStateOf("Checking supported languages…")}
    var busy by remember{mutableStateOf(false)}
    val page=tab.url
    LaunchedEffect(Unit){
        Models.listSupportedLanguages().accept({support->
            sources=support?.fromLanguages.orEmpty().map{it.code}.distinct().sortedBy(::languageName)
            targets=support?.toLanguages.orEmpty().map{it.code}.distinct().sortedBy(::languageName)
            if(from !in sources)from=from.substringBefore('-').takeIf{it in sources}.orEmpty()
            if(to !in targets)to=targets.firstOrNull{it=="en"}?:targets.firstOrNull().orEmpty()
            note=if(sources.isEmpty()||targets.isEmpty())"Translations unavailable on this device."
                else if (!s.flag("downloadTranslation",true) || !allowModelDownload(context,s))
                    "Using downloaded languages only."
                else "Translation runs on this device. Missing language files may download from Mozilla."
        },{note="Could not load languages. Check your connection."})
    }
    AlertDialog(onDismissRequest=close,title={Text("Translate page")},text={
        Column(Modifier.verticalScroll(rememberScrollState())){
            LanguageButton("From",from,sources){from=it}
            LanguageButton("To",to,targets){to=it}
            Text(note)
            TextButton(enabled=!busy && translator!=null,onClick={
                translator?.restoreOriginalPage()?.accept({if(tab.url==page)close()},{note="Could not restore this page."})
            }){Text("Show original")}
            if(!tab.privateMode && secureOrigin(page)!=null)TextButton(onClick={
                translator?.setNeverTranslateSiteSetting(true)?.accept({tab.offerTranslation=false;note="Translation offers disabled for this site."},{note="Could not save site preference."})
            }){Text("Never translate this site automatically")}
        }
    },confirmButton={
        TextButton(enabled=!busy && from in sources && to in targets && from!=to && translator!=null,onClick={
            busy=true
            note="Translating…"
            if(!tab.privateMode)s.choose("translateTo",to)
            val options=Translator.TranslationOptions.Builder().downloadModel(s.flag("downloadTranslation",true) && allowModelDownload(context,s)).build()
            translator?.translate(from,to,options)?.accept({if(tab.url==page)close()},{
                busy=false
                note="Translation failed. Check the language pair or download language files in Settings."
            })
        }){Text("Translate")}
    },dismissButton={TextButton(onClick=close){Text("Close")}})
}

@Composable
internal fun TranslationFiles(settings:AppSettings){
    val context = LocalContext.current
    var never by remember { mutableStateOf(settings.values("neverLanguages")) }
    var updating by remember { mutableStateOf(false) }
    var policyNote by remember { mutableStateOf("") }
    var pairs by remember{mutableStateOf(settings.values("translationPairs"))}
    fun changeLanguage(code: String, disable: Boolean) {
        updating = true
        policyNote = ""
        Models.setLanguageSettings(code, if (disable) Models.NEVER else Models.OFFER).accept({
            never = if (disable) (never + code).distinct() else never - code
            settings.save("neverLanguages", never)
            if (disable) {
                pairs = pairs.filterNot { it.substringBefore('|').substringBefore('-') == code }
                settings.save("translationPairs", pairs)
            }
            updating = false
        }, {
            updating = false
            policyNote = "Could not update this language."
        })
    }
    var sources by remember{mutableStateOf(emptyList<String>())}
    var targets by remember{mutableStateOf(emptyList<String>())}
    var from by remember{mutableStateOf("")}
    var to by remember{mutableStateOf(settings.choice("translateTo",Locale.getDefault().language))}
    LaunchedEffect(Unit){
        Models.listSupportedLanguages().accept({support->
            sources=support?.fromLanguages.orEmpty().map{it.code}.distinct().sortedBy(::languageName)
            targets=support?.toLanguages.orEmpty().map{it.code}.distinct().sortedBy(::languageName)
        },{})
    }
    Text("Automatic translation",Modifier.padding(16.dp),style=MaterialTheme.typography.titleMedium)
    Text("For regular HTTPS pages with downloaded language files. Site exceptions take priority.",Modifier.padding(horizontal=16.dp))
    LanguageButton("From",from,sources){from=it}
    LanguageButton("To",to,targets){to=it}
    val language = from.substringBefore('-')
    TextButton(enabled=!updating && language !in never && from in sources && to in targets && from!=to,onClick={
        pairs=(listOf("$from|$to")+pairs.filterNot{it.startsWith("$from|")}).take(100)
        settings.save("translationPairs",pairs)
    }){Text("Always translate this language")}
    pairs.forEach{pair->
        TextButton(onClick={pairs=pairs-pair;settings.save("translationPairs",pairs)}){
            Text("Remove · "+languageName(pair.substringBefore('|'))+" → "+languageName(pair.substringAfter('|')))
        }
    }
    Text("Never translate these languages", Modifier.padding(16.dp), style=MaterialTheme.typography.titleMedium)
    TextButton(enabled=!updating && from in sources && language !in never, onClick = {
        changeLanguage(language, true)
    }) { Text("Never offer or automatically translate · " + languageName(language)) }
    never.forEach { code ->
        TextButton(enabled=!updating, onClick={ changeLanguage(code, false) }) {
            Text("Remove · " + languageName(code))
        }
    }
    if(policyNote.isNotBlank())Text(policyNote,Modifier.padding(16.dp))
    var files by remember{mutableStateOf(emptyList<Models.LanguageModel>())}
    var exceptions by remember{mutableStateOf(emptyList<String>())}
    var message by remember{mutableStateOf("Loading language files…")}
    var busy by remember{mutableStateOf(false)}
    var refresh by remember{mutableIntStateOf(0)}
    LaunchedEffect(refresh){
        Models.getNeverTranslateSiteList().accept({exceptions=it.orEmpty()},{message="Could not read site exceptions."})
        Models.listModelDownloadStates().accept({
            files=it.orEmpty().filter{it.language!=null}.sortedBy{languageName(it.language!!.code)}
            message=if(files.isEmpty())"No language files available on this device." else ""
            busy=false
        },{message="Unable to load language files.";busy=false})
    }
    Text("Never translate these sites",Modifier.padding(16.dp))
    if(exceptions.isEmpty())Text("No exceptions",Modifier.padding(horizontal=16.dp))
    exceptions.forEach{origin->
        TextButton(onClick={
            Models.setNeverTranslateSpecifiedSite(false,origin).accept({refresh++},{message="Could not remove exception."})
        }){Text("Remove · $origin")}
    }
    Text("Download languages",Modifier.padding(16.dp),style=MaterialTheme.typography.titleMedium)
    if(message.isNotBlank())Text(message,Modifier.padding(16.dp))
    files.forEach{file->
        val code=file.language!!.code
        TextButton(enabled=!busy,onClick={
            if(!file.isDownloaded && !allowModelDownload(context,settings)) {
                message="Waiting for an unmetered connection. Reconnect and tap Download again."
                return@TextButton
            }
            val op=if(file.isDownloaded)Models.DELETE else Models.DOWNLOAD
            val request=Models.ModelManagementOptions.Builder().operationLevel(Models.LANGUAGE)
                .languageToManage(code).operation(op).build()
            busy=true
            message="Updating "+languageName(code)+"…"
            Models.manageLanguageModel(request).accept({refresh++},{busy=false;message="Could not update "+languageName(code)})
        }){Text(languageName(code)+" · "+(if(file.isDownloaded)"Delete" else "Download")+
            if(file.size>0)" · "+android.text.format.Formatter.formatShortFileSize(androidx.compose.ui.platform.LocalContext.current,file.size) else "")}
    }
}
