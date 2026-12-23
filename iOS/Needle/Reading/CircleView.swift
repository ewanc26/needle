import NeedleShared
import SwiftUI

struct CircleView: View {
    @State private var model = CircleModel()

    var body: some View {
        // Outside the NavigationStack, so that it stays put on every screen.
        VStack(spacing: 0) {
            AlphaBanner()
            screens
        }
    }

    private var screens: some View {
        NavigationStack {
            List {
                Section {
                    TextField("Circle handle", text: $model.handle)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .keyboardType(.URL)
                        .submitLabel(.go)
                        .onSubmit { model.open() }
                    Button("Open") { model.open() }
                        .disabled(model.loading)
                } footer: {
                    Text("Reads public circles only. Signing in is not implemented.")
                }
                if model.loading {
                    ProgressView("Loading")
                }
                if let error = model.error {
                    Text("Could not read this circle: \(error)").foregroundStyle(.red)
                }
                if let snapshot = model.snapshot {
                    circle(snapshot)
                }
            }
            .navigationTitle("Needle")
        }
    }

    @ViewBuilder
    private func circle(_ snapshot: CircleSnapshot) -> some View {
        Section(snapshot.info.name ?? model.handle) {
            if let description = snapshot.info.description_ {
                Text(description)
            }
            if !snapshot.unreadableWriters.isEmpty {
                Text("^[\(snapshot.unreadableWriters.count) member](inflect: true) could not be read, so this is incomplete.")
            }
            if snapshot.truncated {
                Text("This circle is too large to read in full.")
            }
            if model.posts.isEmpty {
                Text("No posts.")
            }
            ForEach(model.posts) { post in
                NavigationLink {
                    ThreadView(snapshot: snapshot, post: post)
                } label: {
                    PostSummary(post: post)
                }
            }
        }
    }
}

struct PostSummary: View {
    let post: PostRow

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            if !post.labels.isEmpty {
                Text("Marked: \(post.labels.joined(separator: ", "))").font(.caption)
            }
            Text(post.title).font(.headline)
            Text("\(post.author) · ^[\(post.score) point](inflect: true) · ^[\(post.commentCount) comment](inflect: true)")
                .font(.caption)
                .foregroundStyle(.secondary)
            if post.imageCount > 0 {
                Text("^[\(post.imageCount) picture](inflect: true) not shown").font(.footnote)
            }
            if post.hasUnsupportedEmbed {
                Text("Attachment not shown").font(.footnote)
            }
        }
    }
}
