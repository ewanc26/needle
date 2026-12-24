package uk.ewancroft.needle.shared.aiab

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import uk.ewancroft.needle.shared.space.CircleSnapshot
import uk.ewancroft.needle.shared.space.SpaceReadException
import uk.ewancroft.needle.shared.space.postRows
import uk.ewancroft.needle.shared.space.threadRows

/** Needle's reader against a real reference PDS. Skipped unless a sandbox is configured. */
class AiabCircleTest {
    private class Seeded(val sandbox: AiabSandbox, val circle: TestCircle) {
        fun read(writer: SandboxWriter): CircleSnapshot {
            val reader = sandbox.reader()
            return try {
                runBlocking { reader.read(writer.account.handle) }
            } finally {
                reader.close()
            }
        }
    }

    private companion object {
        val configured: AiabSandbox? by lazy { AiabSandbox.fromEnvironment() }
        val seeded: Seeded by lazy {
            val sandbox = configured!!
            val circle = TestCircle(sandbox)
            // Twice, to show that seeding an already seeded sandbox works.
            circle.seed()
            circle.seed()
            Seeded(sandbox, circle)
        }
    }

    private fun sandbox(): Seeded {
        assumeTrue("set ${AiabSandbox.STATE} to run against a sandbox", configured != null)
        return seeded
    }

    @Test
    fun readsTheCircleAndItsWritersAcrossServers() {
        val test = sandbox()
        val circle = test.circle
        val snapshot = test.read(circle.circle)

        assertEquals("Needle sandbox circle", snapshot.info.name)
        assertEquals("open", snapshot.info.joinPolicy)
        assertEquals(listOf("Testing", "Needles"), snapshot.forum.topics?.names)
        assertEquals(emptyList(), snapshot.unreadableWriters)
        assertFalse(snapshot.truncated)
        val posts = snapshot.postRows().associateBy { it.uri }
        for ((uri, writer) in listOf(
            circle.notice to circle.circle, circle.nearPost to circle.near, circle.farPost to circle.far,
        )) {
            assertEquals("@${writer.account.handle}", posts.getValue(uri).author)
        }
        assertEquals(1, posts.getValue(circle.nearPost).score)
        assertEquals(2, posts.getValue(circle.nearPost).commentCount)
        assertEquals(emptyList(), test.sandbox.refusedHosts.toList())
    }

    @Test
    fun assemblesTheThreadAndHonoursTheCirclesRemoval() {
        val test = sandbox()
        val circle = test.circle
        val snapshot = test.read(circle.circle)
        val rows = snapshot.threadRows(circle.nearPost).associateBy { it.uri }

        assertEquals(1, rows.getValue(circle.reply).depth)
        assertEquals(1, rows.getValue(circle.reply).score)
        assertEquals(2, rows.getValue(circle.nested).depth)
        assertEquals("A reply to the reply", rows.getValue(circle.nested).text)
        // The record arrives, the circle's label hides it, and so it shows no content.
        assertTrue(snapshot.forum.comments.any { it.uri == circle.hidden })
        assertTrue(circle.hidden in snapshot.forum.removed)
        assertNull(rows[circle.hidden]?.text)
    }

    @Test
    fun withholdsAPostTheCircleTookDown() {
        val test = sandbox()
        val circle = test.circle
        val snapshot = test.read(circle.circle)

        assertTrue(circle.takenDown in snapshot.forum.removed)
        assertFalse(snapshot.postRows().any { it.uri == circle.takenDown })
        // Its comment arrives, so the thread is empty because the post is gone.
        assertTrue(snapshot.forum.comments.any { it.uri == circle.orphaned })
        assertEquals(emptyList(), snapshot.threadRows(circle.takenDown))

        // With the label gone the post is there, so only the label was hiding it.
        val lifted = try {
            circle.liftTakedown()
            test.read(circle.circle)
        } finally {
            circle.takeDown()
        }
        assertTrue(lifted.postRows().any { it.uri == circle.takenDown })
        assertEquals(listOf(circle.orphaned), lifted.threadRows(circle.takenDown).map { it.uri })
    }

    @Test
    fun followsAWritersRecordsPastTheFirstPage() {
        val test = sandbox()
        val snapshot = test.read(test.circle.circle)

        val read = snapshot.forum.posts.map { it.uri }.toSet()
        assertEquals(emptyList(), test.circle.paged.filterNot { it in read })
        assertFalse(snapshot.truncated)
    }

    @Test
    fun isRefusedByACircleThatIsNotPublic() {
        val test = sandbox()
        val refusal = assertFailsWith<SpaceReadException> { test.read(test.circle.closed) }
        assertEquals("SpaceNotFound", refusal.code)
        assertTrue(test.sandbox.refusedHosts.isEmpty())
    }
}
