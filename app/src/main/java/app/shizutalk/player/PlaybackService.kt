package app.shizutalk.player

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import app.shizutalk.R
import app.shizutalk.work.Notifications
import com.google.common.collect.ImmutableList

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    private val access = object : MediaSession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
            if (allows(controller.packageName, packageName, controller.isTrusted)) super.onConnect(session, controller)
            else MediaSession.ConnectionResult.reject()
    }

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            session?.setSessionActivity(Notifications.openApp(this@PlaybackService, mediaItem?.mediaId))
        }
    }

    override fun onCreate() {
        super.onCreate()
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelName(R.string.playback_channel)
                .build()
                .apply { setSmallIcon(R.drawable.ic_stat_shizutalk) },
        )
        val player = Playback.player(this)
        val back = CommandButton.Builder(CommandButton.ICON_SKIP_BACK_10)
            .setPlayerCommand(Player.COMMAND_SEEK_BACK)
            .setDisplayName(getString(R.string.player_back))
            .setSlots(CommandButton.SLOT_BACK)
            .build()
        val forward = CommandButton.Builder(CommandButton.ICON_SKIP_FORWARD_10)
            .setPlayerCommand(Player.COMMAND_SEEK_FORWARD)
            .setDisplayName(getString(R.string.player_forward))
            .setSlots(CommandButton.SLOT_FORWARD)
            .build()
        session = MediaSession.Builder(this, player)
            .setCallback(access)
            .setSessionActivity(Notifications.openApp(this, player.currentMediaItem?.mediaId))
            .setMediaButtonPreferences(ImmutableList.of(back, forward))
            .build()
            .also { addSession(it) }
        player.addListener(listener)
    }

    companion object {
        private val CAR = setOf("com.google.android.projection.gearhead", "com.google.android.gms")

        fun allows(controller: String, own: String, trusted: Boolean): Boolean = controller == own || trusted || controller in CAR
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        session?.let {
            it.player.removeListener(listener)
            it.release()
        }
        session = null
        super.onDestroy()
    }
}
