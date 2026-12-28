import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

struct Sentry: Adapter {
    private let url: URL
    private let dsn: String
    init?(dsn: String) {
        let pattern = #"\A[a-fA-F0-9]{32}@o[0-9]+\.ingest(?:\.[a-z]{2})?\.sentry\.io/[0-9]+\z"#
        guard dsn.range(of: pattern, options: .regularExpression) != nil,
              let address = URL(string: "https://" + dsn), let host = address.host,
              let url = URL(string: "https://\(host)/api/\(address.lastPathComponent)/envelope/") else { return nil }
        self.url = url
        self.dsn = address.absoluteString
    }

    private func id() -> String { UUID().uuidString.replacingOccurrences(of: "-", with: "").lowercased() }

    private func envelope(_ type: String, _ data: [String: Any]) throws -> URLRequest {
        let eventID = id()
        var event = data
        event["platform"] = "cocoa"
        event["event_id"] = eventID
        var payload = Data()
        for line in [["event_id": eventID, "dsn": dsn], ["type": type], event] {
            payload.append(try JSONSerialization.data(withJSONObject: line))
            payload.append(10)
        }
        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.setValue("application/x-sentry-envelope", forHTTPHeaderField: "Content-Type")
        request.httpBody = payload
        return request
    }

    func requests(_ sample: Measurement) throws -> [URLRequest] {
        let end = Date().timeIntervalSince1970
        let start = end - Double(sample.total) / 1000
        let split = end - Double(sample.writing) / 1000
        let trace = id(), root = String(id().prefix(16))
        let failed = sample.outcome != .success
        let context = ["trace_id": trace, "span_id": root, "op": "voice", "status": failed ? "internal_error" : "ok"]
        func span(_ op: String, _ from: Double, _ to: Double) -> [String: Any] {
            ["trace_id": trace, "span_id": String(id().prefix(16)), "parent_span_id": root,
             "op": op, "start_timestamp": from, "timestamp": to]
        }
        var spans = [span("voice.speech", start, split)]
        if sample.writing > 0 { spans.append(span("voice.writing", split, end)) }
        let base: [String: Any] = ["transaction": "voice.result", "timestamp": end,
                                   "contexts": ["trace": context], "tags": sample.tags]
        var transaction = base
        transaction["type"] = "transaction"
        transaction["start_timestamp"] = start
        transaction["spans"] = spans
        var requests = [try envelope("transaction", transaction)]
        if failed {
            var event = base
            event["level"] = "error"
            event["message"] = "Voice processing " + sample.outcome.rawValue
            requests.append(try envelope("event", event))
        }
        return requests
    }
}
