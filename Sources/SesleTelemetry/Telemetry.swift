import Foundation
import SesleCore
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

public enum Destination: String, CaseIterable, Sendable { case posthog, sentry }
public enum Action: String, Sendable { case dictate, edit, compose, revise, meeting }
public enum Outcome: String, Sendable { case success, failure, fallback }

public enum Issue: String, Sendable {
    case none, credentials, configuration, network, timeout, quota, response, input, service, unknown

    public init(_ error: SpeechError?) {
        switch error {
        case .invalidKey, .http(401), .http(403): self = .credentials
        case .invalidWorker, .workerUpgrade, .invalidModel: self = .configuration
        case .network: self = .network
        case .timeout: self = .timeout
        case .http(402), .http(429): self = .quota
        case .invalidResponse, .unsafeEdit: self = .response
        case .invalidInput, .noSpeech, .tooLarge: self = .input
        case .http: self = .service
        case nil: self = .unknown
        }
    }
}

// The only input is a closed vocabulary and time intervals. No URL, user text, audio or exception.
public struct Measurement: Sendable {
    let tags: [String: String]
    let outcome: Outcome
    let total: Int
    let writing: Int

    public init(model: SpeechModel, action: Action, writer: WritingProvider?, outcome: Outcome,
                elapsedMS: Int, writingMS: Int, issue: Issue = .none) {
        self.outcome = outcome
        total = max(0, min(3_600_000, elapsedMS))
        writing = max(0, min(total, writingMS))
        tags = ["issue": issue.rawValue, "platform": "ios", "provider": model.providerTitle, "speech_model": model.rawValue,
                "mode": action.rawValue, "writer": writer?.rawValue ?? "none", "outcome": outcome.rawValue]
    }
}

protocol Adapter {
    func requests(_ sample: Measurement) throws -> [URLRequest]
}

private final class NoRedirect: NSObject, URLSessionTaskDelegate {
    func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
                    newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) {
        completionHandler(nil)
    }
}

@MainActor public final class Telemetry {
    public static let shared = Telemetry(settings: Bundle.main.infoDictionary ?? [:], defaults: .standard)
    private let defaults: UserDefaults
    private var adapters: [Destination: any Adapter] = [:]
    private var pending: [Destination: [UUID: URLSessionDataTask]] = [:]
    private lazy var session: URLSession = {
        let config = URLSessionConfiguration.ephemeral
        config.httpCookieStorage = nil
        config.urlCredentialStorage = nil
        config.urlCache = nil
        config.timeoutIntervalForResource = 5
        config.httpAdditionalHeaders = ["User-Agent": "Sesle"]
        return URLSession(configuration: config, delegate: NoRedirect(), delegateQueue: nil)
    }()

    init(settings: [String: Any], defaults: UserDefaults) {
        self.defaults = defaults
        adapters[.posthog] = PostHog(token: settings["SeslePostHogToken"] as? String ?? "",
                                    region: settings["SeslePostHogRegion"] as? String ?? "")
        adapters[.sentry] = Sentry(dsn: settings["SesleSentryDSN"] as? String ?? "")
    }

    public var available: [Destination] { Destination.allCases.filter { adapters[$0] != nil } }
    public var needsNotice: Bool { available.contains { !shown($0) } }
    private func shown(_ service: Destination) -> Bool { defaults.bool(forKey: "shown.\(service.rawValue)") }
    public func markShown() {
        for service in available { defaults.set(true, forKey: "shown.\(service.rawValue)") }
    }
    public func selected(_ service: Destination) -> Bool {
        !defaults.bool(forKey: "disabled.\(service.rawValue)")
    }
    public func set(_ service: Destination, enabled: Bool) {
        defaults.set(!enabled, forKey: "disabled.\(service.rawValue)")
        if !enabled {
            pending[service]?.values.forEach { $0.cancel() }
            pending[service] = nil
        }
    }

    func requests(_ sample: Measurement) -> [(Destination, URLRequest)] {
        var result: [(Destination, URLRequest)] = []
        for service in available where shown(service) && selected(service) {
            if let requests = try? adapters[service]?.requests(sample) {
                result += requests.map { (service, $0) }
            }
        }
        return result
    }

    public func record(_ sample: Measurement) {
        for (service, request) in requests(sample) {
            guard (pending[service]?.count ?? 0) < 8 else { continue }
            let id = UUID()
            let task = session.dataTask(with: request) { [weak self] _, _, _ in
                Task { @MainActor in self?.pending[service]?[id] = nil }
            }
            pending[service, default: [:]][id] = task
            task.resume()
        }
    }
}
