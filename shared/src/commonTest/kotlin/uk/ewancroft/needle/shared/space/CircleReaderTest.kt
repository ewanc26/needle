package uk.ewancroft.needle.shared.space

import io.ktor.http.HttpMethod
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import uk.ewancroft.needle.shared.ALICE
import uk.ewancroft.needle.shared.BOB
import uk.ewancroft.needle.shared.CELTIC
import uk.ewancroft.needle.shared.POST_URI

class CircleReaderTest {
    private val network = FakeNetwork()
    private suspend fun read() = CircleReader(network.client).read(HANDLE)

    @Test
    fun readsAPublicCircleAcrossPagesAndWriters() = runTest {
        val snapshot = read()
        assertEquals("Test circle", snapshot.info.name)
        assertEquals("open", snapshot.info.joinPolicy)
        assertEquals(listOf(POST_URI), snapshot.forum.posts.map { it.uri })
        assertEquals(BOB, snapshot.forum.votes.single().voterDid)
        assertTrue(snapshot.unreadableWriters.isEmpty())
        assertFalse(snapshot.truncated)
        assertTrue(network.requests.none { it.url.parameters["repo"] == "did:plc:gone" })
    }

    @Test
    fun namesAnAuthorOnlyWhenTheHandleLeadsBack() = runTest {
        assertEquals(mapOf(ALICE to "alice.example.org"), read().handles)
        network.impostors = setOf("alice.example.org")
        assertTrue(read().handles.isEmpty())
    }

    @Test
    fun namesTheCircleWhenItIsAnAuthor() = runTest {
        network.circlePosts = true
        assertEquals(HANDLE, read().handles[CELTIC])
    }

    @Test
    fun acceptsAHandleTypedWithAnAtSign() = runTest {
        assertEquals("Test circle", CircleReader(network.client).read(" @$HANDLE ").info.name)
    }

    @Test
    fun onlyAsksForACredentialAndNeverForNotifications() = runTest {
        read()
        val posts = network.requests.filter { it.method != HttpMethod.Get }
        assertTrue(posts.all { it.url.encodedPath.endsWith("com.atproto.space.authorizeSpaceSync") })
        assertEquals(2, posts.size)
        assertTrue(network.bodies.none { "notify" in it || "delegationToken" in it })
    }

    @Test
    fun signsEachReadForTheRepoItAsksFor() = runTest {
        read()
        val records = network.requests.filter { it.url.encodedPath.endsWith("listRecords") }
        for (request in records) {
            assertEquals(request.url.parameters["repo"], request.headers["atproto-space-audience"])
            assertTrue(request.headers["authorization"]!!.startsWith("Atproto-Space-Credential "))
            assertTrue(request.headers["signature"]!!.startsWith("sig=:"))
        }
    }

    @Test
    fun getsANewCredentialWhenOneIsRefused() = runTest {
        network.refuseFirstCredential = true
        assertEquals(1, read().forum.posts.size)
    }

    @Test
    fun reportsAWriterItCouldNotRead() = runTest {
        network.brokenWriters = setOf(ALICE)
        val snapshot = read()
        assertEquals(listOf(ALICE), snapshot.unreadableWriters)
        assertTrue(snapshot.forum.posts.isEmpty())
    }

    @Test
    fun showsNothingIfTheCirclesOwnRecordsFail() = runTest {
        network.brokenWriters = setOf(CELTIC)
        assertFailsWith<SpaceReadException> { read() }
    }

    @Test
    fun countsAListedWritersMissingRepoAsUnreadable() = runTest {
        network.missingRepos = setOf(ALICE)
        assertEquals(listOf(ALICE), read().unreadableWriters)
    }

    @Test
    fun showsNothingIfAListedCircleRepoIsMissing() = runTest {
        network.circleIsWriter = true
        assertFailsWith<SpaceReadException> { read() }
    }

    @Test
    fun passesOnWhyAClosedCircleRefused() = runTest {
        network.closed = true
        assertEquals("DelegationTokenRequired", assertFailsWith<SpaceReadException> { read() }.code)
    }

    @Test
    fun refusesAHandleTheDidDoesNotClaim() = runTest {
        network.handleInDocument = "someone-else.example.com"
        assertFailsWith<SpaceReadException> { read() }
    }

    @Test
    fun doesNotFollowARedirectWithACredential() = runTest {
        network.redirectWriters = true
        assertEquals(302, assertFailsWith<SpaceReadException> { read() }.status)
        assertTrue(network.requests.none { it.url.host == "evil.example.com" })
    }
}
