package app.echomusic.tv

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import app.echomusic.tv.ui.EchoColors
import app.echomusic.tv.ui.Root

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            androidx.compose.material3.MaterialTheme(
                colorScheme = androidx.compose.material3.darkColorScheme(
                    primary = EchoColors.Accent, background = EchoColors.Bg, surface = EchoColors.Surface,
                ),
            ) {
                androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(EchoColors.Bg)) { Root() }
            }
        }
    }

    // Teclas multimedia del mando: funcionan en cualquier pantalla.
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val p = (application as EchoApp).player
        return when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> { p.togglePlay(); true }
            KeyEvent.KEYCODE_MEDIA_PLAY -> { p.play(); true }
            KeyEvent.KEYCODE_MEDIA_PAUSE -> { p.pause(); true }
            KeyEvent.KEYCODE_MEDIA_NEXT -> { p.next(); true }
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> { p.previous(); true }
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { p.seekRelative(10_000); true }
            KeyEvent.KEYCODE_MEDIA_REWIND -> { p.seekRelative(-10_000); true }
            else -> super.onKeyDown(keyCode, event)
        }
    }
}
