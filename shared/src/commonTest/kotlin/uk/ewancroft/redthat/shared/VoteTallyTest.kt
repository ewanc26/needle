package uk.ewancroft.redthat.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class VoteTallyTest {
    private fun cast(voter: String, direction: VoteDirection, rkey: String = "k", at: String = WHEN) =
        Vote(voter, rkey, POST_URI, direction, kotlin.time.Instant.parse(at))

    @Test
    fun countsUpsDownsAndTheViewersVote() {
        val score = VoteTally.tally(
            listOf(cast(ALICE, VoteDirection.UP), cast(BOB, VoteDirection.DOWN)),
            viewerDid = BOB,
        )[POST_URI]!!
        assertEquals(Score(1, 1, VoteDirection.DOWN), score)
        assertEquals(0, score.net)
    }

    @Test
    fun countsOneVotePerVoterWhateverTheKeysAndOrder() {
        val votes = listOf(
            cast(ALICE, VoteDirection.UP, "a", "2026-12-01T10:00:00Z"),
            // Later in real time although it sorts earlier as text.
            cast(ALICE, VoteDirection.DOWN, "b", "2026-12-01T09:30:00-01:00"),
        )
        for (input in listOf(votes, votes.reversed())) {
            assertEquals(Score(0, 1), VoteTally.tally(input)[POST_URI])
        }
    }

    @Test
    fun breaksADateTieByRecordKey() {
        val votes = listOf(cast(ALICE, VoteDirection.UP, "a"), cast(ALICE, VoteDirection.DOWN, "b"))
        for (input in listOf(votes, votes.reversed())) {
            assertEquals(Score(0, 1), VoteTally.tally(input)[POST_URI])
        }
    }
}
