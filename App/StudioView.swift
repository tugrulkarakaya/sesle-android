import SwiftUI
import NaturalLanguage
import SesleCore

struct StudioView: View {
    @EnvironmentObject var s: Studio
    @State private var consent = false
    @Environment(\.dynamicTypeSize) private var typeSize
    var body: some View {
        ScrollView {
            VStack(spacing: 22) {
                HStack(spacing: 10) {
                    BrandMark(size: 38)
                    Text("Sesle").font(.system(.title, design: .rounded, weight: .bold))
                    Spacer()
                    Button { s.sheet = .language } label: {
                        Label(s.prefs.language.isEmpty ? s.t("Auto") : s.prefs.language.uppercased(), systemImage: "globe")
                            .font(.subheadline.bold()).padding(.horizontal, 14).frame(minHeight: 44)
                            .background(Color.card, in: Capsule())
                    }.disabled(s.busy)
                }
                if let result = s.draft, !s.busy, s.mode == result.mode {
                    ResultView(draft: result, note: false, insert: nil)
                } else {
                    if !s.busy {
                        let layout = typeSize.isAccessibilitySize ? AnyLayout(VStackLayout()) : AnyLayout(HStackLayout(spacing: 5))
                        layout {
                            ForEach(Mode.allCases, id: \.self) { mode in
                                Button { s.mode = mode } label: {
                                    VStack(spacing: 7) {
                                        Image(systemName: mode.symbol).font(.title3)
                                        Text(s.t(mode.label)).font(.subheadline.weight(.semibold))
                                            .multilineTextAlignment(.center)
                                    }.padding(.vertical, 12).frame(maxWidth: .infinity)
                                        .foregroundStyle(mode == s.mode ? Color.leaf : Color.pen)
                                        .background(mode == s.mode ? Color.pen : Color.clear,
                                                    in: RoundedRectangle(cornerRadius: 18))
                                }.accessibilityAddTraits(s.mode == mode ? [.isSelected] : [])
                            }
                        }.padding(5).background(Color.card, in: RoundedRectangle(cornerRadius: 22))
                    }
                    if !s.connected && !s.busy { onboarding }
                    else {
                        RecordView(note: false) {
                            if s.mode == .meeting { consent = true }
                            else { s.begin(s.mode) }
                        }
                        if !s.busy { bottom }
                    }
                }
                if !s.busy && s.connected { WeeklyOffer() }
            }
            .foregroundStyle(Color.pen).padding(.horizontal, 20).padding(.vertical, 16)
            .frame(maxWidth: 640).frame(maxWidth: .infinity)
        }
        .scrollBounceBehavior(.basedOnSize)
        .background(Color.canvas.ignoresSafeArea())
        .alert(s.t("Everyone ready to record?"), isPresented: $consent) {
            Button(s.t("Everyone agrees. Record")) { s.begin(.meeting) }
            Button(s.t("Cancel"), role: .cancel) {}
        } message: {
            Text(s.t("Ask everyone first. Audio and the transcript go to the selected provider. Notes stay on this device."))
        }
    }
    private var onboarding: some View {
        VStack(spacing: 20) {
            Image(systemName: s.mode.symbol).font(.system(size: 44, weight: .medium))
                .frame(width: 100, height: 100).background(Color.coral, in: Circle())
                .foregroundStyle(Color.pine).padding(.top, 12)
            Text(s.t("Start dictating")).font(.title2.bold()).multilineTextAlignment(.center)
            Text(s.t("Sesle is open source. To turn your speech into text, connect a speech service with your own API key."))
                .multilineTextAlignment(.center)
            Label(s.t("Groq offers a limited free plan. You can also use an existing key."), systemImage: "key.fill")
                .font(.subheadline).foregroundStyle(Color.fern)
                .accessibilityIdentifier("setup.keyHint")
            Button(s.t("Connect a provider")) { s.sheet = .provider }.buttonStyle(ActionStyle())
            Button(s.t("Write a note without a key")) {
                s.newNote = ""
                s.sheet = .note
            }.frame(minHeight: 44)
        }.panel()
    }
    private var bottom: some View {
        VStack(spacing: 8) {
            Button { s.sheet = .provider } label: {
                HStack {
                    Image(systemName: "bolt.horizontal.circle.fill").foregroundStyle(Color.fern)
                    VStack(alignment: .leading, spacing: 4) {
                        Text(s.prefs.model.title)
                        if s.mode != .dictate || s.prefs.smart {
                            let path = s.mode == .meeting ? s.prefs.defaultWriter :
                                s.prefs.route(s.mode == .dictate ? .smart : .compose)
                            Text(s.t("Text") + " → " + path.title).font(.footnote).foregroundStyle(.secondary)
                        }
                    }.multilineTextAlignment(.leading)
                    Spacer()
                    Image(systemName: "chevron.right").foregroundStyle(.secondary)
                }.frame(minHeight: 44)
            }
            if s.mode == .dictate {
                Divider()
                Button { s.sheet = .styles } label: {
                    HStack {
                        Label(s.t("Writing style"), systemImage: "textformat")
                        Spacer()
                        Text(s.prefs.smart ? s.t(s.prefs.style) : s.t("Off")).foregroundStyle(.secondary)
                        Image(systemName: "chevron.right").foregroundStyle(.secondary)
                    }.frame(minHeight: 44)
                }
            }
            if s.mode != .meeting {
                Divider()
                Button { s.sheet = .keyboard } label: {
                    HStack {
                        Label(s.t("Use in other apps"), systemImage: "keyboard")
                        Spacer()
                        if s.prefs.keyboard { Image(systemName: "checkmark.circle.fill").foregroundStyle(Color.fern) }
                        Image(systemName: "chevron.right").foregroundStyle(.secondary)
                    }.frame(minHeight: 44)
                }
            }
        }.font(.subheadline.weight(.medium)).panel()
    }
}

struct RecordView: View {
    @EnvironmentObject var s: Studio
    let note: Bool
    let start: () -> Void
    @State private var renew = false
    private var hint: String {
        switch s.mode {
        case .dictate: return "Speak naturally. Review the text before you use it."
        case .compose: return "Describe the message and the tone. Ask for two languages in the same recording."
        case .meeting: return "Record up to one hour. Get a transcript, key points and next steps."
        }
    }
    var body: some View {
        VStack(spacing: 16) {
            if s.phase == .retry {
                Image(systemName: "waveform.badge.exclamationmark").font(.largeTitle)
                Text(s.progress).font(.headline)
                Text(s.t(s.prefs.model == .live ? "Retry with the captured transcript." : "Audio is available until you discard it or the app closes. Retrying may incur another charge."))
                    .foregroundStyle(.secondary)
                Button(s.t("Try again")) { s.finish() }.buttonStyle(ActionStyle())
                if s.canRefreshKey {
                    Button(s.t("Provider & key")) { renew = true }.frame(minHeight: 44)
                        .sheet(isPresented: $renew) {
                            NavigationStack {
                                ConnectionView().toolbar {
                                    ToolbarItem(placement: .cancellationAction) { Button(s.t("Cancel")) { renew = false } }
                                }
                            }
                        }
                }
            } else if s.phase == .processing || s.phase == .preparing {
                ProgressView().controlSize(.large).padding(.vertical, 32)
                Text(s.phase == .preparing ? s.t("Starting") : s.progress).font(.headline)
            } else {
                if !note || s.recording {
                    Text(s.recording ? s.t("Listening") : s.t("Ready when you are"))
                        .font(.system(.title2, design: .rounded, weight: .bold))
                    if s.recording {
                        Text(Duration.seconds(s.elapsed).formatted(.time(pattern: .minuteSecond)))
                            .font(.title.monospacedDigit())
                    }
                    Button {
                        if s.recording { s.finish() } else { start() }
                    } label: {
                        ZStack {
                            Circle().fill(Color.leaf)
                            Circle().stroke(Color.fern.opacity(0.18), lineWidth: 1).padding(8)
                            Circle().fill(Color.coral.opacity(0.45))
                                .scaleEffect(s.recording ? CGFloat(0.69 + 0.3 * s.level) : 0.71)
                            Circle().fill(Color.coral).scaleEffect(0.68)
                            Image(systemName: s.recording ? "stop.fill" : "mic.fill")
                                .font(.system(size: note ? 28 : 42, weight: .semibold)).foregroundStyle(Color.pine)
                        }
                        .frame(width: note ? 114 : 188, height: note ? 114 : 188)
                        .contentShape(Circle())
                    }.buttonStyle(.plain).accessibilityLabel(s.t(s.recording ? "Finish" : "Record"))
                }
                if s.recording {
                    Button(s.t("Finish")) { s.finish() }.buttonStyle(ActionStyle())
                    if s.mode == .dictate && !note {
                        Button { s.switchToCompose() } label: { Label(s.t("Switch to Compose"), systemImage: "sparkles") }
                            .frame(minHeight: 44)
                    }
                } else {
                    if s.prefs.model == .live {
                        Text(s.t("Live streams audio while you speak. Cancelling cannot recall it. Verification checks the Worker only."))
                            .foregroundStyle(Color.ember).font(.footnote)
                    }
                    Text(s.t(hint)).foregroundStyle(.secondary)
                    if s.permissionDenied {
                        Link(s.t("Open Settings"), destination: URL(string: UIApplication.openSettingsURLString)!)
                    }
                }
            }
            if s.busy {
                Button(s.t(s.phase == .retry ? "Discard recording" : "Cancel"), role: .destructive) { s.cancel() }
                    .frame(minHeight: 44)
            }
        }.multilineTextAlignment(.center).frame(maxWidth: .infinity).padding(.vertical, note ? 4 : 16)
    }
}

struct ResultView: View {
    @EnvironmentObject var s: Studio
    let draft: Draft
    let note: Bool
    let insert: ((String) -> Void)?
    @State private var index = 0
    @State private var original = false
    var text: String {
        if original, let raw = draft.original { return raw }
        return draft.results.indices.contains(index) ? draft.results[index] : draft.results.first ?? ""
    }
    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            HStack {
                Label(s.t(draft.mode.label), systemImage: draft.mode.symbol).font(.headline)
                Spacer()
                Menu {
                    ShareLink(item: text)
                    if !note {
                        Button(s.t("Save as note")) { s.newNote = text; s.sheet = .note }
                    }
                } label: { Image(systemName: "ellipsis.circle").font(.title2).frame(width: 44, height: 44) }
                    .accessibilityLabel(s.t("More"))
            }
            if draft.results.count == 2 {
                Picker(s.t("Version"), selection: $index) {
                    ForEach(draft.results.indices, id: \.self) { i in
                        let code = NLLanguageRecognizer.dominantLanguage(for: draft.results[i])?.rawValue ?? ""
                        Text("\(i + 1)  " + (Locale(identifier: s.prefs.interface).localizedString(forLanguageCode: code) ?? code)).tag(i)
                    }
                }.pickerStyle(.segmented)
            } else if draft.original != nil {
                Picker(s.t("Version"), selection: $original) {
                    Text(s.t("Edited")).tag(false)
                    Text(s.t("Original")).tag(true)
                }.pickerStyle(.segmented)
            }
            if draft.warning {
                Label(s.t("Editing failed. Check the raw transcript."), systemImage: "exclamationmark.triangle")
                    .foregroundStyle(Color.ember).font(.callout)
            }
            Text(text).font(.body).textSelection(.enabled).lineSpacing(5)
                .frame(maxWidth: .infinity, minHeight: 90, alignment: .topLeading)
            if let insert {
                Button { insert(text) } label: { Label(s.t("Insert into note"), systemImage: "text.insert") }
                    .buttonStyle(ActionStyle())
            }
            HStack {
                Button { s.copy(text) } label: { Label(s.t("Copy"), systemImage: "doc.on.doc") }.buttonStyle(ActionStyle(prominent: !note))
                if draft.results.count == 2 {
                    Button(s.t("Copy both")) { s.copy(draft.results.joined(separator: "\n\n")) }
                        .buttonStyle(ActionStyle(prominent: false))
                }
            }
            if draft.mode == .compose {
                Button { s.begin(.compose, inNote: note, revise: true) } label: {
                    Label(s.t("Revise by voice"), systemImage: "waveform")
                }.buttonStyle(ActionStyle(prominent: false))
                Text(s.t("Transcript and current draft") + " → " + s.prefs.route(.revise).title)
                    .font(.footnote).foregroundStyle(.secondary)
                if draft.previous != nil {
                    Button(s.t("Undo revision")) {
                        if note { s.noteResult?.undo() } else { s.undoDraft() }
                    }.frame(minHeight: 44)
                }
            }
            Button(s.t(note ? "Close preview" : "New recording")) {
                if note { s.noteResult = nil } else { s.draft = nil; VoiceBridge.reset() }
            }.frame(maxWidth: .infinity, minHeight: 44)
        }.panel()
        .onChange(of: draft) { _, _ in index = 0; original = false }
    }
}
