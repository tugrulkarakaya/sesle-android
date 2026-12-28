import ActivityKit
import AppIntents
import WidgetKit
import SwiftUI

@main struct SesleWidgets: WidgetBundle {
    var body: some Widget {
        RecordingWidget()
        QuickNoteWidget()
        if #available(iOS 18.0, *) { VoiceControl() }
    }
}

@available(iOS 18.0, *)
struct VoiceControl: ControlWidget {
    var body: some ControlWidgetConfiguration {
        StaticControlConfiguration(kind: "Sesle.VoiceControl") {
            ControlWidgetButton(action: ToggleSesle()) {
                Label("Toggle Sesle", systemImage: "waveform")
            }
        }
        .displayName("Toggle Sesle")
        .description("Start or finish dictation using your Sesle keyboard.")
    }
}

struct RecordingWidget: Widget {
    private func stop(_ id: String) -> some View {
        Button(intent: FinishSesle(token: id)) {
            Label("Finish", systemImage: "stop.fill").font(.headline)
        }.buttonStyle(.borderedProminent).tint(Color(red: 1, green: 0.59, blue: 0.47)).foregroundStyle(.black)
    }
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: RecordingAttributes.self) { context in
            HStack(spacing: 14) {
                Image(systemName: "waveform").font(.title).foregroundStyle(.orange)
                VStack(alignment: .leading) {
                    Text("Sesle").font(.headline)
                    Text(timerInterval: context.attributes.start...context.state.end, countsDown: false)
                        .monospacedDigit()
                }
                Spacer()
                if !context.isStale { stop(context.attributes.token) }
            }
            .padding(16)
            .activityBackgroundTint(Color(red: 0.06, green: 0.18, blue: 0.17))
            .foregroundStyle(.white)
        } dynamicIsland: { context in
            DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    Label("Sesle", systemImage: "waveform").foregroundStyle(.orange)
                }
                DynamicIslandExpandedRegion(.trailing) {
                    Text(timerInterval: context.attributes.start...context.state.end, countsDown: false)
                        .monospacedDigit().frame(width: 78)
                }
                DynamicIslandExpandedRegion(.bottom) {
                    if !context.isStale { stop(context.attributes.token) }
                }
            } compactLeading: {
                Image(systemName: "waveform").foregroundStyle(.orange)
            } compactTrailing: {
                Text(timerInterval: context.attributes.start...context.state.end, countsDown: false)
                    .monospacedDigit().frame(width: 52)
            } minimal: {
                Image(systemName: "mic.fill").foregroundStyle(.orange)
            }
        }
    }
}
