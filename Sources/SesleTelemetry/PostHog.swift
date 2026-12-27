import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

struct PostHog: Adapter {
    private let url: URL
    private let token: String

    init?(token: String, region: String) {
        guard ["us", "eu"].contains(region),
              token.range(of: #"\Aphc_[a-zA-Z0-9_-]{12,128}\z"#, options: .regularExpression) != nil,
              let url = URL(string: "https://\(region).i.posthog.com/i/v0/e/") else { return nil }
        self.token = token
        self.url = url
    }

    func requests(_ sample: Measurement) throws -> [URLRequest] {
        var properties: [String: Any] = sample.tags
        properties["$process_person_profile"] = false
        properties["$geoip_disable"] = true
        properties["stop_to_result_ms"] = sample.total
        properties["writing_ms"] = sample.writing
        properties["speech_ms"] = sample.total - sample.writing
        let event: [String: Any] = ["api_key": token, "distinct_id": UUID().uuidString,
                                    "event": "voice_result", "properties": properties]
        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.httpBody = try JSONSerialization.data(withJSONObject: event)
        return [request]
    }
}
