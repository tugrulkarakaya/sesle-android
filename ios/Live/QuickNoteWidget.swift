import SwiftUI
import WidgetKit

private struct NoteLink: TimelineEntry {
    let date = Date()
}

private struct NoteTimeline: TimelineProvider {
    func placeholder(in context: Context) -> NoteLink { NoteLink() }
    func getSnapshot(in context: Context, completion: @escaping (NoteLink) -> Void) { completion(NoteLink()) }
    func getTimeline(in context: Context, completion: @escaping (Timeline<NoteLink>) -> Void) {
        completion(Timeline(entries: [NoteLink()], policy: .never))
    }
}

private struct NoteShortcut: View {
    @Environment(\.widgetFamily) private var family
    var body: some View {
        Group {
            if family == .accessoryCircular {
                Image(systemName: "square.and.pencil").font(.title2)
                    .accessibilityLabel(Text("New voice note"))
            } else {
                VStack(alignment: .leading, spacing: 8) {
                    Image(systemName: "square.and.pencil").font(.title2.bold())
                        .frame(width: 42, height: 42)
                        .foregroundStyle(.black).background(Color(red: 1, green: 0.60, blue: 0.47), in: Circle())
                    Spacer(minLength: 0)
                    Text("Sesle").font(.caption.bold()).opacity(0.75)
                    Text("New voice note").font(.headline).minimumScaleFactor(0.75)
                }.foregroundStyle(.white).frame(maxWidth: .infinity, alignment: .leading)
            }
        }
        .widgetURL(URL(string: "sesle://note"))
        .containerBackground(for: .widget) { Color(red: 0.06, green: 0.18, blue: 0.17) }
    }
}

struct QuickNoteWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "Sesle.NewNote", provider: NoteTimeline()) { _ in NoteShortcut() }
            .configurationDisplayName("New voice note")
            .description("Save a thought using your voice or the system keyboard.")
            .supportedFamilies([.systemSmall, .accessoryCircular])
    }
}
