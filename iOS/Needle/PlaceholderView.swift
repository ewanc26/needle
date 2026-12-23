import SwiftUI

struct PlaceholderView: View {
    var body: some View {
        NavigationStack {
            List {
                Section {
                    Text("Signing in and reading circles are not implemented in this version.")
                }
                Section("Planned permissions") {
                    ForEach(plannedScopes(), id: \.self) { scope in
                        Text(scope).font(.footnote.monospaced())
                    }
                }
            }
            .navigationTitle("Not built yet")
        }
    }
}

#Preview {
    PlaceholderView()
}
