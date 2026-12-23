package uk.ewancroft.needle.shared

/**
 * The scopes a native client would ask for. Draft: nothing signs in yet. Circle
 * management (`at.redth.authManage`) is deliberately left out.
 */
object NeedleOAuth {
    val scopes: List<String> = listOf(
        "atproto",
        "blob:image/*",
        "include:${Nsid.AUTH_PARTICIPATE}",
        "include:${Nsid.GROUP_AUTH_PARTICIPATE}",
    )

    val scope: String = scopes.joinToString(" ")
}
