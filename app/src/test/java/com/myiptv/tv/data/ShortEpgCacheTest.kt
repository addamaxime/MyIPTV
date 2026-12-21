package com.myiptv.tv.data

import com.myiptv.tv.data.remote.xtream.XtreamApi
import com.myiptv.tv.data.remote.xtream.XtreamException
import com.myiptv.tv.data.repository.ShortEpgCache
import com.myiptv.tv.domain.model.Credentials
import com.myiptv.tv.domain.model.EpgEntry
import com.myiptv.tv.domain.model.NowNext
import com.myiptv.tv.ui.components.programLine
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
class ShortEpgCacheTest {

    private var now = 1_000_000L
    private val cache = ShortEpgCache { now }
    private var calls = 0

    private fun program(start: Long, end: Long) = EpgEntry("Journal", null, start, end)
    private suspend fun get(key: String = "a", forList: Boolean = true, result: List<EpgEntry> = listOf(program(0, now + 3_600_000))) =
        cache.get(key, forList) { calls++; result }

    @Test
    fun `le guide est garde dix minutes`() = runTest {
        get(); get()
        assertEquals(1, calls)
        now += ShortEpgCache.CACHE_MS
        get()
        assertEquals(2, calls)
    }

    @Test
    fun `une chaine sans guide n'est pas redemandee`() = runTest {
        get(result = emptyList()); get(result = emptyList())
        get("passe", result = listOf(program(0, 10))); get("passe", result = listOf(program(0, 10)))
        assertEquals(2, calls)
    }

    @Test
    fun `des programmes tous termines sont redemandes`() = runTest {
        get(result = listOf(program(0, now + 1_000)))
        now += 2_000
        assertTrue(cache.known("a").isEmpty())
        get()
        assertEquals(2, calls)
    }

    @Test
    fun `une erreur est retentee apres une minute`() = runTest {
        assertTrue(cache.get("a", true) { throw IOException() }.isEmpty())
        get()
        assertEquals(0, calls)
        now += ShortEpgCache.ERROR_MS
        assertEquals(1, get().size)
    }

    @Test
    fun `les listes sont limitees mais pas le lecteur`() = runTest {
        var running = 0
        var max = 0
        val gate = CompletableDeferred<Unit>()
        val jobs = List(10) { i ->
            launch { cache.get("c$i", true) { running++; max = maxOf(max, running); gate.await(); running--; emptyList() } }
        }
        runCurrent()
        assertEquals(ShortEpgCache.MAX_PARALLEL, max)
        assertEquals(1, get("lecteur", forList = false).size)
        gate.complete(Unit)
        advanceUntilIdle()
        assertTrue(jobs.all { it.isCompleted })
        assertEquals(ShortEpgCache.MAX_PARALLEL, max)
    }

    @Test
    fun `une ligne qui disparait libere sa place sans rien retenir`() = runTest {
        val jobs = List(3) { launch { cache.get("x$it", true) { awaitCancellation() } } }
        runCurrent()
        jobs.forEach { it.cancel() }
        runCurrent()
        assertTrue(cache.known("x0").isEmpty())
        assertEquals(1, get().size)
    }

    @Test
    fun `une erreur garde le programme en cours`() = runTest {
        get()
        now += ShortEpgCache.CACHE_MS
        assertEquals(1, cache.get("a", true) { throw IOException() }.size)
        assertEquals(1, cache.known("a").size)
    }

    @Test
    fun `le lecteur redemande un guide vide ou en erreur`() = runTest {
        get("vide", result = emptyList())
        assertEquals(1, get("vide", forList = false).size)
        cache.get("erreur", true) { throw IOException() }
        assertEquals(1, get("erreur", forList = false).size)
        // Et la liste profite de sa réponse.
        val before = calls
        assertEquals(1, get("erreur").size)
        assertEquals(before, calls)
    }

    @Test
    fun `une reponse bloquee apres ses en-tetes est abandonnee`() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""{"epg_listings":[]}""").setBodyDelay(5, TimeUnit.SECONDS))
        server.start()
        val credentials = Credentials.Xtream(server.url("/").toString().trimEnd('/'), "u", "p")
        val startedAt = System.nanoTime()
        val result = runCatching { runBlocking { XtreamApi(OkHttpClient()).shortEpg(credentials, "1", callTimeoutMs = 300) } }
        val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000
        assertTrue("erreur attendue : $result", result.exceptionOrNull() is XtreamException)
        assertTrue("durée : $elapsedMs ms", elapsedMs < 3_000)
        runCatching { server.shutdown() }
    }

    @Test
    fun `une meme chaine attendue deux fois n'est demandee qu'une fois`() = runTest {
        val gate = CompletableDeferred<Unit>()
        repeat(3) { launch { cache.get("b$it", true) { gate.await(); emptyList() } } }
        runCurrent()
        repeat(2) { launch { get("fav") } }
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, calls)
    }

    @Test
    fun `texte du programme`() {
        val current = programLine(NowNext(program(0, 1_000), null), 250)
        assertEquals("Journal", current?.title)
        assertEquals(0.25f, current?.fraction)
        assertTrue(current?.until.orEmpty().startsWith("jusqu'à "))
        val next = programLine(NowNext(null, program(5_000, 6_000)), 250)
        assertTrue(next?.title.orEmpty().startsWith("Ensuite "))
        assertNull(next?.fraction)
        assertNull(programLine(null, 0))
        assertNull(programLine(NowNext(null, null), 0))
    }
}
