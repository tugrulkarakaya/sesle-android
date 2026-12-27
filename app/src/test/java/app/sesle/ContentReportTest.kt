package app.sesle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ContentReportTest {
    @Test
    fun metadataOnlyReportOmitsTheDisplayedText() {
        val payload = reportPayload("local-fixture", ReportSource.HISTORY, ReportReason.OTHER, null)
        assertEquals("history", payload.getString("source"))
        assertEquals("other", payload.getString("reason"))
        assertFalse(payload.has("excerpt"))
    }

    @Test
    fun explicitlyIncludedTextIsTheOnlyReportContent() {
        val payload = reportPayload("local-fixture", ReportSource.DRAFT, ReportReason.HARMFUL, "Selected excerpt")
        assertEquals("Selected excerpt", payload.getString("excerpt"))
        assertEquals(setOf("id", "source", "reason", "version", "build", "excerpt"), payload.keys().asSequence().toSet())
    }

    @Test
    fun endpointMustUseHttpsWithoutEmbeddedCredentialsOrQueryParameters() {
        assertNotNull(reportEndpoint("https://reports.example/reports"))
        assertNull(reportEndpoint("http://reports.example/reports"))
        assertNull(reportEndpoint("https://secret@reports.example/reports"))
        assertNull(reportEndpoint("https://reports.example/reports?key=secret"))
    }
}
