package com.aztlan.antigravity.ui.pilot

import android.graphics.Bitmap
import android.net.Uri
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.rtsp.RtspMediaSource
import com.aztlan.antigravity.data.vision.VisionFrameSource

/**
 * Live RTSP feed (pinned to the drone Wi-Fi when [network] is given).
 *  from a CooingDV / KY UFO drone (rtsp://192.168.1.1:7070/webcam).
 * Uses UDP transport and a small live offset for low latency. [reloadKey] restarts the
 * player (bump it after a camera switch; the drone restarts its RTSP server).
 *
 * Fleet 0.1.16: the video is drawn into OUR OWN TextureView (not a PlayerView surface), and
 * that view is registered as [VisionFrameSource.kyGrab]. That is what lets the app take a
 * photo, record a video and let the AI look from OUR side on the KY lane, exactly like the
 * Tello and Wi-Fi UAV lanes, no matter what the drone does. The view must be on screen.
 */
@OptIn(UnstableApi::class)
@Composable
fun KyUfoVideo(
    url: String,
    reloadKey: Int,
    network: android.net.Network?,
    tcp: Boolean,
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val tv = remember { TextureView(context) }
    val player = remember(reloadKey) {
        ExoPlayer.Builder(context).build().apply {
            // Pin RTSP to the drone Wi-Fi so it never follows the cellular lane. TCP-interleaved mode
            // routes the whole stream through the pinned socket factory; UDP mode cannot be pinned
            // by the player, so it relies on the system default route.
            val factory = RtspMediaSource.Factory()
                .setForceUseRtpTcp(tcp)
                .setTimeoutMs(8000)
            if (network != null) factory.setSocketFactory(network.socketFactory)
            val source = factory.createMediaSource(MediaItem.fromUri(Uri.parse(url)))
            setMediaSource(source)
            setVideoTextureView(tv)
            playWhenReady = true
            prepare()
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    // The drone's RTSP server takes one viewer: whichever screen is not in front lets go of the
    // stream and takes it back when it returns (dashboard <-> pilot seat).
    DisposableEffect(player) {
        val owner = context as? androidx.lifecycle.LifecycleOwner
        val obs = androidx.lifecycle.LifecycleEventObserver { _, ev ->
            if (ev == androidx.lifecycle.Lifecycle.Event.ON_STOP) player.stop()
            else if (ev == androidx.lifecycle.Lifecycle.Event.ON_START && player.playbackState == androidx.media3.common.Player.STATE_IDLE) {
                player.prepare(); player.playWhenReady = true
            }
        }
        owner?.lifecycle?.addObserver(obs)
        onDispose { owner?.lifecycle?.removeObserver(obs) }
    }
    DisposableEffect(tv) {
        val grab: () -> Bitmap? = { if (tv.isAvailable) tv.bitmap else null }
        VisionFrameSource.kyGrab = grab
        onDispose { if (VisionFrameSource.kyGrab === grab) VisionFrameSource.kyGrab = null }
    }
    AndroidView(modifier = modifier, factory = { tv })
}
