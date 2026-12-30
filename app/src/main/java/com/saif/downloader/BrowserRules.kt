package com.saif.downloader

internal fun validDnsException(host:String):Boolean =
    host.isNotEmpty() && host.all{it in "abcdefghijklmnopqrstuvwxyz0123456789.-"} &&
        runCatching{java.net.URI("https://$host").host==host}.getOrDefault(false)

internal fun keepRestoredTab(index:Int,days:Int,now:Long,lastUse:Long):Boolean =
    index==0 || days==0 || now-lastUse<days*86400000L

internal fun shouldDismiss(dx:Float,width:Int)=width>0 && kotlin.math.abs(dx)>width*.35f

internal fun shouldOpenHome(mode:String,now:Long,lastBackground:Long):Boolean =
    mode=="Homepage" || (mode=="After four hours" && now>=lastBackground && now-lastBackground>=4*60*60*1000L)

// Fenix ToolbarGestureHandler uses platform touch slop and a dominant axis.
// Lock that axis once so a diagonal release cannot also trigger another action.
internal enum class ToolbarAxis { Horizontal, Vertical }

internal fun toolbarAxis(dx: Float, dy: Float, slop: Float): ToolbarAxis? {
    val x = kotlin.math.abs(dx)
    val y = kotlin.math.abs(dy)
    return when {
        x > slop && x > 1.2f * y -> ToolbarAxis.Horizontal
        y > slop && y > 1.2f * x -> ToolbarAxis.Vertical
        else -> null
    }
}
