package com.bookos.player.discord

import android.app.Activity

/** The normal APK carries no SDK, native code, or Discord callback intent. */
@Suppress("UNUSED_PARAMETER")
internal object DiscordSdkPlatform {
    const val application = ""
    var callback: ((Int, String) -> Unit)? = null
    const val available = false
    fun prepare(activity: Activity) = Unit
    fun create(id: Long) = 0L
    fun pump(handle: Long) = Unit
    fun login(handle: Long) = Unit
    fun restore(handle: Long, refresh: ByteArray) = Unit
    fun revoke(handle: Long, refresh: ByteArray?) = Unit
    fun activity(handle: Long, title: ByteArray, artist: ByteArray, album: ByteArray,
                 cover: ByteArray, start: Long, end: Long) = Unit
    fun clear(handle: Long) = Unit
    fun destroy(handle: Long) = Unit
}
