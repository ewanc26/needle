import SwiftUI

/// Shown above every screen for as long as Needle is early alpha.
struct AlphaBanner: View {
    var body: some View {
        Text("Early alpha, like redthat. Things may break or change. Do not rely on it.")
            .font(.footnote.weight(.semibold))
            .multilineTextAlignment(.center)
            .foregroundStyle(.black)
            .frame(maxWidth: .infinity)
            .padding(.horizontal, 12)
            .padding(.vertical, 6)
            .background(Color.yellow)
    }
}
