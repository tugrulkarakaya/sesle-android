import SwiftUI
import SesleCore

struct LibraryView: View {
    @EnvironmentObject var s: Studio
    @State private var page = 0
    @State private var query = ""
    @State private var note: LibraryNote?
    @State private var meeting: Meeting?
    @State private var remove: Removal?
    @State private var reading: SavedText?
    private enum Removal { case note(LibraryNote), meeting(Meeting), history(SavedText) }
    private var notes: [LibraryNote] {
        s.data.library.notes.filter { matches($0.text) }.sorted {
            $0.pinned == $1.pinned ? $0.time > $1.time : $0.pinned
        }
    }
    private var sessions: [Meeting] {
        s.data.meetings.filter { matches($0.title) || matches($0.transcript) || matches($0.summary) }
    }
    private var past: [SavedText] { s.data.history.filter { matches($0.text) } }
    private func matches(_ text: String) -> Bool { query.isEmpty || text.localizedCaseInsensitiveContains(query) }
    var body: some View {
        NavigationStack {
            List {
                Picker(s.t("Library"), selection: $page) {
                    Text(s.t("Notes")).tag(0)
                    Text(s.t("Meetings")).tag(1)
                    Text(s.t("History")).tag(2)
                }.pickerStyle(.segmented).listRowBackground(Color.clear).listRowInsets(EdgeInsets())
                switch page {
                case 0: noteRows
                case 1: meetingRows
                default: historyRows
                }
            }
            .scrollContentBackground(.hidden).background(Color.canvas)
            .navigationTitle(s.t("Library")).searchable(text: $query, prompt: s.t("Search"))
            .toolbar {
                ToolbarItem(placement: .primaryAction) {
                    Button { s.newNote = ""; s.sheet = .note } label: { Image(systemName: "square.and.pencil") }
                        .accessibilityLabel(s.t("New note"))
                }
            }
            .confirmationDialog(s.t("Delete this item?"), isPresented: Binding(
                get: { remove != nil }, set: { if !$0 { remove = nil } }
            ), presenting: remove) { item in
                Button(s.t("Delete"), role: .destructive) {
                    s.update { state in
                        switch item {
                        case .note(let note): state.library.notes.removeAll { $0 == note }
                        case .meeting(let meeting): state.meetings.removeAll { $0.id == meeting.id }
                        case .history(let entry): state.history.removeAll { $0.id == entry.id }
                        }
                    }
                }
                Button(s.t("Cancel"), role: .cancel) {}
            }
            .sheet(item: $note) { item in
                NavigationStack { NoteView(original: item, seed: item.text) }.studioFeedback()
                    .interactiveDismissDisabled()
            }
            .sheet(item: $meeting) { entry in
                NavigationStack {
                    MeetingView(id: entry.id).toolbar {
                        ToolbarItem(placement: .confirmationAction) { Button(s.t("Done")) { meeting = nil } }
                    }
                }.studioFeedback()
            }
            .sheet(item: $reading) { entry in
                NavigationStack {
                    ScrollView {
                        VStack(alignment: .leading, spacing: 22) {
                            Text(entry.text).textSelection(.enabled).lineSpacing(4)
                            Button(s.t("Copy")) { s.copy(entry.text) }.buttonStyle(ActionStyle())
                            ShareLink(item: entry.text)
                        }.padding(20)
                    }.navigationTitle(s.t("History")).navigationBarTitleDisplayMode(.inline)
                        .toolbar { Button(s.t("Done")) { reading = nil } }
                }.studioFeedback()
            }
            .onChange(of: note != nil || meeting != nil || reading != nil, initial: true) { _, presented in
                s.librarySheet = presented
            }
            .onChange(of: s.latestMeeting, initial: true) { _, id in
                if let id, let item = s.data.meetings.first(where: { $0.id == id }) {
                    page = 1
                    meeting = item
                    s.latestMeeting = nil
                }
            }
        }
    }

    @ViewBuilder private var noteRows: some View {
        if notes.isEmpty {
            empty("note.text", "No notes yet", "New note") { s.newNote = ""; s.sheet = .note }
        }
        ForEach(notes) { item in
            row(text: item.text, date: Date(timeIntervalSince1970: Double(item.time) / 1000),
                pin: item.pinned, open: { note = item })
                .swipeActions(edge: .leading) {
                    Button {
                        s.update { state in
                            guard let i = state.library.notes.firstIndex(of: item) else { throw LibraryError.changedFile }
                            state.library.notes[i].pinned.toggle()
                            state.library.notes[i].time = Int64(Date().timeIntervalSince1970 * 1000)
                        }
                    } label: { Label(s.t(item.pinned ? "Unpin" : "Pin"), systemImage: "pin") }.tint(.orange)
                }
                .swipeActions { Button(s.t("Delete"), role: .destructive) { remove = .note(item) } }
        }
    }
    @ViewBuilder private var meetingRows: some View {
        if sessions.isEmpty {
            empty("person.2", "No meetings yet", "New meeting") {
                s.mode = .meeting; s.tab = .record
            }
        }
        ForEach(sessions) { item in
            Button { meeting = item } label: {
                VStack(alignment: .leading, spacing: 7) {
                    Text(item.title).font(.headline).lineLimit(2)
                    Text(item.summary.isEmpty ? item.transcript : item.summary).lineLimit(2).foregroundStyle(.secondary)
                    Text(item.date, style: .date).font(.caption).foregroundStyle(.secondary)
                }.frame(maxWidth: .infinity, alignment: .leading).padding(.vertical, 6)
            }.buttonStyle(.plain)
                .swipeActions { Button(s.t("Delete"), role: .destructive) { remove = .meeting(item) } }
        }
    }
    @ViewBuilder private var historyRows: some View {
        if !s.prefs.history {
            empty("clock", "History is off", "Enable history") { s.update { $0.preferences.history = true } }
        } else {
            Section {
                if past.isEmpty { empty("clock", "No dictations yet", "Dictate") { s.mode = .dictate; s.tab = .record } }
                ForEach(past) { item in
                    row(text: item.text, date: item.date, pin: false, open: { reading = item })
                        .swipeActions { Button(s.t("Delete"), role: .destructive) { remove = .history(item) } }
                }
            } footer: { Text(s.t("Up to 30 dictations for 7 days. Compose and note recordings stay out of history.")) }
        }
    }
    private func empty(_ symbol: String, _ title: String, _ action: String, tap: @escaping () -> Void) -> some View {
        ContentUnavailableView {
            Label(s.t(query.isEmpty ? title : "No results"), systemImage: symbol)
        } actions: {
            if query.isEmpty { Button(s.t(action), action: tap).buttonStyle(.bordered) }
        }.listRowBackground(Color.clear)
    }
    private func row(text: String, date: Date, pin: Bool, open: @escaping () -> Void) -> some View {
        HStack(spacing: 14) {
            Button(action: open) {
                VStack(alignment: .leading, spacing: 8) {
                    Text(text).lineLimit(3).multilineTextAlignment(.leading)
                    HStack {
                        if pin { Image(systemName: "pin.fill").foregroundStyle(Color.fern) }
                        Text(date.formatted(date: .abbreviated, time: .shortened))
                    }.font(.caption).foregroundStyle(.secondary)
                }.frame(maxWidth: .infinity, alignment: .leading).contentShape(Rectangle())
            }.buttonStyle(.plain)
            Button { s.copy(text) } label: { Image(systemName: "doc.on.doc").frame(width: 44, height: 44) }
                .buttonStyle(.borderless).accessibilityLabel(s.t("Copy"))
        }.padding(.vertical, 6)
    }
}

struct NoteView: View {
    @EnvironmentObject var s: Studio
    @Environment(\.dismiss) private var dismiss
    let original: LibraryNote?
    @State private var text: String
    @State private var pinned: Bool
    @State private var selection: NSRange
    @State private var target: Insertion?
    @State private var discard = false
    @State private var error: String?
    init(original: LibraryNote?, seed: String) {
        self.original = original
        _text = State(initialValue: seed)
        _pinned = State(initialValue: original?.pinned ?? false)
        _selection = State(initialValue: NSRange(location: seed.utf16.count, length: 0))
    }
    private var changed: Bool { text != (original?.text ?? "") || pinned != (original?.pinned ?? false) }
    private func start(_ mode: Mode) {
        target = Insertion(source: text, selection: selection)
        error = nil
        s.begin(mode, inNote: true)
    }
    private func insert(_ value: String) {
        guard let update = target?.applying(value, to: text, selection: selection) else {
            error = s.t("Your selection changed or this note is full. Copy the result instead.")
            return
        }
        text = update.0
        selection = update.1
        s.noteResult = nil
        target = nil
    }
    var body: some View {
        VStack(spacing: 12) {
            if let error { Text(error).foregroundStyle(Color.ember).font(.callout) }
            if s.inNote && s.busy {
                ScrollView { RecordView(note: true, start: {}).padding() }
            } else if let pending = s.noteResult {
                ScrollView { ResultView(draft: pending, note: true, insert: insert).padding() }
            } else {
                NativeTextView(text: $text, selection: $selection, label: s.t("Note"))
                HStack(spacing: 10) {
                    Button { pinned.toggle() } label: {
                        Image(systemName: pinned ? "pin.fill" : "pin").frame(width: 44, height: 44)
                    }.accessibilityLabel(s.t(pinned ? "Unpin" : "Pin"))
                    Button { start(.dictate) } label: { Label(s.t("Dictate"), systemImage: "mic.fill") }.buttonStyle(ActionStyle())
                    Button { start(.compose) } label: { Image(systemName: "sparkles").frame(width: 44, height: 44) }
                        .accessibilityLabel(s.t("Compose"))
                    Button { UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil) }
                        label: { Image(systemName: "keyboard.chevron.compact.down").frame(width: 44, height: 44) }
                        .accessibilityLabel(s.t("Hide keyboard"))
                }.padding(.horizontal, 12).padding(.bottom, 8)
            }
        }
        .navigationTitle(s.t(original == nil ? "New note" : "Note"))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .cancellationAction) {
                Button(s.t("Cancel")) { if changed || s.noteResult != nil { discard = true } else { dismiss() } }
                    .disabled(s.inNote)
            }
            ToolbarItem(placement: .confirmationAction) {
                Button(s.t("Save")) {
                    let note = LibraryNote(id: original?.id ?? UUID().uuidString.lowercased(), text: text, pinned: pinned)
                    if s.update({ state in
                        if let original {
                            guard let i = state.library.notes.firstIndex(of: original) else { throw LibraryError.changedFile }
                            state.library.notes[i] = note
                        } else { state.library.notes.insert(note, at: 0) }
                        try state.library.validate()
                    }) { dismiss() }
                }.disabled(s.inNote || s.noteResult != nil || text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            }
        }
        .interactiveDismissDisabled(changed || s.inNote || s.noteResult != nil)
        .confirmationDialog(s.t("Discard changes?"), isPresented: $discard) {
            Button(s.t("Discard"), role: .destructive) { dismiss() }
            Button(s.t("Keep editing"), role: .cancel) {}
        }
        .onChange(of: s.noteResult) { _, next in
            if let result = next, result.mode == .dictate && !result.warning, let value = result.results.first {
                insert(value)
            }
        }
        .onDisappear { if s.inNote { s.cancel() }; s.noteResult = nil; s.newNote = "" }
    }
}

private struct NativeTextView: UIViewRepresentable {
    @Binding var text: String
    @Binding var selection: NSRange
    let label: String
    func makeCoordinator() -> Coordinator { Coordinator(self) }
    func makeUIView(context: Context) -> UITextView {
        let view = UITextView()
        view.font = .preferredFont(forTextStyle: .body)
        view.adjustsFontForContentSizeCategory = true
        view.textContainerInset = UIEdgeInsets(top: 12, left: 16, bottom: 24, right: 16)
        view.keyboardDismissMode = .interactive
        view.accessibilityLabel = label
        view.accessibilityIdentifier = "note.editor"
        view.delegate = context.coordinator
        return view
    }
    func updateUIView(_ view: UITextView, context: Context) {
        let coordinator = context.coordinator
        coordinator.view = self
        coordinator.updating = true
        defer { coordinator.updating = false }
        if view.text != text { view.text = text }
        if view.markedTextRange == nil, NSMaxRange(selection) <= text.utf16.count, selection != view.selectedRange {
            view.selectedRange = selection
            view.scrollRangeToVisible(selection)
        }
    }
    final class Coordinator: NSObject, UITextViewDelegate {
        var view: NativeTextView
        var updating = false
        init(_ view: NativeTextView) { self.view = view }
        func textViewDidChange(_ textView: UITextView) {
            if !updating { view.text = textView.text; view.selection = textView.selectedRange }
        }
        func textViewDidChangeSelection(_ textView: UITextView) {
            if !updating && textView.selectedRange.location != NSNotFound { view.selection = textView.selectedRange }
        }
    }
}
