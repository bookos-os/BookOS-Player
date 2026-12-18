package com.bookos.player.discord

import android.app.Activity
import androidx.annotation.Keep
import com.bookos.player.BuildConfig
import com.discord.socialsdk.DiscordSocialSdkInit

@Keep
internal object DiscordSdkPlatform {
    val application = BuildConfig.BOOKOS_DISCORD_APPLICATION
    var callback: ((Int, String) -> Unit)? = null
    val available: Boolean by lazy { runCatching { System.loadLibrary("bookos_discord_android") }.isSuccess }
    fun prepare(activity: Activity) {
        if (available) DiscordSocialSdkInit.setEngineActivity(activity)
    }
    @JvmStatic fun eventFromNative(kind: Int, text: String) { callback?.invoke(kind, text) }
    @JvmStatic external fun create(id: Long): Long
    @JvmStatic external fun pump(handle: Long)
    @JvmStatic external fun login(handle: Long)
    @JvmStatic external fun restore(handle: Long, refresh: ByteArray)
    @JvmStatic external fun revoke(handle: Long, refresh: ByteArray?)
    @JvmStatic external fun activity(handle: Long, title: ByteArray, artist: ByteArray, album: ByteArray,
                                     cover: ByteArray, start: Long, end: Long)
    @JvmStatic external fun clear(handle: Long)
    @JvmStatic external fun destroy(handle: Long)
}
