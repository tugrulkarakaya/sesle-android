import SwiftUI
import SesleCore

struct SetupReminder: View {
    @EnvironmentObject var s: Studio
    @ObservedObject private var alerts = LocalAlerts.shared
    var body: some View {
        let active = alerts.enabled.contains(.setup)
        Button {
            alerts.change(.setup, to: !active, studio: s)
        } label: {
            Label(active ? s.t("Cancel setup reminder") : s.t("Remind me tomorrow"),
                  systemImage: active ? "bell.slash" : "bell")
        }.disabled(alerts.requesting)
    }
}

struct WeeklyOffer: View {
    @EnvironmentObject var s: Studio
    @ObservedObject private var alerts = LocalAlerts.shared
    var body: some View {
        if !alerts.answered && s.prefs.statistics && (s.data.weekly?.dictations ?? 0) > 0 {
            VStack(alignment: .leading, spacing: 12) {
                Label(s.t("Want a weekly summary of your dictation time and words?"), systemImage: "bell")
                    .font(.headline)
                Button(s.t("Choose notifications")) { alerts.dismissOffer(); s.sheet = .alerts }
                    .buttonStyle(.borderedProminent)
                Button(s.t("No thanks")) { alerts.dismissOffer() }
                    .frame(minHeight: 44)
            }.panel()
        }
    }
}

struct AlertOptions: View {
    @EnvironmentObject var s: Studio
    @ObservedObject private var alerts = LocalAlerts.shared

    private func binding(_ alert: LocalAlert) -> Binding<Bool> {
        Binding(get: { alerts.enabled.contains(alert) },
                set: { alerts.change(alert, to: $0, studio: s) })
    }

    var body: some View {
        Form {
            Section {
                Toggle(s.t("Weekly summary"), isOn: binding(.week))
            } footer: {
                Text(s.t("See your time and word count on Sunday evenings when you dictate. Requires counting to be on."))
            }
            if !alerts.tipDone {
                Section {
                    Toggle(s.t("One-time Compose tip"), isOn: binding(.tip))
                } footer: {
                    Text(s.t("After 10 dictations, only if you haven’t tried Compose."))
                }
            }
            if !s.connected {
                Section {
                    SetupReminder()
                } header: { Text(s.t("Ready for your first dictation?")) }
                footer: { Text(s.t("Add your API key to start. Groq offers a limited free plan.")) }
            }
            if alerts.blocked {
                Section {
                    Button(s.t("Open notification settings")) {
                        if let url = URL(string: UIApplication.openNotificationSettingsURLString) {
                            UIApplication.shared.open(url)
                        }
                    }
                } footer: { Text(s.t("Notifications are blocked. Allow them in system settings.")) }
            }
            Text(s.t("Scheduled on this device. Summaries may show time and word counts on your lock screen."))
                .font(.footnote).foregroundStyle(.secondary)
        }
        .navigationTitle(s.t("Notifications"))
        .disabled(alerts.requesting)
        .onAppear { alerts.dismissOffer() }
    }
}
