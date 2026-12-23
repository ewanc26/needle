import NeedleShared
import SwiftUI

/// Indentation stops here so that deep replies stay readable.
private let maxIndent = 6

struct ThreadView: View {
    let snapshot: CircleSnapshot
    let post: PostRow

    var body: some View {
        // Built here, not in init: a NavigationLink makes its destination for every row listed.
        let comments = threadRows(snapshot, post: post.uri)
        return List {
            Section {
                PostSummary(post: post)
                if !post.text.isEmpty {
                    // Text(verbatim:) keeps records from being read as Markdown.
                    Text(verbatim: post.text).textSelection(.enabled)
                }
                if let link = post.linkUri {
                    Text(verbatim: link).font(.footnote).textSelection(.enabled)
                }
            }
            Section("Comments") {
                if comments.isEmpty {
                    Text("No comments.")
                }
                ForEach(comments) { CommentView(row: $0) }
            }
        }
        .navigationBarTitleDisplayMode(.inline)
    }
}

private struct CommentView: View {
    let row: ThreadRow

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            if let author = row.author {
                Text("\(author) · ^[\(row.score) point](inflect: true)").font(.caption).bold()
                if !row.labels.isEmpty {
                    Text("Marked: \(row.labels.joined(separator: ", "))").font(.caption)
                }
                if let text = row.text, !text.isEmpty {
                    Text(verbatim: text)
                }
                if row.imageCount > 0 {
                    Text("^[\(row.imageCount) picture](inflect: true) not shown").font(.footnote)
                }
            } else {
                Text("Removed or unavailable").font(.footnote).foregroundStyle(.secondary)
            }
        }
        .padding(.leading, CGFloat(min(Int(row.depth), maxIndent) - 1) * 16)
    }
}
