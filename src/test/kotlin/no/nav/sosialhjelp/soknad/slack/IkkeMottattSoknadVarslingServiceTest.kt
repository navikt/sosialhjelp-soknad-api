package no.nav.sosialhjelp.soknad.slack

import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadMetadata
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadMetadataService
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadStatus
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadType
import no.nav.sosialhjelp.soknad.v2.metadata.Tidspunkt
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.LocalDateTime
import java.util.UUID

class IkkeMottattSoknadVarslingServiceTest {
    private lateinit var slackClient: SlackClient
    private lateinit var soknadMetadataService: SoknadMetadataService
    private lateinit var varslingService: IkkeMottattSoknadVarslingService

    private val adminpanelUrl = "https://www.ansatt.nav.no/sosialhjelp/adminpanel/ikke-mottatte-soknader"

    @BeforeEach
    fun setUp() {
        slackClient = mockk()
        soknadMetadataService = mockk()
        varslingService = IkkeMottattSoknadVarslingService(slackClient, soknadMetadataService, adminpanelUrl)
    }

    @Test
    fun `varsleNyIkkeMottatt poster melding uten personopplysninger og lagrer meldingstidspunkt`() {
        val metadata = createMetadata(slackMessageTs = null)
        val meldingSlot = slot<String>()
        every { slackClient.postMessage(capture(meldingSlot), null) } returns "1712345678.000100"
        every { soknadMetadataService.updateSlackMessageTs(metadata.soknadId, "1712345678.000100") } just Runs

        varslingService.varsleNyIkkeMottatt(metadata)

        verify(exactly = 1) { soknadMetadataService.updateSlackMessageTs(metadata.soknadId, "1712345678.000100") }
        val melding = meldingSlot.captured
        assertThat(melding).contains(metadata.digisosId.toString())
        assertThat(melding).contains(metadata.soknadId.toString())
        assertThat(melding).contains("0301")
        assertThat(melding).contains("STANDARD")
        assertThat(melding).contains("01.04.2026 12:30")
        assertThat(melding).contains(adminpanelUrl)
        assertThat(melding).doesNotContain(metadata.personId)
    }

    @Test
    fun `varsleNyIkkeMottatt sender ikke duplikat hvis slackMessageTs allerede er satt`() {
        val metadata = createMetadata(slackMessageTs = "1712345678.000100")

        varslingService.varsleNyIkkeMottatt(metadata)

        verify(exactly = 0) { slackClient.postMessage(any(), any()) }
        verify(exactly = 0) { soknadMetadataService.updateSlackMessageTs(any(), any()) }
    }

    @Test
    fun `varsleNyIkkeMottatt lagrer ikke ts hvis Slack returnerer null`() {
        val metadata = createMetadata(slackMessageTs = null)
        every { slackClient.postMessage(any(), null) } returns null

        varslingService.varsleNyIkkeMottatt(metadata)

        verify(exactly = 0) { soknadMetadataService.updateSlackMessageTs(any(), any()) }
    }

    @Test
    fun `varsleNyIkkeMottatt kaster ikke exception ved feil fra Slack`() {
        val metadata = createMetadata(slackMessageTs = null)
        every { slackClient.postMessage(any(), null) } throws RuntimeException("Slack nede")

        varslingService.varsleNyIkkeMottatt(metadata)

        verify(exactly = 0) { soknadMetadataService.updateSlackMessageTs(any(), any()) }
    }

    @Test
    fun `varsleLost legger pa reaksjon og svarer i trad`() {
        val metadata = createMetadata(slackMessageTs = "1712345678.000100")
        every { slackClient.addReaction("1712345678.000100", "white_check_mark") } just Runs
        every {
            slackClient.postMessage(
                ":white_check_mark: Sak løst: Kvittert ut manuelt i adminpanel",
                threadTs = "1712345678.000100",
            )
        } returns "1712345678.000200"

        varslingService.varsleLost(metadata, "Kvittert ut manuelt i adminpanel")

        verify(exactly = 1) { slackClient.addReaction("1712345678.000100", "white_check_mark") }
        verify(exactly = 1) {
            slackClient.postMessage(
                ":white_check_mark: Sak løst: Kvittert ut manuelt i adminpanel",
                threadTs = "1712345678.000100",
            )
        }
    }

    @Test
    fun `varsleLost gjor ingenting nar slackMessageTs er null`() {
        val metadata = createMetadata(slackMessageTs = null)

        varslingService.varsleLost(metadata, "Mottatt av fagsystem")

        verify(exactly = 0) { slackClient.addReaction(any(), any()) }
        verify(exactly = 0) { slackClient.postMessage(any(), any()) }
    }

    @Test
    fun `varsleLost poster trad-svar selv om addReaction feiler`() {
        val metadata = createMetadata(slackMessageTs = "1712345678.000100")
        every { slackClient.addReaction(any(), any()) } throws RuntimeException("Slack feil")
        every { slackClient.postMessage(any(), threadTs = "1712345678.000100") } returns "1712345678.000200"

        varslingService.varsleLost(metadata, "Mottatt av fagsystem")

        verify(exactly = 1) { slackClient.postMessage(any(), threadTs = "1712345678.000100") }
    }

    private fun createMetadata(slackMessageTs: String?): SoknadMetadata =
        SoknadMetadata(
            soknadId = UUID.randomUUID(),
            personId = "12345678901",
            status = SoknadStatus.SENDT,
            tidspunkt =
                Tidspunkt(
                    opprettet = LocalDateTime.of(2026, 4, 1, 12, 0),
                    sistEndret = LocalDateTime.of(2026, 4, 1, 12, 30),
                    sendtInn = LocalDateTime.of(2026, 4, 1, 12, 30),
                ),
            mottakerKommunenummer = "0301",
            digisosId = UUID.randomUUID(),
            soknadType = SoknadType.STANDARD,
            slackMessageTs = slackMessageTs,
        )
}
