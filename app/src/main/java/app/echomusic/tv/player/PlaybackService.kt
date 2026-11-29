package app.echomusic.tv.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import app.echomusic.tv.data.Streams
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow

/** Estado compartido entre el servicio y la UI (mismo proceso). */
object AudioBus {
    val sessionId = MutableStateFlow(0)
}

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        // Los MediaItem de YouTube usan echo://yt/<videoId>; se resuelven a una URL real al cargar.
        val resolver = ResolvingDataSource.Resolver { spec: DataSpec ->
            if (spec.uri.scheme == "echo") {
                val id = spec.uri.lastPathSegment ?: throw java.io.IOException("videoId vacío")
                spec.withUri(Uri.parse(Streams.audioUrl(id)))
            } else spec
        }
        val dsFactory = ResolvingDataSource.Factory(DefaultDataSource.Factory(this), resolver)

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dsFactory))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                AudioBus.sessionId.value = audioSessionId
                EqualizerManager.attach(audioSessionId)
            }
        })
        if (player.audioSessionId != C.AUDIO_SESSION_ID_UNSET) {
            AudioBus.sessionId.value = player.audioSessionId
            EqualizerManager.attach(player.audioSessionId)
        }

        session = MediaSession.Builder(this, player)
            .setCallback(object : MediaSession.Callback {
                override fun onAddMediaItems(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    mediaItems: MutableList<MediaItem>,
                ): ListenableFuture<MutableList<MediaItem>> {
                    val resolved = mediaItems.map { item ->
                        val uri = item.localConfiguration?.uri
                            ?: item.requestMetadata.mediaUri
                            ?: item.mediaMetadata.extras?.getString("uri")?.let(Uri::parse)
                            ?: Uri.parse("echo://yt/${item.mediaId}")
                        item.buildUpon().setUri(uri).build()
                    }.toMutableList()
                    return Futures.immediateFuture(resolved)
                }
            })
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: android.content.Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        EqualizerManager.release()
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }
}
