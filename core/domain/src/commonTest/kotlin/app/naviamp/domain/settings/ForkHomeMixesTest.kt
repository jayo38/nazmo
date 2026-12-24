package app.naviamp.domain.settings

import app.naviamp.domain.Playlist
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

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

    private fun seenBy(user: String, lists: List<Playlist>) =
        ForkHomeMixes.visibleFor(lists, user, { it.name }, { it.owner }, { it.trackCount })
            .map { (playlist, name) -> playlist.id to name }

    private val shared = listOf(
        Playlist("ana", "Discover Weekly", 30, owner = "ana"),
        Playlist("luis", "Luis - Discover Weekly", 30, owner = "luis", public = true),
        Playlist("ajena", "Library Blend", 20, owner = "luis", public = true),
        Playlist("mia", "Mi lista", 3, owner = "ana"),
        Playlist("otra", "Lista de Luis", 3, owner = "luis", public = true),
    )

    @Test
    fun eachUserSeesOnlyTheirOwnWithoutTheirNameInFront() {
        assertEquals(listOf("ana" to "Discover Weekly", "mia" to "Mi lista"), seenBy("ana", shared))
        assertEquals(
            listOf("luis" to "Discover Weekly", "ajena" to "Library Blend", "otra" to "Lista de Luis"),
            seenBy("Luis", shared),
        )
    }

    @Test
    fun thePrefixedOneWinsAndOthersNeverShowEvenToAnAdminWhoOwnsThem() {
        val lists = listOf(
            Playlist("exacta", "Listening History", 5, owner = "admin"),
            Playlist("prefijo", "ADMIN - listening history", 5, owner = "admin"),
            Playlist("ajena", "eva - Listening History", 5, owner = "admin"),
        )

        assertEquals(listOf("prefijo" to "Listening History"), seenBy("admin", lists))
    }

    @Test
    fun weeklyOnesCanBeSavedAndRemovedFromTheLibrary() {
        ForkCloud.setKept("semanal-prueba", true, 1L)
        assertTrue(ForkCloud.isKept("semanal-prueba"))
        assertTrue(ForkCloud.encode().contains("|k:semanal-prueba=1,1"))

        ForkCloud.setKept("semanal-prueba", false, 2L)
        assertFalse(ForkCloud.isKept("semanal-prueba"))
        assertTrue(ForkCloud.encode().contains("|k:semanal-prueba=2,0"))
    }

    @Test
    fun prefixedOnesAreAlsoReadOnlyAndNeverDeleted() {
        val prefixed = Playlist("d", "ana - Discover Weekly", 30)

        assertFalse(ForkHomeMixes.protect(prefixed).canManage)
        assertEquals(listOf("radio"), ForkHomeMixes.deletable(listOf("d", "radio"), listOf(prefixed)))
    }
}
