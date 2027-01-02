package com.saif.downloader

import androidx.compose.runtime.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.time.LocalDateTime
import kotlin.math.*

private val classics=listOf("Eclipse","Amber","Lagoon","Summit","Dusk","Bloom","Tide","Blush","Sky","Lilac","Plain")
internal val scenes = dayArt + nightArt + classics
internal class SceneState(private val settings: AppSettings, val dark: Boolean, val wide: Boolean) {
    private val legacy = savedWallpaper(settings.choice("wallpaper", ADAPTIVE_WALL))
    var day by mutableStateOf(savedWallpaper(settings.choice("dayWallpaper", legacy)))
        private set
    var night by mutableStateOf(savedWallpaper(settings.choice("nightWallpaper", legacy)))
        private set
    var date by mutableLongStateOf(wallpaperDay(LocalDateTime.now()))
    val choice get() = if (dark) night else day
    val name get() = resolveWallpaper(choice, dark, wide, date)

    fun select(value: String, forNight: Boolean = dark) {
        if (forNight) night = value else day = value
        settings.choose(if (forNight) "nightWallpaper" else "dayWallpaper", value)
    }

    var live by mutableStateOf(settings.flag("liveWall",true))
    // Do not synchronously copy video frames while the menu is moving.
    var pauseWallpaperSampling=false
    var phase by mutableFloatStateOf(0f)
    var frostUsers by mutableIntStateOf(0)
    var bounds by mutableStateOf(androidx.compose.ui.unit.IntSize.Zero)
    var origin by mutableStateOf(Offset.Zero)
}
internal val LocalScene=staticCompositionLocalOf<SceneState>{error("Missing wallpaper")}
internal val LocalPlane=compositionLocalOf<androidx.compose.ui.graphics.layer.GraphicsLayer?>{null}

@Composable internal fun Scene(settings:AppSettings,dark:Boolean,saving:Boolean,active:Boolean,content:@Composable BoxScope.()->Unit){
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    val state = remember(settings, dark, wide) { SceneState(settings, dark, wide) }
    var resumed by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        resumed = true
        onPauseOrDispose { resumed = false }
    }
    LaunchedEffect(state, active, resumed) {
        if (active && resumed) while (true) {
            val now = LocalDateTime.now()
            state.date = wallpaperDay(now)
            delay(60_000L - now.second * 1000L - now.nano / 1_000_000L)
        }
    }
    val frosted = state.frostUsers > 0 && LocalGlass.current
    val effect = if (frosted) frostEffect() else null
    val show = active || frosted
    val layer=rememberGraphicsLayer()
    val name=state.name
    val crystal = name == CRYSTAL_DAY || name == CRYSTAL_NIGHT
    val animated = crystal || name in dayArt || name in nightArt || name in classics.take(7)
    val move = active && resumed && state.live && !saving && animated && LocalMotion.current.enabled
    LaunchedEffect(state, move) {
        if (move) while (true) {
            delay(50)
            if (!state.pauseWallpaperSampling) state.phase = (state.phase + .009f) % 6.2831855f
        }
    }
    CompositionLocalProvider(LocalScene provides state,LocalPlane provides if(show&&name!="Plain")layer else null){
        Box(Modifier.fillMaxSize()){
        val play=state.live&&!saving&&LocalMotion.current.enabled
        val picture = if (crystal && show) crystalFrame(name, false) else wallpaperFrame(name,play,show)
        Box(Modifier.fillMaxSize().onGloballyPositioned{state.origin=it.positionOnScreen();state.bounds=it.size}.drawWithContent{
            if(show&&name!="Plain"){
                val t=state.phase
                val bitmap=picture.value
                layer.renderEffect = effect
                layer.record{
                    if(bitmap==null)paintScene(if(name in scenes)name else resolveWallpaper(ADAPTIVE_WALL, dark, wide, state.date),t,dark)
                    else if (crystal) drawCrystal(bitmap, t) else wallFrame(bitmap,dark)
                    if (frosted && dark) drawRect(Color(0x24020a18))
                }
                if(!frosted&&bitmap!=null&&play&&isMovie(name))wallShade(dark)
                else drawLayer(layer)
            }
            drawContent()
        }){ CompositionLocalProvider(LocalWallpaperFrame provides picture){ content() } }
        }
    }
}

internal fun DrawScope.paintScene(name:String,t:Float,dark:Boolean){
    val w=size.width;val h=size.height
    if(w<=0||h<=0)return
    if (name in dayArt || name in nightArt) return liveArt(name, t)
    val a=sin(t);val b=cos(t)
    val palette=when(name){
        "Amber"->listOf(0xff181229,0xffd25143,0xffffbf65)
        "Lagoon"->listOf(0xff042243,0xff04b6ac,0xff87ef9a)
        "Summit"->listOf(0xff092556,0xff3f87b9,0xffffbd91)
        "Dusk"->listOf(0xff241443,0xff994479,0xffff955f)
        "Bloom","Blush"->listOf(0xff461337,0xffc1417e,0xffffbcae)
        "Tide","Sky"->listOf(0xff082746,0xff388bc7,0xff91f2fb)
        "Lilac"->listOf(0xff362455,0xff8155b8,0xffddbdfe)
        "Plain"->listOf(0xff424253,0xff626272,0xff9999aa)
        else->listOf(0xff090e36,0xff4d57e7,0xffff7e99)
    }.map{Color(it)}
    drawRect(Brush.verticalGradient(palette))
    fun orb(x:Float,y:Float,r:Float,c:Color){
        val p=Offset(x*w,y*h)
        drawCircle(Brush.radialGradient(listOf(Color.Transparent,palette[0].copy(alpha=.67f),c.copy(alpha=.92f)),p,r),r,p)
        drawCircle(Brush.linearGradient(listOf(Color.White,Color.Transparent,c),p-Offset(r,r),p+Offset(r,r)),r,p,style=Stroke(w*.004f))
    }
    when(name){
        "Summit","Dusk"->{
            val sun=Offset(w*(.72f+.05f*a),h*.28f)
            drawCircle(Brush.radialGradient(listOf(Color.White,palette[2],Color.Transparent),sun,w*.38f),w*.38f,sun)
            for(i in 0..4){
                val ridge=Path().apply{
                    moveTo(0f,h)
                    for(j in 0..96){
                        val x=j/96f
                        val peak=abs(x-(.35f+.11f*i+.025f*a))
                        lineTo(x*w,h*(.23f+i*.135f+peak*.42f+.026f*sin(x*31+i)+.009f*sin(x*99+i)+.005f*cos(x*181)))
                    }
                    lineTo(w,h);close()
                }
                drawPath(ridge,Brush.verticalGradient(listOf(lerp(palette[2],palette[0],i*.2f),palette[0]),h*(.22f+i*.13f),h*(.51f+i*.14f)))
            }
        }
        "Bloom"->{
            for(i in 0..35){
                rotate(i*137.51f+a*6f){
                    val r=w*(.68f-i*.015f)
                    drawOval(Brush.verticalGradient(listOf(palette[2],palette[1],palette[0]),center.y-r,center.y),
                        Offset(center.x-r*.31f,center.y-r),Size(r*.62f,r*1.13f))
                }
            }
        }
        "Tide"->for(i in 0..6){
            val y=h*(.16f+i*.13f)
            val path=Path().apply{moveTo(0f,y);cubicTo(w*.4f,y+h*.24f*sin(t+i),w*.6f,y-h*.25f,w,y+h*.08f);lineTo(w,h);lineTo(0f,h);close()}
            drawPath(path,Brush.verticalGradient(listOf(palette[2],palette[1],palette[0]),y-h*.1f,y+h*.23f))
        }
        "Eclipse","Amber","Lagoon"->{
            orb(.44f+.13f*a,.38f+.07f*b,w*.51f,palette[2])
            orb(.6f-.14f*b,.78f+.06f*a,w*.63f,palette[1])
        }
    }
    wallShade(dark)
}

@Composable internal fun WallpaperPicker(settings:AppSettings){
    val state=LocalScene.current
    val dark = state.dark
    Row(Modifier.fillMaxWidth().glassRow().padding(12.dp),verticalAlignment=Alignment.CenterVertically){
        Text(uiLabel("Live wallpapers"),Modifier.weight(1f))
        Switch(state.live,{state.live=it;settings.setFlag("liveWall",it)})
    }
    Text(uiLabel("Tap a preview to set its theme. The options below change only the current theme."),
        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
    CrystalPreviews(state)
    val mode = if (dark) "Night" else "Day"
    Text(uiLabel("$mode wallpaper"), style = MaterialTheme.typography.titleMedium)
    listOf(ADAPTIVE_WALL, DAILY_WALL).forEach { option ->
        val label = if (option == DAILY_WALL) "Daily at 7 AM" else "Adaptive"
        val current = resolveWallpaper(option, dark, state.wide, state.date)
        Row(Modifier.fillMaxWidth().clickable { state.select(option) }.padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            RadioButton(state.choice == option, null)
            Text(uiLabel(label)+" · "+current, Modifier.padding(start = 10.dp))
        }
    }
    WallpaperGrid(if (dark) nightArt else dayArt, state)
    MediaChoices(settings)
    var expanded by remember { mutableStateOf(false) }
    TextButton(onClick = { expanded = !expanded }) {
        Text(uiLabel(if (expanded) "Hide classic wallpapers" else "Classic wallpapers"))
    }
    if (expanded) WallpaperGrid(classics, state)
}

@Composable private fun WallpaperGrid(options: List<String>, state: SceneState) {
    val dark = state.dark
    options.chunked(3).forEach{names->
        Row(Modifier.fillMaxWidth().padding(6.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            names.forEach{name->
                val shape=RoundedCornerShape(18.dp)
                Box(Modifier.weight(1f).aspectRatio(.66f).clip(shape).drawBehind{paintScene(name,0f,dark)}
                    .border(if(name==state.name)3.dp else 0.dp,if(name==state.name)MaterialTheme.colorScheme.primary else Color.Transparent,shape)
                    .clickable{state.select(name)},contentAlignment=Alignment.BottomCenter){
                    Text(name,Modifier.fillMaxWidth().background(Color.Black.copy(alpha=.55f)).padding(8.dp),color=Color.White,style=MaterialTheme.typography.labelMedium)
                }
            }
            repeat(3-names.size){Spacer(Modifier.weight(1f))}
        }
    }
}
