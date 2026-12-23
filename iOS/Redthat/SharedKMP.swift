//  Thin wrappers over the Kotlin Multiplatform core in shared/.
//  No rules live here; add them in Kotlin and wrap them.

import RedthatShared

func plannedScopes() -> [String] {
    RedthatOAuth.shared.scopes
}
