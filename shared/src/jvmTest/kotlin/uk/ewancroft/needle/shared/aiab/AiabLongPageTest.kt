package uk.ewancroft.needle.shared.aiab

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import uk.ewancroft.needle.shared.Nsid
import uk.ewancroft.needle.shared.write.ForumWriter

private const val POSTS = 75
/** 40,000 code points of three bytes each. */
private val LONG_TEXT = "\u91dd".repeat(40_000)

/**
 * More long posts than fit in one page the reader will accept.
 * Skipped unless a sandbox is configured. It deletes what it writes.
 */
class AiabLongPageTest {
    @Test
    fun readsAMembersLongPosts() = readsLongPostsBy { it.near }

    @Test
    fun opensACircleWhoseOwnPostsAreLong() = readsLongPostsBy { it.circle }

    private fun readsLongPostsBy(author: (TestCircle) -> SandboxWriter) {
        val sandbox = AiabSandbox.fromEnvironment()
        assumeTrue("set ${AiabSandbox.STATE} to run against a sandbox", sandbox != null)
        val circle = TestCircle(sandbox!!).apply { seed() }
        val writer = ForumWriter(circle.circle.did, author(circle))
        val reader = sandbox.reader()
        fun read() = runBlocking { reader.read(circle.circle.account.handle) }
        assertTrue(POSTS * LONG_TEXT.encodeToByteArray().size > 8 * 1024 * 1024)
        try {
            runBlocking {
                val written = mutableListOf<String>()
                val cleanUpFailures = mutableListOf<Throwable>()
                var failed: Throwable? = null
                try {
                    repeat(POSTS) {
                        val key = writer.newRecordKey()
                        written += circle.uri(author(circle), Nsid.POST, key)
                        writer.createPost("Long", LONG_TEXT, key = key)
                    }
                    val snapshot = read()
                    assertEquals(emptyList(), snapshot.unreadableWriters)
                    assertFalse(snapshot.truncated)
                    val found = snapshot.forum.posts.map { it.uri }.toSet()
                    assertEquals(emptyList(), written.filterNot { it in found })
                } catch (e: Throwable) {
                    failed = e
                    throw e
                } finally {
                    written.forEach { uri ->
                        runCatching { writer.delete(uri) }
                            .onFailure { failed?.addSuppressed(it) ?: cleanUpFailures.add(it) }
                    }
                }
                assertEquals(emptyList(), cleanUpFailures)
                val after = read()
                assertEquals(emptyList(), after.unreadableWriters)
                assertFalse(after.forum.posts.any { it.uri in written })
            }
        } finally {
            reader.close()
        }
        assertEquals(emptyList(), sandbox.refusedHosts.toList())
    }
}
