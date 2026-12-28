import SwiftUI
import UserNotifications
import SesleCore

enum LocalAlert: String, CaseIterable {
    case setup = "sesle.setup", week = "sesle.week", tip = "sesle.tip"
}

/// Notification requests have stable identifiers, so each new dictation replaces the upcoming
/// summary. iOS can deliver it without launching the app or accessing the encrypted vault.
@MainActor final class LocalAlerts: ObservableObject {
    static let shared = LocalAlerts()
    private let center = UNUserNotificationCenter.current()
    private let defaults = UserDefaults.standard
    @Published private(set) var blocked = false
    @Published private(set) var requesting = false
    @Published private(set) var answered = UserDefaults.standard.bool(forKey: "alerts.answered")
    @Published private(set) var tipDone = UserDefaults.standard.bool(forKey: "alerts.tipDone")
    @Published private(set) var enabled = Set(LocalAlert.allCases.filter { UserDefaults.standard.bool(forKey: $0.rawValue) })

    func dismissOffer() {
        answered = true
        defaults.set(true, forKey: "alerts.answered")
    }

    func change(_ kind: LocalAlert, to active: Bool, studio: Studio) {
        guard active else { cancel(kind); return }
        guard !requesting else { return }
        requesting = true
        Task {
            defer { requesting = false }
            do {
                guard try await center.requestAuthorization(options: [.alert]) else {
                    blocked = true
                    studio.message = studio.t("Notifications are blocked. Allow them in system settings.")
                    return
                }
                blocked = false
                guard !(kind == .setup && studio.connected), !(kind == .tip && tipDone) else { return }
                enabled.insert(kind)
                defaults.set(true, forKey: kind.rawValue)
                if kind == .setup { defaults.set(Date().addingTimeInterval(86400), forKey: "alerts.setupDue") }
                refresh(studio)
            } catch {
                studio.message = studio.t("Could not schedule the notification. Try again.")
            }
        }
    }

    /// Only a visible launch can start the system prompt. Never change previous choices.
    func foreground(_ studio: Studio) {
        guard !requesting, !studio.blocked else { return }
        requesting = true
        Task {
            defer { requesting = false }
            let status = await center.notificationSettings().authorizationStatus
            blocked = status == .denied
            guard status == .notDetermined, !answered, enabled.isEmpty, !studio.busy,
                  UIApplication.shared.applicationState == .active else { return }
            dismissOffer()
            do {
                let granted = try await center.requestAuthorization(options: [.alert])
                blocked = !granted
                guard granted else { return }
                enabled.insert(.week)
                defaults.set(true, forKey: LocalAlert.week.rawValue)
                if !studio.connected {
                    enabled.insert(.setup)
                    defaults.set(true, forKey: LocalAlert.setup.rawValue)
                    defaults.set(Date().addingTimeInterval(86400), forKey: "alerts.setupDue")
                }
                refresh(studio)
            } catch {
                studio.message = studio.t("Could not schedule the notification. Try again.")
            }
        }
    }

    private func remove(_ kind: LocalAlert) {
        center.removePendingNotificationRequests(withIdentifiers: [kind.rawValue])
        center.removeDeliveredNotifications(withIdentifiers: [kind.rawValue])
    }

    private func cancel(_ kind: LocalAlert, delivered: Bool = false) {
        enabled.remove(kind)
        defaults.removeObject(forKey: kind.rawValue)
        if kind == .setup { defaults.removeObject(forKey: "alerts.setupDue") }
        if kind == .tip { defaults.removeObject(forKey: "alerts.tipDue") }
        if !delivered { remove(kind) }
    }

    func composed() {
        tipDone = true
        defaults.set(true, forKey: "alerts.tipDone")
        cancel(.tip)
    }

    private func schedule(_ kind: LocalAlert, _ date: Date, _ title: String, _ body: String) {
        let content = UNMutableNotificationContent()
        content.title = title
        content.body = body
        let trigger: UNNotificationTrigger
        if kind == .week {
            // Floating local date, including the calendar day, never a recurring empty summary.
            let parts = Calendar.current.dateComponents([.year, .month, .day, .hour, .minute], from: date)
            trigger = UNCalendarNotificationTrigger(dateMatching: parts, repeats: false)
        } else {
            trigger = UNTimeIntervalNotificationTrigger(timeInterval: max(1, date.timeIntervalSinceNow), repeats: false)
        }
        let request = UNNotificationRequest(identifier: kind.rawValue, content: content, trigger: trigger)
        center.add(request) { error in
            guard error != nil else { return }
            Task { @MainActor in
                self.cancel(kind)
                Studio.shared.message = Studio.shared.t("Could not schedule the notification. Try again.")
            }
        }
    }

    func refresh(_ s: Studio) {
        guard !s.blocked else { return }
        let now = Date()
        if s.connected {
            if enabled.contains(.setup) { cancel(.setup) }
            else { center.removeDeliveredNotifications(withIdentifiers: [LocalAlert.setup.rawValue]) }
        } else if enabled.contains(.setup), let due = defaults.object(forKey: "alerts.setupDue") as? Date {
            if due > now {
                schedule(.setup, due, s.t("Ready for your first dictation?"),
                         s.t("Add your API key to start. Groq offers a limited free plan."))
            } else { cancel(.setup, delivered: true) }
        }

        if enabled.contains(.week) {
            if s.prefs.statistics, let report = s.data.weekly?.report(at: now) {
                let seconds = report.total.seconds
                let duration = String(format: "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
                let locale = Locale(identifier: s.prefs.interface)
                var text = s.t("{time} of dictation · {words} words")
                    .replacingOccurrences(of: "{time}", with: duration)
                    .replacingOccurrences(of: "{words}", with: report.total.words.formatted(.number.locale(locale)))
                if let change = report.change {
                    let value = (Double(change) / 100).formatted(.percent.precision(.fractionLength(0)).locale(locale))
                    text += "\n" + s.t("Words vs. last week") + (change > 0 ? " +" : " ") + value
                }
                schedule(.week, report.date, s.t("Your week with Sesle"), text)
            } else if !s.prefs.statistics || s.data.weekly == nil {
                remove(.week)
            }
        }

        guard enabled.contains(.tip) else { return }
        let pending = defaults.object(forKey: "alerts.tipDue") as? Date
        if let due = pending, due <= now {
            tipDone = true
            defaults.set(true, forKey: "alerts.tipDone")
            cancel(.tip, delivered: true)
        } else if s.connected && s.prefs.statistics && (s.data.weekly?.dictations ?? 0) >= 10 && !tipDone {
            let due = pending ?? now.addingTimeInterval(86400)
            defaults.set(due, forKey: "alerts.tipDue")
            schedule(.tip, due, s.t("Turn an idea into a message"),
                     s.t("Try Compose. Describe what you want to say and the tone you want."))
        } else {
            defaults.removeObject(forKey: "alerts.tipDue")
            remove(.tip)
        }
    }
}

final class AlertDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate {
    func application(_ application: UIApplication,
                     didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        UNUserNotificationCenter.current().delegate = self
        return true
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification,
                                withCompletionHandler completion: @escaping (UNNotificationPresentationOptions) -> Void) {
        completion([.list])
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse,
                                withCompletionHandler completion: @escaping () -> Void) {
        let id = response.notification.request.identifier
        Task { @MainActor in
            defer { completion() }
            let s = Studio.shared
            guard let kind = LocalAlert(rawValue: id), !s.blocked, !s.busy, !s.presenting else { return }
            switch kind {
            case .setup:
                if !s.connected { s.tab = .record; s.sheet = .provider }
            case .week: s.tab = .settings
            case .tip:
                if s.connected { s.tab = .record; s.mode = .compose }
            }
        }
    }
}
