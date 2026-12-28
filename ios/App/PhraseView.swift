import SwiftUI
import UniformTypeIdentifiers
import SesleCore

private struct PhraseFile: FileDocument {
    static let readableContentTypes: [UTType] = [.json]
    let data: Data
    init(data: Data) { self.data = data }
    init(configuration: ReadConfiguration) throws {
        guard let data = configuration.file.regularFileContents else { throw LibraryError.invalidData }
        self.data = data
    }
    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper {
        FileWrapper(regularFileWithContents: data)
    }
}

struct PhraseView: View {
    @EnvironmentObject var s: Studio
    let snippets: Bool
    @State private var query = ""
    @State private var sample = ""
    @State private var preview = ""
    @State private var editing: Entry?
    @State private var exportWarning = false
    @State private var importing = false
    @State private var exporting = false
    @State private var document: PhraseFile?
    @State private var review: LibraryImport?
    @State private var reviewing = false

    private struct Entry: Identifiable {
        let id = UUID()
        let item: LibraryPhrase?
    }

    var body: some View {
        List {
            Section {
                Button { editing = Entry(item: nil) } label: {
                    Label(snippets ? s.t("Add snippet") : s.t("Add spelling"), systemImage: "plus.circle.fill")
                }
                DisclosureGroup(s.t("Try it here")) {
                    TextField(s.t("Type a test phrase"), text: $sample, axis: .vertical)
                        .autocorrectionDisabled().textInputAutocapitalization(.never).lineLimit(1...5)
                    if !sample.isEmpty {
                        Text(preview).textSelection(.enabled).foregroundStyle(Color.fern)
                    }
                    Text(s.t("This preview runs on your device using the selected speech language."))
                        .font(.footnote).foregroundStyle(.secondary)
                }
            } footer: {
                Text(snippets
                     ? s.t("Expand a short spoken phrase into a longer message.")
                     : s.t("Save the correct spelling of a name or term. Add an alternate spelling if dictation often gets it wrong."))
            }
            Section {
                let results = s.data.library.search(snippets: snippets, query: query)
                if results.isEmpty {
                    Text(query.isEmpty ? s.t("No entries yet") : s.t("No results")).foregroundStyle(.secondary)
                }
                ForEach(results, id: \.self) { entry in
                    Button { editing = Entry(item: entry) } label: {
                        HStack {
                            VStack(alignment: .leading, spacing: 4) {
                                Text(snippets ? entry.trigger : entry.value).font(.headline)
                                if snippets || entry.trigger != entry.value {
                                    Text(snippets ? entry.value : entry.trigger)
                                        .font(.subheadline).lineLimit(2).foregroundStyle(.secondary)
                                }
                            }
                            Spacer()
                            Image(systemName: "chevron.right").foregroundStyle(.secondary)
                        }.multilineTextAlignment(.leading).foregroundStyle(Color.pen)
                    }
                }
            }
            Section {
                Button { importing = true } label: {
                    Label(s.t("Import JSON"), systemImage: "square.and.arrow.down")
                }
                Button { exportWarning = true } label: {
                    Label(s.t("Export JSON"), systemImage: "square.and.arrow.up")
                }.disabled(s.data.library.phrases.isEmpty)
            } footer: { Text(s.t("JSON transfers include both dictionary entries and snippets.")) }
        }
        .scrollContentBackground(.hidden).background(Color.canvas)
        .navigationTitle(snippets ? s.t("Snippets") : s.t("Dictionary"))
        .searchable(text: $query, prompt: s.t("Search"))
        .disabled(s.busy || s.blocked)
        .task(id: sample) { await updatePreview() }
        .onChange(of: s.data.library.phrases) { _, _ in
            query = ""
            sample = ""
            preview = ""
        }
        .sheet(item: $editing) { entry in
            NavigationStack { PhraseEditor(snippets: snippets, original: entry.item) }
                .interactiveDismissDisabled()
        }
        .sheet(isPresented: $reviewing) {
            if let review {
                NavigationStack { importReview(review) }.studioFeedback()
            }
        }
        .confirmationDialog(s.t("Export unencrypted text?"), isPresented: $exportWarning, titleVisibility: .visible) {
            Button(s.t("Export JSON")) { prepareExport() }
            Button(s.t("Cancel"), role: .cancel) {}
        } message: {
            Text(s.t("Anyone with this file can read every dictionary entry and snippet. Notes are excluded."))
        }
        .fileImporter(isPresented: $importing, allowedContentTypes: [.json]) { result in
            switch result {
            case .success(let url): prepareImport(url)
            case .failure(let error): fileError(error)
            }
        }
        .fileExporter(isPresented: $exporting, document: document, contentType: .json,
                      defaultFilename: "Sesle.json") { result in
            document = nil
            switch result {
            case .success: s.flash(s.t("Export complete"))
            case .failure(let error): fileError(error)
            }
        }
    }

    private func updatePreview() async {
        guard !sample.isEmpty else { return }
        let text = String(sample.prefix(500)), local = s.data.library, turkish = s.prefs.language == "tr"
        try? await Task.sleep(for: .milliseconds(120))
        guard !Task.isCancelled else { return }
        let output = await Task.detached { local.expand(text, turkish: turkish) }.value
        if !Task.isCancelled { preview = output }
    }

    private func importReview(_ planned: LibraryImport) -> some View {
        List {
            Section {
                LabeledContent(s.t("New entries"), value: planned.additions.count, format: .number)
                LabeledContent(s.t("Skipped"), value: planned.skipped, format: .number)
            } footer: { Text(s.t("Conflicts and entries over the limit are skipped. Existing entries stay unchanged.")) }
            ForEach(planned.additions, id: \.self) { item in
                VStack(alignment: .leading, spacing: 5) {
                    Text(item.trigger).font(.headline)
                    Text(item.value).foregroundStyle(.secondary)
                }
            }
        }
        .navigationTitle(s.t("Review import"))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .cancellationAction) {
                Button(s.t("Cancel")) { reviewing = false }
            }
            ToolbarItem(placement: .confirmationAction) {
                Button(s.t("Import")) {
                    if s.update({ state in
                        guard state.library.phrases == planned.original else { throw LibraryError.changedFile }
                        state.library.phrases.insert(contentsOf: planned.additions, at: 0)
                        try state.library.validate()
                    }) {
                        reviewing = false
                        s.flash(s.t("Import complete"))
                    }
                }.disabled(planned.additions.isEmpty || s.busy || s.blocked)
            }
        }
    }

    private func prepareImport(_ url: URL) {
        guard !s.busy, !s.blocked else { return }
        let local = s.data.library
        s.syncing = true
        Task {
            defer { s.syncing = false }
            do {
                review = try await Task.detached {
                    try local.previewImport(SyncFiles.readPhrases(url))
                }.value
                reviewing = true
            } catch { fileError(error) }
        }
    }

    private func prepareExport() {
        let local = s.data.library
        guard !s.busy, !s.blocked else { return }
        s.syncing = true
        Task {
            defer { s.syncing = false }
            do {
                let data = try await Task.detached { try local.phraseExport() }.value
                document = PhraseFile(data: data)
                exporting = true
            } catch { fileError(error) }
        }
    }

    private func fileError(_ error: Error) {
        if (error as? CocoaError)?.code == .userCancelled { return }
        if let issue = error as? LibraryError { s.report(issue) }
        else { s.message = s.t("Check file access and select a valid Sesle JSON file.") }
    }
}

private struct PhraseEditor: View {
    @EnvironmentObject var s: Studio
    @Environment(\.dismiss) private var dismiss
    let snippets: Bool
    let original: LibraryPhrase?
    @State private var first: String
    @State private var second: String
    @State private var deleting = false
    @State private var problem: String?

    init(snippets: Bool, original: LibraryPhrase?) {
        self.snippets = snippets
        self.original = original
        _first = State(initialValue: snippets ? original?.trigger ?? "" : original?.value ?? "")
        let alias = original?.trigger == original?.value ? "" : original?.trigger ?? ""
        _second = State(initialValue: snippets ? original?.value ?? "" : alias)
    }

    var body: some View {
        Form {
            Section {
                TextField(snippets ? s.t("Spoken shortcut") : s.t("Correct spelling"), text: $first)
                    .autocorrectionDisabled().textInputAutocapitalization(.never)
                TextField(snippets ? s.t("Full message") : s.t("Alternate spelling (optional)"), text: $second,
                          axis: .vertical)
                    .lineLimit(1...10).autocorrectionDisabled().textInputAutocapitalization(.never)
            } footer: {
                Text(snippets
                    ? s.t("Example: “my signature” becomes your name and job title. Shortcuts allow 60 characters and messages allow 4,000.")
                    : s.t("Example: save “Groq” with “grok” as the alternate spelling. Each field allows 60 characters."))
            }
            if let problem { Text(problem).foregroundStyle(Color.ember) }
            if original != nil { Button(s.t("Delete"), role: .destructive) { deleting = true } }
        }
        .navigationTitle(snippets ? s.t("Snippet") : s.t("Dictionary entry"))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .cancellationAction) { Button(s.t("Cancel")) { dismiss() } }
            ToolbarItem(placement: .confirmationAction) {
                Button(s.t("Save")) { save(removing: false) }
                    .disabled(s.busy || s.blocked || first.isEmpty || (snippets && second.isEmpty))
            }
        }
        .confirmationDialog(s.t("Delete this item?"), isPresented: $deleting, titleVisibility: .visible) {
            Button(s.t("Delete"), role: .destructive) { save(removing: true) }
            Button(s.t("Cancel"), role: .cancel) {}
        }
    }

    private func save(removing: Bool) {
        guard !s.busy, !s.blocked else { return }
        var state = s.data
        do {
            if let original {
                guard let i = state.library.phrases.firstIndex(of: original) else { throw LibraryError.changedFile }
                state.library.phrases.remove(at: i)
            }
            if !removing {
                let a = first.trimmingCharacters(in: .whitespacesAndNewlines)
                let b = second.trimmingCharacters(in: .whitespacesAndNewlines)
                let item = LibraryPhrase(trigger: snippets || b.isEmpty ? a : b, value: snippets ? b : a, snippet: snippets)
                state.library.phrases.insert(item, at: 0)
            }
            try state.library.validate()
            guard s.save(state) else { throw LibraryError.access }
            dismiss()
        } catch { problem = s.t(error.localizedDescription) }
    }
}
