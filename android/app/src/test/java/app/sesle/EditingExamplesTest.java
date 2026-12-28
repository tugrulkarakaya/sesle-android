package app.sesle;

import android.view.View;
import app.sesle.speech.*;
import java.util.List;
import java.util.Locale;
import kotlin.Unit;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

import static app.sesle.NavigationTestKt.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "en-w360dp-h720dp-xhdpi")
public class EditingExamplesTest {
    private final SpeechExamples words = EditingExamplesKt.spokenExamples(
        RuntimeEnvironment.getApplication(), Locale.forLanguageTag("tr"));

    // Use the same adapter and file pipeline as SpeechSession.finish, replacing only the transport.
    private Transcript dictate(String raw, String answer) {
        Transport replies = (path, key, type, body) -> {
            try {
                if (path.equals("audio/transcriptions")) return new JSONObject().put("text", raw);
                assertEquals("chat/completions", path);
                JSONObject choice = new JSONObject().put("finish_reason", "stop")
                    .put("message", new JSONObject().put("content", answer));
                return new JSONObject().put("choices", new JSONArray().put(choice));
            } catch (JSONException e) {
                throw new AssertionError(e);
            }
        };
        return SpeechProviderKt.dictate(SpeechSessionKt.adapter(Model.TURBO, replies, "fixture"),
            WavKt.pcmToWav(new short[16], 16), SpokenLanguage.AUTO, true, Style.FORMAL, () -> Unit.INSTANCE);
    }

    private void expectCleanup(String raw, String expected) {
        assertEquals(new Transcript(expected, false, raw), dictate(raw, raw));
    }

    @Test public void englishInterfaceLoadsSpokenCuesAndCalendarIndependently() {
        var app = RuntimeEnvironment.getApplication();
        assertEquals("en", app.getResources().getConfiguration().getLocales().get(0).getLanguage());
        assertNotEquals(app.getString(R.string.example_at), words.getTime());
        assertEquals(words, SpeechExamples.Companion.getLoad().invoke());
        assertEquals(7, words.getWeekdays().size());
        assertEquals(12, words.getHours().size());
        String at = words.getTime() + " ";
        for (String cue : words.getCues()) {
            expectCleanup(at + "13.00, " + cue + " 14.30.", at + "14.30.");
            expectCleanup(at + words.getHours().get(2) + ", " + cue + " " + words.getHours().get(11),
                at + words.getHours().get(11));
            expectCleanup(words.getWeekdays().get(1) + ", " + cue + " " + words.getWeekdays().get(2),
                words.getWeekdays().get(2));
        }
        var order = words.getOrdinals();
        expectCleanup("Plan: " + order.get(0) + " 3 apples, " + order.get(1) + " 5 pears.",
            "Plan:\n1. 3 apples\n2. 5 pears.");
        expectCleanup("Start. " + words.getParagraph() + ". End.", "Start.\n\nEnd.");
        for (String start : words.getPronouns()) expectCleanup(start + " " + start + " …", start + " …");
    }

    @Test public void automaticCleanupPreservesChoicesQuantitiesAndNegation() {
        String correction = words.getTime() + " 13:00, " + words.getCues().get(0) + " 14:30 ";
        for (var terms : List.of(words.getUnits(), words.getAlternatives(), words.getQualifiers())) {
            for (String term : terms) {
                String raw = correction + term + ".";
                assertEquals(new Transcript(raw, false, null), dictate(raw, raw));
            }
        }
        for (var terms : List.of(words.getQualifiers(), words.getAlternatives(), words.getAmounts(), words.getHours())) {
            for (String term : terms) {
                // A small deletion in a long sentence would otherwise pass the spelling tolerance.
                String raw = "Please keep the full wording of this statement " + term + " in the meeting notes.";
                assertEquals(new Transcript(raw, false, null), dictate(raw, raw.replace(" " + term + " ", " ")));
            }
        }
    }

    private View panel() {
        return ShadowDialog.getLatestDialog().getWindow().getDecorView();
    }

    @Test @Config(qualifiers = "tr-w360dp-h720dp-xhdpi")
    public void smartEditingShowsTheSameExamplesAndDoneReturnsToItsCaller() {
        var controller = Robolectric.buildActivity(MainActivity.class).setup();
        try {
            MainActivity home = controller.get();
            openTab(home, "settings");
            tap(home.getWindow().getDecorView(), home.getString(R.string.home_smart_edit));
            tap(panel(), home.getString(R.string.example_title));
            assertNotNull(find(panel(), String.join(", ", words.getOrdinals())));
            assertNotNull(find(panel(), words.getParagraph()));
            assertNotNull(find(panel(), String.join(", ", words.getQualifiers())));
            tap(panel(), home.getString(R.string.personal_done));
            assertNotNull(find(panel(), home.getString(R.string.personal_styles)));
        } finally {
            controller.pause().stop().destroy();
        }
    }
}
