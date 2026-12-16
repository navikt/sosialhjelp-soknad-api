package no.nav.sosialhjelp.soknad.slack

import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadMetadata
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadStatus
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadType
import no.nav.sosialhjelp.soknad.v2.metadata.Tidspunkt
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.LocalDateTime
import java.util.Optional
import java.util.UUID

class IkkeMottattSoknadVarslingServiceTest {
    private lateinit var slackClient: SlackClient
    private lateinit var slackVarselRepository: SlackVarselRepository
    private lateinit var varslingService: IkkeMottattSoknadVarslingService

    private val adminpanelUrl = "https://www.ansatt.nav.no/sosialhjelp/adminpanel/ikke-mottatte-soknader"

    @BeforeEach
    fun setUp() {
        slackClient = mockk()
        slackVarselRepository = mockk()
        varslingService = IkkeMottattSoknadVarslingService(slackClient, slackVarselRepository, adminpanelUrl)
    }

    @Test
    fun `varsleNyIkkeMottatt poster melding uten personopplysninger og lagrer meldingstidspunkt`() {
        val metadata = createMetadata()
        val meldingSlot = slot<String>()
        val varselSlot = slot<SlackVarsel>()
        every { slackVarselRepository.existsById(metadata.soknadId) } returns false
        every { slackClient.postMessage(capture(meldingSlot), null) } returns "1712345678.000100"
        every { slackVarselRepository.save(capture(varselSlot)) } answers { firstArg() }

        varslingService.varsleNyIkkeMottatt(metadata)

        verify(exactly = 1) { slackVarselRepository.save(any()) }
        assertThat(varselSlot.captured.soknadId).isEqualTo(metadata.soknadId)
        assertThat(varselSlot.captured.messageTimestamp).isEqualTo("1712345678.000100")
        val melding = meldingSlot.captured
        assertThat(melding).contains(metadata.soknadId.toString())
        assertThat(melding).contains("0301")
        assertThat(melding).contains("STANDARD")
        assertThat(melding).contains("01.04.2026 12:30")
        assertThat(melding).contains(adminpanelUrl)
        assertThat(melding).doesNotContain(metadata.personId)
        assertThat(melding).doesNotContain(metadata.digisosId.toString())
    }

    @Test
    fun `varsleNyIkkeMottatt sender ikke duplikat hvis varsel allerede er lagret`() {
        val metadata = createMetadata()
        every { slackVarselRepository.existsById(metadata.soknadId) } returns true

        varslingService.varsleNyIkkeMottatt(metadata)

        verify(exactly = 0) { slackClient.postMessage(any(), any()) }
        verify(exactly = 0) { slackVarselRepository.save(any()) }
    }

    @Test
    fun `varsleNyIkkeMottatt lagrer ikke varsel hvis Slack returnerer null`() {
        val metadata = createMetadata()
        every { slackVarselRepository.existsById(metadata.soknadId) } returns false
        every { slackClient.postMessage(any(), null) } returns null

        varslingService.varsleNyIkkeMottatt(metadata)

        verify(exactly = 0) { slackVarselRepository.save(any()) }
    }

    @Test
    fun `varsleNyIkkeMottatt kaster ikke exception ved feil fra Slack`() {
        val metadata = createMetadata()
        every { slackVarselRepository.existsById(metadata.soknadId) } returns false
        every { slackClient.postMessage(any(), null) } throws RuntimeException("Slack nede")

        varslingService.varsleNyIkkeMottatt(metadata)

        verify(exactly = 0) { slackVarselRepository.save(any()) }
    }

    @Test
    fun `varsleSakAvklart legger pa reaksjon og svarer i trad`() {
        val soknadId = UUID.randomUUID()
        every { slackVarselRepository.findById(soknadId) } returns
            Optional.of(SlackVarsel(soknadId = soknadId, messageTimestamp = "1712345678.000100"))
        every { slackClient.addReaction("1712345678.000100", "white_check_mark") } just Runs
        every {
            slackClient.postMessage(
                ":white_check_mark: Sak løst: Kvittert ut manuelt i adminpanel",
                threadTimestamp = "1712345678.000100",
            )
        } returns "1712345678.000200"

        varslingService.varsleSakAvklart(soknadId, "Kvittert ut manuelt i adminpanel")

        verify(exactly = 1) { slackClient.addReaction("1712345678.000100", "white_check_mark") }
        verify(exactly = 1) {
            slackClient.postMessage(
                ":white_check_mark: Sak løst: Kvittert ut manuelt i adminpanel",
                threadTimestamp = "1712345678.000100",
            )
        }
    }

    @Test
    fun `varsleSakAvklart gjor ingenting nar soknad ikke er varslet`() {
        val soknadId = UUID.randomUUID()
        every { slackVarselRepository.findById(soknadId) } returns Optional.empty()

        varslingService.varsleSakAvklart(soknadId, "Mottatt av fagsystem")

        verify(exactly = 0) { slackClient.addReaction(any(), any()) }
        verify(exactly = 0) { slackClient.postMessage(any(), any()) }
    }

    @Test
    fun `varsleSakAvklart poster trad-svar selv om addReaction feiler`() {
        val soknadId = UUID.randomUUID()
        every { slackVarselRepository.findById(soknadId) } returns
            Optional.of(SlackVarsel(soknadId = soknadId, messageTimestamp = "1712345678.000100"))
        every { slackClient.addReaction(any(), any()) } throws RuntimeException("Slack feil")
        every { slackClient.postMessage(any(), threadTimestamp = "1712345678.000100") } returns "1712345678.000200"

        varslingService.varsleSakAvklart(soknadId, "Mottatt av fagsystem")

        verify(exactly = 1) { slackClient.postMessage(any(), threadTimestamp = "1712345678.000100") }
    }

    @Test
    fun `varsleNyIkkeMottatt og varsleSakAvklart kaster ikke exception ved databasefeil`() {
        val metadata = createMetadata()
        every { slackVarselRepository.existsById(metadata.soknadId) } throws RuntimeException("DB nede")
        every { slackVarselRepository.findById(metadata.soknadId) } throws RuntimeException("DB nede")

        varslingService.varsleNyIkkeMottatt(metadata)
        varslingService.varsleSakAvklart(metadata.soknadId, "Mottatt av fagsystem")

        verify(exactly = 0) { slackClient.postMessage(any(), any()) }
        verify(exactly = 0) { slackClient.addReaction(any(), any()) }
    }

    private fun createMetadata(): SoknadMetadata =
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
        )
}
