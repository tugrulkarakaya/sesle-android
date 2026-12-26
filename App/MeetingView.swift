import SwiftUI
import SesleCore

@MainActor
struct MeetingView: View {
    let id: UUID
    @EnvironmentObject var s: Studio
    @Environment(\.dynamicTypeSize) private var typeSize
    @FocusState private var typing: Bool

    private enum Page: Hashable { case summary, transcript, ask }
    private struct Answer {
        let question: String
        let text: String
    }

    @State private var page = Page.summary
    @State private var editingTitle = false
    @State private var title = ""
    @State private var confirmSummary = false
    @State private var question = ""
    @State private var answer: Answer?
    @State private var savedNoteID: String?
    @State private var request: Task<Void, Never>?
    @State private var token = UUID()
    @State private var errorText: String?

    private var meeting: Meeting? { s.data.meetings.first { $0.id == id } }
    private var running: Bool { request != nil }
    private var cleanTitle: String { title.trimmingCharacters(in: .whitespacesAndNewlines) }
    private var cleanQuestion: String { question.trimmingCharacters(in: .whitespacesAndNewlines) }
    private var provider: String { s.prefs.model.isWorker ? "Cloudflare Workers AI" : s.prefs.model.provider }

    var body: some View {
        Group {
            if let item = meeting {
                VStack(spacing: 0) {
                    heading(item)
                    if typeSize.isAccessibilitySize {
                        pages.pickerStyle(.menu)
                    } else {
                        pages.pickerStyle(.segmented)
                            .padding(.horizontal, 20)
                    }
                    ScrollView {
                        VStack(alignment: .leading, spacing: 18) {
                            if let errorText {
                                Label(errorText, systemImage: "exclamationmark.triangle")
                                    .font(.callout)
                                    .foregroundStyle(Color.ember)
                            }
                            if running {
                                HStack {
                                    ProgressView()
                                    Text(page == .ask ? s.t("Finding an answer") : s.t("Preparing notes"))
                                    Spacer()
                                    Button(s.t("Cancel")) { cancelRequest() }
                                }
                                .font(.callout)
                            }
                            switch page {
                            case .summary: summary(item)
                            case .transcript: reading(item.transcript)
                            case .ask: questions(item)
                            }
                        }
                        .padding(20)
                    }
                    .id(page)
                    .scrollDismissesKeyboard(.interactively)
                }
            } else {
                ContentUnavailableView(s.t("Meeting unavailable"), systemImage: "doc.questionmark")
            }
        }
        .frame(maxWidth: 680)
        .frame(maxWidth: .infinity)
        .background(Color.canvas.ignoresSafeArea())
        .navigationTitle(s.t("Meeting"))
        .navigationBarTitleDisplayMode(.inline)
        .alert(s.t("Rename meeting"), isPresented: $editingTitle) {
            TextField(s.t("Meeting title"), text: $title)
            Button(s.t("Cancel"), role: .cancel) {}
            Button(s.t("Save")) { rename() }
                .disabled(cleanTitle.isEmpty || cleanTitle.count > 120)
        } message: {
            Text(s.t("Use up to 120 characters."))
        }
        .confirmationDialog(s.t("Replace this summary?"), isPresented: $confirmSummary, titleVisibility: .visible) {
            Button(s.t("Generate again")) {
                if let meeting { run(meeting, asking: nil) }
            }
            Button(s.t("Cancel"), role: .cancel) {}
        } message: {
            Text(s.t("This sends the transcript to the selected editor.") + "\n" + provider)
        }
        .onChange(of: page) { _, _ in typing = false; errorText = nil }
        .onChange(of: id) { _, _ in
            cancelRequest()
            page = .summary
            answer = nil
            question = ""
            savedNoteID = nil
            errorText = nil
        }
        .onDisappear { cancelRequest() }
    }

    private func heading(_ item: Meeting) -> some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 4) {
                Text(verbatim: item.title)
                    .font(.system(.title3, design: .rounded, weight: .semibold))
                    .foregroundStyle(Color.pen)
                    .lineLimit(2)
                    .accessibilityAddTraits(.isHeader)
                Text(item.date.formatted(date: .abbreviated, time: .shortened))
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
            Spacer(minLength: 0)
            Button {
                title = item.title
                editingTitle = true
            } label: {
                Image(systemName: "pencil")
                    .frame(width: 44, height: 44)
                    .background(Color.card, in: Circle())
            }
            .accessibilityLabel(s.t("Rename meeting"))
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 14)
    }

    private var pages: some View {
        Picker(s.t("Meeting view"), selection: $page) {
            Text(s.t("Summary")).tag(Page.summary)
            Text(s.t("Transcript")).tag(Page.transcript)
            Text(s.t("Ask")).tag(Page.ask)
        }
        .disabled(running)
    }

    private func reading(_ text: String) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: 24) {
                Button { s.copy(text) } label: {
                    Label(s.t("Copy"), systemImage: "doc.on.doc").frame(minHeight: 44)
                }
                ShareLink(item: text) {
                    Label(s.t("Share"), systemImage: "square.and.arrow.up").frame(minHeight: 44)
                }
            }
            .font(.subheadline.weight(.medium))
            Divider()
            Text(verbatim: text)
                .foregroundStyle(Color.pen)
                .lineSpacing(4)
                .textSelection(.enabled)
                .fixedSize(horizontal: false, vertical: true)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 18)
        .padding(.top, 4)
        .padding(.bottom, 20)
        .background(Color.card, in: RoundedRectangle(cornerRadius: 18))
    }

    @ViewBuilder private func summary(_ item: Meeting) -> some View {
        if item.summary.isEmpty {
            if !running {
                Label(s.t("Your transcript is saved."), systemImage: "checkmark.circle")
                    .font(.headline)
                Text(s.t("This sends the transcript to the selected editor.") + "\n" + provider)
                    .foregroundStyle(.secondary)
                Button { run(item, asking: nil) } label: {
                    Label(s.t("Generate summary"), systemImage: "sparkles")
                }
                .buttonStyle(ActionStyle())
                .disabled(s.busy)
            }
        } else {
            let saved = s.data.library.notes.contains { $0.id == savedNoteID && $0.text == item.summary }
            reading(item.summary)
            Button { saveSummary(item) } label: {
                Label(saved ? s.t("Saved to Notes") : s.t("Save summary as note"),
                      systemImage: saved ? "checkmark" : "square.and.pencil")
                    .frame(maxWidth: .infinity)
            }
            .buttonStyle(ActionStyle(prominent: false))
            .disabled(saved || running || s.busy)
            if s.data.link != nil {
                Text(s.t("Saved notes are included in file sync."))
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
            Button { confirmSummary = true } label: {
                Label(s.t("Generate again"), systemImage: "arrow.clockwise")
            }
            .disabled(running || s.busy)
        }
    }

    @ViewBuilder private func questions(_ item: Meeting) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            TextField(s.t("Ask about this meeting"), text: $question, axis: .vertical)
                .lineLimit(2...5)
                .focused($typing)
                .disabled(running)
            Divider()
            HStack {
                Text(verbatim: provider)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                Spacer()
                Button { run(item, asking: cleanQuestion) } label: {
                    Label(s.t("Ask"), systemImage: "arrow.up")
                }
                .buttonStyle(.borderedProminent)
                .controlSize(.large)
                .disabled(cleanQuestion.isEmpty || cleanQuestion.utf16.count > 2048 || running || s.busy)
            }
        }
        .panel()
        if cleanQuestion.utf16.count > 2048 {
            Text(s.t("Shorten your question to continue.")).foregroundStyle(.secondary)
        }
        Text(s.t("Each question sends this transcript and your question to the selected editor. Check answers against the transcript."))
            .font(.footnote)
            .foregroundStyle(.secondary)
        if let answer {
            Text(verbatim: answer.question).font(.headline)
            reading(answer.text)
        }
    }

    private func rename() {
        let name = cleanTitle
        guard !name.isEmpty, name.count <= 120, let index = s.data.meetings.firstIndex(where: { $0.id == id }) else { return }
        s.update { $0.meetings[index].title = name }
    }

    private func saveSummary(_ item: Meeting) {
        guard !item.summary.isEmpty, !s.busy, !running else { return }
        let note = LibraryNote(text: item.summary)
        if s.update({ state in
            state.library.notes.insert(note, at: 0)
            try state.library.validate()
        }) { savedNoteID = note.id }
    }

    private func cancelRequest() {
        token = UUID()
        request?.cancel()
        request = nil
    }

    private func run(_ item: Meeting, asking query: String?) {
        guard !running, !s.busy, !s.blocked else { return }
        typing = false
        errorText = nil
        let settings = s.prefs
        let current = UUID()
        token = current
        request = Task { @MainActor in
            defer { if token == current { request = nil } }
            do {
                try Task.checkCancellation()
                let client = try settings.client()
                let output: String
                if let query {
                    output = try await client.ask(question: query, transcript: item.transcript)
                } else {
                    output = try await client.summarize(transcript: item.transcript)
                }
                try Task.checkCancellation()
                guard current == token, settings.account == s.prefs.account,
                      settings.model == s.prefs.model, settings.editorID == s.prefs.editorID,
                      let index = s.data.meetings.firstIndex(where: { $0.id == item.id }),
                      s.data.meetings[index].transcript == item.transcript else { return }
                if let query {
                    answer = Answer(question: query, text: output)
                    question = ""
                } else if s.data.meetings[index].summary == item.summary {
                    s.update { $0.meetings[index].summary = output }
                }
            } catch is CancellationError {
                return
            } catch {
                guard current == token else { return }
                errorText = (error as? SpeechError).map { s.t($0.localizedDescription) }
                    ?? s.t("Could not finish. Check your connection and try again.")
            }
        }
    }
}
