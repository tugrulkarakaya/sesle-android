import SwiftUI
import SesleTelemetry

struct DiagnosticOptions: View {
    @EnvironmentObject var s: Studio
    private let metrics = Telemetry.shared
    @State private var enabled = Set<Destination>()

    var body: some View {
        if !metrics.available.isEmpty {
            Section {
                Text(s.t("Usage and diagnostics")).font(.headline)
                Text(s.t("Enabled by default for the services shown. Shares the mode, provider, model, timing and outcome. No audio, text, speech keys or persistent user ID. Services can see your IP address. Change this anytime in Settings."))
                    .font(.subheadline).foregroundStyle(.secondary)
                ForEach(metrics.available, id: \.rawValue) { service in
                    Toggle(service == .posthog ? s.t("PostHog · Usage") : s.t("Sentry · Performance and errors"),
                           isOn: Binding(get: { enabled.contains(service) }, set: { value in
                        metrics.set(service, enabled: value)
                        refresh()
                    }))
                }
            }.onAppear { refresh() }
        }
    }

    private func refresh() {
        enabled = Set(metrics.available.filter { metrics.selected($0) })
    }
}
