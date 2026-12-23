import NeedleShared
import Observation

@MainActor
@Observable
final class CircleModel {
    var handle = ""
    private(set) var snapshot: CircleSnapshot?
    private(set) var posts: [PostRow] = []
    private(set) var error: String?
    private(set) var loading = false

    private let reader = CircleReader()
    private var load: Task<Void, Never>?
    private var generation = 0

    func open() {
        guard !handle.trimmingCharacters(in: .whitespaces).isEmpty else { return }
        load?.cancel()
        // A cancelled Kotlin call still finishes, so late answers are dropped by number.
        generation += 1
        let mine = generation
        loading = true
        error = nil
        snapshot = nil
        posts = []
        load = Task {
            do {
                let result = try await reader.read(handle: handle)
                guard mine == generation else { return }
                snapshot = result
                posts = postRows(result)
            } catch {
                guard mine == generation else { return }
                self.error = error.localizedDescription
            }
            loading = false
        }
    }
}
