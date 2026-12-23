package uk.ewancroft.redthat.shared

// Hand-written, lexicon-shaped records. The two circle DIDs are the public ones
// for celtic-languages.redth.at and news.redth.at; members and content are made
// up. Tests read these strings only and never touch the network.
internal const val CELTIC = "did:plc:mpkru2xatlkaiv5u4f6vbuxf"
internal const val NEWS = "did:plc:j5xt2axeplxmmzbsu62ppny3"
internal const val ALICE = "did:plc:alice"
internal const val BOB = "did:plc:bob"
internal const val WHEN = "2026-12-01T10:00:00Z"

internal fun record(collection: String, rkey: String, json: String) =
    RawRecord.fromJson(collection, rkey, "cid-$rkey", json)!!

internal fun uri(author: String, collection: String, rkey: String, circle: String = CELTIC) =
    SpaceRecordUri.forum(circle, author, collection, rkey).uri

internal val POST_URI = uri(ALICE, Nsid.POST, "p1")

internal fun post(rkey: String = "p1", extra: String = "") =
    record(Nsid.POST, rkey, """{"title":"Halò","createdAt":"$WHEN"$extra}""")

internal fun comment(rkey: String, parent: String, root: String = POST_URI, at: String = WHEN) =
    record(
        Nsid.COMMENT, rkey,
        """{"text":"$rkey","createdAt":"$at",
            "reply":{"root":{"uri":"$root","cid":"c"},"parent":{"uri":"$parent","cid":"c"}}}""",
    )

internal fun vote(rkey: String, subject: String, direction: String, at: String = WHEN) =
    record(
        Nsid.VOTE, rkey,
        """{"subject":{"uri":"$subject","cid":"c"},"direction":"$direction","createdAt":"$at"}""",
    )
