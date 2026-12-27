package tw.retroplayer

import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this).build().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true // 交由 ExoPlayer 管理音訊焦點
            )
            setHandleAudioBecomingNoisy(true) // 拔除耳機／藍牙中斷時暫停
        }
        mediaSession = MediaSession.Builder(this, player).build()
        sendBroadcast(
            Intent(ACTION_AUDIO_SESSION).setPackage(packageName)
                .putExtra(EXTRA_AUDIO_SESSION_ID, player.audioSessionId)
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onDestroy() {
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_AUDIO_SESSION = "tw.retroplayer.AUDIO_SESSION"
        const val EXTRA_AUDIO_SESSION_ID = "audio_session_id"
    }
}
