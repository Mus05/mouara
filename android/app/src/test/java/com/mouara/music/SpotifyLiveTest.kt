package com.mouara.music

import com.mouara.music.sync.SpotifyAccount
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Checks Mouara's Spotify client end to end with an anonymous web-player session: TOTP token, client token and a
 * pathfinder playlist query with the current app version and hash. A failure means Spotify changed something.
 */
class SpotifyLiveTest {
    @Test
    fun publicPlaylistReadable() = runBlocking {
        val n = SpotifyAccount.probePlaylist("spotify:playlist:37i9dQZF1DXcBWIGoYBM5M")
        println("SPOTIFY playlist tracks read: $n")
        assertTrue("no tracks read", n > 0)
    }
}
