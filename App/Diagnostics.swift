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

struct DiagnosticsNotice: View {
    @EnvironmentObject var s: Studio
    @Environment(\.dismiss) private var dismiss
    var body: some View {
        NavigationStack {
            Form {
                DiagnosticOptions()
                Button(s.t("Turn off all")) {
                    for service in Telemetry.shared.available { Telemetry.shared.set(service, enabled: false) }
                    dismiss()
                }
            }
            .navigationTitle("Sesle")
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button(s.t("Done")) { dismiss() } }
            }
        }
        .onAppear { Telemetry.shared.markShown() }
    }
}
