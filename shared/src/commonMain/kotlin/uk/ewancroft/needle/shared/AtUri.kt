package uk.ewancroft.needle.shared

private val DID = Regex("did:[a-z]+:[A-Za-z0-9._:%-]*[A-Za-z0-9._-]")
private val NSID = Regex("[a-zA-Z][a-zA-Z0-9-]*(\\.[a-zA-Z0-9-]+){2,}")
private val RECORD_KEY = Regex("[A-Za-z0-9._:~-]{1,512}")

internal fun isDid(value: String) = DID.matches(value)

internal fun isRecordKey(value: String) =
    RECORD_KEY.matches(value) && value != "." && value != ".."

// The length comes first: the pattern recurses once per segment, so a very long
// name from a server would overflow the stack. 317 is the longest an NSID may be.
internal fun isNsid(value: String) = value.length <= 317 && NSID.matches(value)

/** A public repo record: `at://did/collection/rkey`. Handle authorities are rejected. */
data class AtUri(val did: String, val collection: String, val recordKey: String) {
    val uri: String get() = "at://$did/$collection/$recordKey"

    companion object {
        fun parse(uri: String): AtUri? {
            if (!uri.startsWith("at://")) return null
            val parts = uri.removePrefix("at://").split("/")
            if (parts.size != 3) return null
            val (did, collection, rkey) = parts
            if (!isDid(did) || !isNsid(collection) || !isRecordKey(rkey)) return null
            return AtUri(did, collection, rkey)
        }
    }
}

/**
 * A record inside a permissioned space:
 * `at:space/spaceDid/spaceType/skey/authorDid/collection/rkey`.
 *
 * As defined by proposal 0016, atproto permissioned data.
 */
data class SpaceRecordUri(
    val spaceDid: String,
    val spaceType: String,
    val spaceKey: String,
    val authorDid: String,
    val collection: String,
    val recordKey: String,
) {
    val uri: String
        get() = "at:space/$spaceDid/$spaceType/$spaceKey/$authorDid/$collection/$recordKey"

    companion object {
        private const val PREFIX = "at:space/"

        fun parse(uri: String): SpaceRecordUri? {
            if (!uri.startsWith(PREFIX)) return null
            val parts = uri.removePrefix(PREFIX).split("/")
            if (parts.size != 6) return null
            val (spaceDid, spaceType, spaceKey, authorDid) = parts
            val collection = parts[4]
            val rkey = parts[5]
            if (!isDid(spaceDid) || !isNsid(spaceType) || !isRecordKey(spaceKey)) return null
            if (!isDid(authorDid) || !isNsid(collection) || !isRecordKey(rkey)) return null
            return SpaceRecordUri(spaceDid, spaceType, spaceKey, authorDid, collection, rkey)
        }

        /** A record in a circle's forum space, whose key is always `self`. */
        fun forum(circleDid: String, authorDid: String, collection: String, recordKey: String) =
            SpaceRecordUri(circleDid, Nsid.FORUM_SPACE, "self", authorDid, collection, recordKey)
    }
}
