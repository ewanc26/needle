//  Thin wrappers over the Kotlin Multiplatform core in shared/.
//  No rules live here; add them in Kotlin and wrap them.

import Foundation
import NeedleShared

func postRows(_ snapshot: CircleSnapshot) -> [PostRow] {
    snapshot.postRows()
}

func threadRows(_ snapshot: CircleSnapshot, post: String) -> [ThreadRow] {
    snapshot.threadRows(postUri: post, sort: .top)
}

extension PostRow: @retroactive Identifiable {
    public var id: String { uri }
}

extension ThreadRow: @retroactive Identifiable {
    public var id: String { uri }
}
