package no.nav.sosialhjelp.soknad.api.feiledesoknader

import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import no.nav.sosialhjelp.soknad.slack.IkkeMottattSoknadVarslingService
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadMetadata
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadMetadataService
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadStatus
import no.nav.sosialhjelp.soknad.v2.metadata.Tidspunkt
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.LocalDateTime
import java.util.UUID

class AdminControllerTest {
    private lateinit var soknadMetadataService: SoknadMetadataService
    private lateinit var varslingService: IkkeMottattSoknadVarslingService
    private lateinit var adminController: AdminController

    @BeforeEach
    fun setUp() {
        soknadMetadataService = mockk()
        varslingService = mockk()
        adminController = AdminController(soknadMetadataService, varslingService)
    }

    @Test
    fun `resolveApplication oppdaterer status og varsler Slack`() {
        val metadata = createMetadata(SoknadStatus.SENDT, slackMessageTs = "1712345678.000100")
        every { soknadMetadataService.getMetadataForSoknad(metadata.soknadId) } returns metadata
        every { soknadMetadataService.updateSoknadStatus(metadata.soknadId, SoknadStatus.MANUELT_KVITTERT_UT) } just Runs
        every { varslingService.varsleLost(metadata, "Kvittert ut manuelt i adminpanel") } just Runs

        adminController.resolveApplication(metadata.soknadId)

        verify(exactly = 1) { soknadMetadataService.updateSoknadStatus(metadata.soknadId, SoknadStatus.MANUELT_KVITTERT_UT) }
        verify(exactly = 1) { varslingService.varsleLost(metadata, "Kvittert ut manuelt i adminpanel") }
    }

    @Test
    fun `resolveApplication gjør ingenting nar soknad allerede er kvittert ut`() {
        val metadata = createMetadata(SoknadStatus.MANUELT_KVITTERT_UT, slackMessageTs = "1712345678.000100")
        every { soknadMetadataService.getMetadataForSoknad(metadata.soknadId) } returns metadata

        adminController.resolveApplication(metadata.soknadId)

        verify(exactly = 0) { soknadMetadataService.updateSoknadStatus(any(), any()) }
        verify(exactly = 0) { varslingService.varsleLost(any(), any()) }
    }

    @Test
    fun `resolveApplication gjør ingenting nar soknad allerede er mottatt av fagsystem`() {
        val metadata = createMetadata(SoknadStatus.MOTTATT_FSL, slackMessageTs = "1712345678.000100")
        every { soknadMetadataService.getMetadataForSoknad(metadata.soknadId) } returns metadata

        adminController.resolveApplication(metadata.soknadId)

        verify(exactly = 0) { soknadMetadataService.updateSoknadStatus(any(), any()) }
        verify(exactly = 0) { varslingService.varsleLost(any(), any()) }
    }

    private fun createMetadata(
        status: SoknadStatus,
        slackMessageTs: String? = null,
    ): SoknadMetadata =
        SoknadMetadata(
            soknadId = UUID.randomUUID(),
            personId = "12345678901",
            status = status,
            tidspunkt = Tidspunkt(sendtInn = LocalDateTime.now().minusDays(3)),
            mottakerKommunenummer = "0301",
            digisosId = UUID.randomUUID(),
            slackMessageTs = slackMessageTs,
        )
}
