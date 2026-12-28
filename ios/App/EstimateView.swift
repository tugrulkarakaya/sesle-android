import SwiftUI
import SesleCore

private extension MonthlyEstimate.Cost {
    func dollars(_ locale: Locale) -> String {
        let style = FloatingPointFormatStyle<Double>.Currency(code: "USD", locale: locale).precision(.fractionLength(2))
        let first = low.formatted(style)
        let last = high.formatted(style)
        return first == last ? first : first + " – " + last
    }
}

struct EstimateLink: View {
    @EnvironmentObject private var s: Studio
    @Environment(\.locale) private var locale
    let options: Preferences
    var preview: (WritingTask, WritingRoute)? = nil
    var body: some View {
        let estimate = preview.map { MonthlyEstimate(options, preview: $0.0, route: $0.1) } ?? MonthlyEstimate(options)
        Section {
            NavigationLink {
                EstimateView(options: options, estimate: estimate, preview: preview)
            } label: {
                VStack(alignment: .leading, spacing: 5) {
                    Label(s.t("Monthly example"), systemImage: "dollarsign.circle")
                    Text(estimate.total?.dollars(locale) ?? s.t("Price unknown"))
                        .font(.title3.bold().monospacedDigit()).foregroundStyle(Color.fern)
                    Text(s.t("30 minutes a day · 30 days · USD")).font(.footnote).foregroundStyle(.secondary)
                }.padding(.vertical, 4)
            }.accessibilityIdentifier("provider.estimate")
        }
    }
}

private struct EstimateView: View {
    @EnvironmentObject private var s: Studio
    @Environment(\.locale) private var locale
    let options: Preferences
    let estimate: MonthlyEstimate
    let preview: (WritingTask, WritingRoute)?

    private func route(_ task: WritingTask) -> WritingRoute {
        if let preview, preview.0 == task { return preview.1 }
        return options.route(task)
    }

    private func row(_ label: String, _ name: String, _ cost: MonthlyEstimate.Cost?) -> some View {
        VStack(alignment: .leading, spacing: 5) {
            LabeledContent(label, value: cost?.dollars(locale) ?? s.t("Price unknown"))
                .font(.body.weight(.medium).monospacedDigit())
            Text(name).font(.footnote).foregroundStyle(.secondary)
        }.padding(.vertical, 3)
    }

    var body: some View {
        Form {
            Section {
                VStack(alignment: .leading, spacing: 5) {
                    Text(estimate.total == nil ? s.t("Known costs only") : s.t("Monthly example"))
                    Text(estimate.known.high == 0 ? s.t("Price unknown") : estimate.known.dollars(locale))
                        .font(.title.bold().monospacedDigit()).foregroundStyle(Color.fern)
                        .accessibilityIdentifier("estimate.total")
                    Text(s.t("30 minutes a day · 30 days · USD")).font(.footnote).foregroundStyle(.secondary)
                }.padding(.vertical, 6)
                row(s.t("Audio"), options.model.providerTitle + " · " + options.speechID, estimate.speech)
                ForEach(WritingTask.allCases, id: \.self) { task in
                    let name = task == .smart && !options.smart ? s.t("Off") : route(task).title
                    row(s.t(task.label), name, estimate.writing[task])
                }
            } footer: {
                if let catalog = ModelCatalog.active {
                    Text(s.t("Catalog prices") + " · " + catalog.ratesDate)
                }
                Text(s.t("Illustrative rates from 26 Dec 2026. Excludes meetings, retries, taxes and account fees. Actual charges vary."))
            }
            Section(s.t("Daily assumptions")) {
                Text(s.t("50 edits at 500 input and 100 output tokens each. 5 drafts and 5 revisions at 1,500 input and 400 output tokens each."))
                if options.model.provider == "Groq" {
                    Text(s.t("Groq bills at least 10 seconds per recording. Short clips may cost more."))
                }
                if options.model.isRouter {
                    Text(s.t("OpenRouter can switch speech providers. The range reflects different provider rates."))
                }
                if estimate.workerNeuronsPerDay > 0 {
                    LabeledContent("Cloudflare", value: estimate.workerNeuronsPerDay.formatted(.number.locale(locale)
                        .precision(.fractionLength(0))) + " " + s.t("Neurons"))
                    Text(s.t("Cloudflare rows show list prices. The low total shares 10,000 free neurons per day across all tasks. The high total assumes none remain."))
                }
                if options.model.provider == "Gemini" {
                    Text(s.t("Gemini audio assumes 1,920 input and 200 output tokens per minute, plus 100 input tokens per recording for 60 recordings."))
                }
                if options.speechID == SpeechModel.geminiFlash.transcriptionID ||
                    WritingTask.allCases.contains(where: { route($0).modelID == SpeechModel.geminiFlash.editorID }) {
                    Text(s.t("Gemini 3.8 Flash ranges from the December offer to the standard rate in January 2027."))
                }
            }
        }.navigationTitle(s.t("Monthly example")).navigationBarTitleDisplayMode(.inline)
    }
}
