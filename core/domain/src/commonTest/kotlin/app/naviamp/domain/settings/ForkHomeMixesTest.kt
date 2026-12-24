package app.naviamp.domain.settings

import app.naviamp.domain.Playlist
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class ForkHomeMixesTest {
    @Test
    fun picksTheFourInTheirOrderAndSkipsEmptyOrMissingOnes() {
        val picked = ForkHomeMixes.pick(
            listOf(
                Playlist("h", "Listening History", 3),
                Playlist("x", "Otra", 9),
                Playlist("e", "Discover Weekly", 0),
                Playlist("b", "Library Blend", 5),
                Playlist("r", "Recomendado para ti", 2),
                Playlist("n", "discover weekly", 4),
            ),
        )

        assertEquals(listOf("r", "b", "h"), picked.map { it.id })
    }

    @Test
    fun theyAreReadOnlyButCanStillBeAddedToAnotherList() {
        val playlist = ForkHomeMixes.protect(Playlist("d", "Discover Weekly", 30, isSmart = true))

        assertFalse(playlist.canEdit)
        assertFalse(playlist.canManage)
        assertFalse(playlist.isSmart)
        val other = Playlist("o", "Mi lista", 1)
        assertEquals(other, ForkHomeMixes.protect(other))
    }

    @Test
    fun oldRadioCleanupNeverDeletesThem() {
        val playlists = listOf(Playlist("d", "Discover Weekly", 30), Playlist("radio", "Radio X", 10))

        assertEquals(listOf("radio", "gone"), ForkHomeMixes.deletable(listOf("d", "radio", "gone"), playlists))
    }
}
