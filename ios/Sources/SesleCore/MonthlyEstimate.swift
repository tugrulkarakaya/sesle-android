import Foundation

/// USD for a reproducible 30-day example. Prices use local snapshots and never read account usage.
public struct MonthlyEstimate: Sendable {
    public struct Cost: Equatable, Sendable {
        public let low: Double
        public let high: Double
        fileprivate let neurons: Double

        fileprivate init(_ low: Double, _ high: Double? = nil, neurons: Double = 0) {
            self.low = low
            self.high = high ?? low
            self.neurons = neurons
        }

        fileprivate static func worker(_ neurons: Double) -> Self {
            Self(neurons * 0.011 / 1000, neurons: neurons)
        }
    }

    public let speech: Cost?
    public let writing: [WritingTask: Cost]
    public let total: Cost?
    public let workerNeuronsPerDay: Double
    public let known: Cost

    /// Compare an unverified writer without changing stored routes or contacting a service.
    public init(_ settings: Preferences, preview task: WritingTask, route: WritingRoute) {
        var sample = settings
        if sample.writingOverrides == nil { sample.writingOverrides = [:] }
        sample.writingOverrides?[task.rawValue] = route
        self.init(sample)
    }

    public init(_ settings: Preferences) {
        let catalog = ModelCatalog.active
        let audio = Self.speechCost(settings, catalog: catalog)
        let items = WritingTask.allCases.reduce(into: [WritingTask: Cost]()) { costs, task in
            if task == .smart && !settings.smart { costs[task] = Cost(0); return }
            let count = task == .smart ? 50 : 5
            let input = Double(30 * count * (task == .smart ? 500 : 1500)) / 1_000_000
            let output = Double(30 * count * (task == .smart ? 100 : 400)) / 1_000_000
            costs[task] = Self.textCost(settings.route(task), input: input, output: output, catalog: catalog)
        }
        let parts = Array(items.values) + [audio].compactMap { $0 }
        let neurons = parts.map(\.neurons).reduce(0, +)
        // One allowance across every Workers AI task, including speech, with even daily use.
        let other = parts.filter { $0.neurons == 0 }.map(\.low).reduce(0, +)
        let worker = Cost.worker(max(0, neurons - 30 * 10_000))
        known = Cost(other + worker.low, parts.map(\.high).reduce(0, +))
        total = audio != nil && items.count == WritingTask.allCases.count ? known : nil
        workerNeuronsPerDay = neurons / 30
        speech = audio
        writing = items
    }

    private static func speechCost(_ settings: Preferences, catalog: ModelCatalog?) -> Cost? {
        let id = settings.speechID
        guard let model = SpeechModel.allCases.first(where: {
            $0.provider == settings.model.provider && $0.transcriptionID == id
        }) else { return nil }
        let minutes = 30.0 * 30
        let hours = minutes / 60
        if let prices = catalog?.audio[model.provider + "/" + id],
           ![SpeechModel.geminiLite, .geminiFlash, .cloudflare, .workersAI].contains(model) {
            return Cost(prices[0] * hours, prices[1] * hours)
        }
        switch model {
        case .turbo: return Cost(0.04 * hours)
        case .full: return Cost(0.111 * hours)
        case .routerTurbo: return Cost(0.011988 * hours, 0.04 * hours)
        case .routerFull: return Cost(0.027 * hours, 0.111 * hours)
        case .openAIFull: return Cost(0.27 * hours)
        case .cloudflare, .workersAI: return .worker(46.63 * minutes)
        case .scribe: return Cost(0.003333 * minutes)
        case .live: return Cost(0.22 * hours)
        case .geminiLite, .geminiFlash:
            let input = (minutes * 1920 + 60 * 30 * 100) / 1_000_000
            let output = minutes * 200 / 1_000_000
            return textCost(WritingRoute(.gemini, id), input: input, output: output, catalog: catalog)
        }
    }

    private static func textCost(_ route: WritingRoute, input: Double, output: Double, catalog: ModelCatalog?) -> Cost? {
        func rate(_ prompt: Double, _ completion: Double) -> Double { input * prompt + output * completion }
        if let catalog, route.provider == .router {
            guard let prices = catalog.tokenRates[route.modelID] else { return nil }
            return Cost(rate(prices[0], prices[1]))
        }
        switch (route.provider, route.modelID) {
        case (.groq, RouterEditor.standard.rawValue): return Cost(rate(0.17, 0.36))
        case (.groq, RouterEditor.large.rawValue): return Cost(rate(0.33, 0.71))
        case (.router, RouterEditor.standard.rawValue): return Cost(rate(0.03, 0.13))
        case (.router, RouterEditor.large.rawValue): return Cost(rate(0.09, 0.36))
        case (.router, RouterEditor.luna.rawValue), (.openAI, SpeechModel.openAIFull.editorID),
             (.router, RouterEditor.haiku.rawValue), (.anthropic, WritingProvider.haiku):
            return Cost(rate(0.10, 0.50))
        case (.router, RouterEditor.sonnet.rawValue), (.anthropic, WritingProvider.sonnet):
            return Cost(rate(2, 10))
        case (.gemini, SpeechModel.geminiLite.editorID): return Cost(rate(0.30, 2.50))
        case (.gemini, SpeechModel.geminiFlash.editorID): return Cost(rate(0.75, 3.75), rate(1.50, 7.50))
        case (.cloudflare, SpeechModel.workersAI.editorID), (.worker, SpeechModel.workersAI.editorID): return .worker(rate(18_182, 27_273))
        case (.cloudflare, WritingProvider.largeWorker), (.worker, WritingProvider.largeWorker): return .worker(rate(31_818, 68_182))
        default: return nil
        }
    }
}
