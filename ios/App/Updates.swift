import SwiftUI
import BackgroundTasks
import SesleCore

private final class NoRedirects: NSObject, URLSessionTaskDelegate {
    func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
                    newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) {
        completionHandler(nil)
    }
}

private enum Feed {
    case models, app

    func fetch(etag: String?) async throws -> (Data, String?)? {
        let path = self == .models ? "contents/catalog/v1/manifest.json" : "releases?per_page=30"
        let limit = self == .models ? 65536 : 1048576
        let url = URL(string: "https://api.github.com/repositories/1512836154/" + path)!
        let config = URLSessionConfiguration.ephemeral
        config.urlCache = nil
        config.httpCookieStorage = nil
        config.urlCredentialStorage = nil
        config.timeoutIntervalForRequest = 7
        config.timeoutIntervalForResource = 10
        let session = URLSession(configuration: config, delegate: NoRedirects(), delegateQueue: nil)
        defer { session.invalidateAndCancel() }
        var request = URLRequest(url: url)
        request.setValue("Sesle-Updates", forHTTPHeaderField: "User-Agent")
        request.setValue(self == .models ? "application/vnd.github.raw+json" : "application/vnd.github+json",
                         forHTTPHeaderField: "Accept")
        request.setValue(etag, forHTTPHeaderField: "If-None-Match")
        let (bytes, response) = try await session.bytes(for: request)
        guard let http = response as? HTTPURLResponse else { throw URLError(.badServerResponse) }
        if http.statusCode == 304 && etag != nil { return nil }
        guard http.statusCode == 200, http.expectedContentLength <= Int64(limit) else { throw URLError(.badServerResponse) }
        var data = Data()
        for try await byte in bytes {
            guard data.count < limit else { throw URLError(.dataLengthExceedsMaximum) }
            data.append(byte)
        }
        return (data, http.value(forHTTPHeaderField: "ETag"))
    }
}

@MainActor final class DailyUpdates: ObservableObject {
    static let shared = DailyUpdates()
    nonisolated static let identifier = (Bundle.main.bundleIdentifier ?? "app.sesle") + ".updates"
    private let key = "publicUpdateState.v1"
    private let build = Int(Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? "") ?? 0
    let version = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? ""
    @Published private(set) var state = UpdateState()
    @Published private(set) var checking = false

    private init() {
        if let bytes = UserDefaults.standard.data(forKey: key),
           let cached = try? JSONDecoder().decode(UpdateState.self, from: bytes) {
            state = cached
            if let data = cached.envelope, let snapshot = try? ModelCatalog.verified(data, build: build),
               snapshot.revision == cached.revision {
                snapshot.activate()
            } else {
                state.invalidateCache()
            }
        }
    }

    func schedule() async {
        let scheduler = BGTaskScheduler.shared
        guard !(await scheduler.pendingTaskRequests()).contains(where: { $0.identifier == Self.identifier }) else { return }
        let task = BGAppRefreshTaskRequest(identifier: Self.identifier)
        let next = [state.models, state.app].map { status in
            if let failure = status.failure { return failure.addingTimeInterval(3600) }
            return (status.checked ?? .distantPast).addingTimeInterval(86400)
        }.min() ?? .distantPast
        task.earliestBeginDate = max(Date().addingTimeInterval(60), next)
        try? scheduler.submit(task)
    }

    func check(force: Bool = false) async {
        guard !checking else { return }
        checking = true
        defer { checking = false }
        for feed in [Feed.models, .app] {
            if Task.isCancelled { return }
            var status = feed == .models ? state.models : state.app
            guard force || status.due(at: Date()) else { continue }
            do {
                var tag = status.etag
                if let (bytes, etag) = try await feed.fetch(etag: tag) {
                    switch feed {
                    case .models:
                        let candidate = try ModelCatalog.verified(bytes, build: build)
                        try state.accept(candidate, data: bytes)
                        candidate.activate()
                    case .app:
                        try state.readReleases(bytes)
                    }
                    tag = etag
                }
                status.success(Date(), tag: tag)
            } catch {
                status.failed(Date())
            }
            if feed == .models { state.models = status } else { state.app = status }
            if let bytes = try? JSONEncoder().encode(state) { UserDefaults.standard.set(bytes, forKey: key) }
        }
    }
}

struct UpdatesSection: View {
    @EnvironmentObject private var s: Studio
    @ObservedObject private var updates = DailyUpdates.shared

    private func line(_ title: String, _ value: String, _ status: UpdateState.Status) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            LabeledContent(title, value: value)
            let when = status.checked?.formatted(date: .abbreviated, time: .shortened) ?? s.t("Pending")
            Text(s.t("Last checked") + " · " + when).font(.footnote).foregroundStyle(.secondary)
            if status.failure != nil {
                Text(s.t("Check failed. Previous data kept.")).font(.footnote).foregroundStyle(.orange)
            }
        }
    }

    var body: some View {
        Section {
            line(s.t("App version"), updates.version, updates.state.app)
            if let version = updates.state.available(over: updates.version),
               let url = URL(string: "https://github.com/tugrulkarakaya/sesle-android/releases/tag/ios-v" + version) {
                Link(s.t("View new version") + " · " + version, destination: url)
            }
            let catalog = ModelCatalog.active.map { "v1 · " + String($0.revision) } ?? s.t("Built in")
            line(s.t("Model catalog"), catalog, updates.state.models)
            Button(updates.checking ? s.t("Checking…") : s.t("Check now")) {
                Task { await updates.check(force: true) }
            }.disabled(updates.checking)
        } header: { Text(s.t("Updates")) } footer: {
            Text(s.t("Sesle checks GitHub daily for new releases and signed model updates. Only compatible catalog updates apply automatically."))
        }
    }
}
