import SwiftUI
import SesleCore

@main struct SesleApp: App {
    @UIApplicationDelegateAdaptor(AlertDelegate.self) private var alertDelegate
    @StateObject private var studio = Studio.shared
    @Environment(\.scenePhase) private var phase
    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(studio)
                .environment(\.locale, Locale(identifier: studio.prefs.interface))
                .tint(.fern)
                .onOpenURL { url in
                    if url.isFileURL, url.pathExtension.lowercased() == "seslecopy", !studio.busy, !studio.blocked, !studio.presenting {
                        studio.incomingCopy = url
                        studio.sheet = .transfer
                        return
                    }
                    guard url.absoluteString == "sesle://note", !studio.busy, !studio.presenting, !studio.blocked else { return }
                    // Opening a widget creates a blank draft. A separate tap starts recording.
                    studio.newNote = ""
                    studio.sheet = .note
                }
                .onChange(of: phase, initial: true) { _, state in
                    if state == .active {
                        studio.foreground()
                        LocalAlerts.shared.foreground(studio)
                        Task { await DailyUpdates.shared.check() }
                    } else if state == .background {
                        Task { await DailyUpdates.shared.schedule() }
                    }
                }
                .onReceive(NotificationCenter.default.publisher(for: UIApplication.protectedDataDidBecomeAvailableNotification)) { _ in
                    studio.foreground()
                }
        }
        .backgroundTask(.appRefresh(DailyUpdates.identifier)) {
            await DailyUpdates.shared.check()
            await DailyUpdates.shared.schedule()
        }
    }
}

struct RootView: View {
    @EnvironmentObject var s: Studio
    var body: some View {
        Group {
            if s.blocked {
                ContentUnavailableView {
                    Label(s.t("Library locked"), systemImage: "lock.fill")
                } description: {
                    Text(s.t("Unlock your device and retry. Your saved data has not been replaced."))
                } actions: { Button(s.t("Try again")) { s.load() } }
            } else {
                TabView(selection: $s.tab) {
                    StudioView()
                        .tabItem { Label(s.t("Voice"), systemImage: "waveform") }.tag(Studio.Tab.record)
                    LibraryView()
                        .tabItem { Label(s.t("Library"), systemImage: "books.vertical") }.tag(Studio.Tab.library)
                    SettingsView()
                        .tabItem { Label(s.t("Settings"), systemImage: "gearshape") }.tag(Studio.Tab.settings)
                }
                .onChange(of: s.tab) { _, _ in
                    if s.busy && !s.inNote && !s.syncing { s.tab = .record }
                }
                .sheet(item: $s.sheet) { route in
                    NavigationStack {
                        Group {
                            switch route {
                            case .alerts: AlertOptions()
                            case .provider: ConnectionView()
                            case .keyboard: KeyboardHelp()
                            case .language: LanguageView()
                            case .note: NoteView(original: nil, seed: s.newNote)
                            case .styles: StyleView()
                            case .dictionary: PhraseView(snippets: false)
                            case .snippets: PhraseView(snippets: true)
                            case .sync: FileSyncView()
                            case .transfer: TransferView()
                            }
                        }
                        .toolbar {
                            if route != .note {
                                ToolbarItem(placement: .cancellationAction) {
                                    Button(s.t("Done")) { s.sheet = nil }.disabled(s.syncing)
                                }
                            }
                        }
                    }
                    .interactiveDismissDisabled(route == .note || s.syncing)
                    .studioFeedback()
                }
            }
        }
        .studioFeedback(primary: true)
    }
}

private struct Feedback: ViewModifier {
    @EnvironmentObject var s: Studio
    @Environment(\.scenePhase) private var phase
    let primary: Bool
    func body(content: Content) -> some View {
        content
            .overlay(alignment: .top) {
                if let notice = s.notice {
                    Text(notice).font(.subheadline.bold()).padding(.horizontal, 18).padding(.vertical, 12)
                        .background(.thickMaterial, in: Capsule()).padding().allowsHitTesting(false)
                }
            }
            .overlay {
                if phase != .active { Color.canvas.ignoresSafeArea().overlay(BrandMark(size: 62)) }
            }
            .alert("Sesle", isPresented: Binding(get: {
                s.message != nil && (!primary || !s.presenting)
            }, set: { if !$0 { s.message = nil } })) {
                Button(s.t("OK"), role: .cancel) {}
            } message: { Text(s.message ?? "") }
    }
}

extension View {
    func studioFeedback(primary: Bool = false) -> some View { modifier(Feedback(primary: primary)) }
    func panel() -> some View {
        padding(20).frame(maxWidth: .infinity, alignment: .leading)
            .background(Color.card, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 24).stroke(Color.secondary.opacity(0.10)))
    }
}

extension Color {
    private static func theme(_ light: Int, _ dark: Int) -> Color {
        Color(uiColor: UIColor { traits in
            let hex = traits.userInterfaceStyle == .dark ? dark : light
            return UIColor(red: CGFloat(hex >> 16) / 255, green: CGFloat((hex >> 8) & 255) / 255,
                           blue: CGFloat(hex & 255) / 255, alpha: 1)
        })
    }
    static let canvas = theme(0xF4F7F3, 0x0A1717)
    static let card = theme(0xFFFFFF, 0x142727)
    static let pine = theme(0x102F2C, 0x102F2C)
    static let pen = theme(0x102F2C, 0xEDF9F2)
    static let fern = theme(0x17664C, 0x8CE0BE)
    static let leaf = theme(0xDBF3E8, 0x20423A)
    static let coral = theme(0xFF9879, 0xFFA88F)
    static let ember = theme(0xA93821, 0xFFB39A)
}

struct BrandMark: View {
    let size: CGFloat
    var body: some View {
        Image("Brand").resizable().frame(width: size, height: size)
            .clipShape(RoundedRectangle(cornerRadius: size * 0.28, style: .continuous))
            .accessibilityHidden(true)
    }
}

struct ActionStyle: ButtonStyle {
    var prominent = true
    @Environment(\.isEnabled) var enabled
    func makeBody(configuration: Configuration) -> some View {
        configuration.label.font(.body.weight(.semibold)).multilineTextAlignment(.center)
            .padding(.horizontal, 12).padding(.vertical, 10).frame(maxWidth: .infinity, minHeight: 50)
            .foregroundStyle(prominent ? Color.canvas : Color.fern)
            .background(prominent ? Color.pen : Color.leaf, in: RoundedRectangle(cornerRadius: 16))
            .opacity(!enabled ? 0.38 : configuration.isPressed ? 0.72 : 1)
    }
}

extension Mode {
    var label: String {
        switch self { case .dictate: return "Dictate"; case .compose: return "Compose"; case .meeting: return "Meeting" }
    }
    var symbol: String {
        switch self { case .dictate: return "waveform"; case .compose: return "sparkles"; case .meeting: return "person.2.fill" }
    }
}
