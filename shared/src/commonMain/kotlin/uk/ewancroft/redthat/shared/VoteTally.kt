package uk.ewancroft.redthat.shared

data class Score(val ups: Int = 0, val downs: Int = 0, val viewerVote: VoteDirection? = null) {
    val net: Int get() = ups - downs
}

object VoteTally {
    /**
     * Counts one vote per voter and subject, whatever the record keys say. The
     * latest `createdAt` wins, then the greatest record key, so input order never
     * changes the result.
     */
    fun tally(votes: List<Vote>, viewerDid: String? = null): Map<String, Score> =
        votes.groupBy { it.subjectUri }.mapValues { (_, forSubject) ->
            val counted = forSubject.groupBy { it.voterDid }.values.map { mine ->
                mine.maxWith(compareBy<Vote> { it.createdAt }.thenBy { it.recordKey }
                    .thenBy { it.direction })
            }
            Score(
                ups = counted.count { it.direction == VoteDirection.UP },
                downs = counted.count { it.direction == VoteDirection.DOWN },
                viewerVote = counted.firstOrNull { it.voterDid == viewerDid }?.direction,
            )
        }

    /** The key to write a vote under: the subject author's DID, a colon, the subject's key. */
    fun recordKey(subject: SpaceRecordUri): String = "${subject.authorDid}:${subject.recordKey}"
}
