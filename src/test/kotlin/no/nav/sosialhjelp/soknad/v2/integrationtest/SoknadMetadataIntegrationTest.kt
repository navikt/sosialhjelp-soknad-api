package no.nav.sosialhjelp.soknad.v2.integrationtest

import io.mockk.every
import io.mockk.just
import io.mockk.runs
import io.mockk.verify
import no.nav.sosialhjelp.soknad.v2.SoknadSendtDto
import no.nav.sosialhjelp.soknad.v2.StartSoknadResponseDto
import no.nav.sosialhjelp.soknad.v2.integrationtest.lifecycle.SetupLifecycleIntegrationTest
import no.nav.sosialhjelp.soknad.v2.json.generate.TimestampUtil.nowWithMillis
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadStatus
import no.nav.sosialhjelp.soknad.v2.opprettEier
import no.nav.sosialhjelp.soknad.v2.opprettKontakt
import no.nav.sosialhjelp.soknad.v2.opprettNavEnhet
import no.nav.sosialhjelp.soknad.vedlegg.fiks.MellomlagringDto
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.data.repository.findByIdOrNull
import java.util.UUID

class SoknadMetadataIntegrationTest : SetupLifecycleIntegrationTest() {
    @Test
    fun `Skal opprette metadata ved start av soknad`() {
        opprettSoknadMedEierOgKontaktForInnsending()
            .let { metadataRepository.findByIdOrNull(it) }
            .also { assertThat(it).isNotNull() }
    }

    @Test
    fun `Skal oppdatere metadata ved innsending av soknad`() {
        val uuid = opprettSoknadMedEierOgKontaktForInnsending()

        every { mellomlagringClient.hentDokumenterMetadata(any()) } returns
            MellomlagringDto(uuid.toString(), emptyList())
        every { uploadClient.delete(uuid) } just runs

        doPost(
            uri = sendUrl(uuid),
            responseBodyClass = SoknadSendtDto::class.java,
        )

        metadataRepository
            .findByIdOrNull(uuid)!!
            .also {
                assertThat(it.tidspunkt.sendtInn!!.toLocalDate()).isEqualTo(nowWithMillis().toLocalDate())
                assertThat(it.mottakerKommunenummer).isEqualTo(opprettNavEnhet().kommunenummer)
                assertThat(it.status).isEqualTo(SoknadStatus.SENDT)
            }
    }

    @Test
    fun `Skal slette metadata ved sletting av soknad`() {
        val uuid = opprettSoknadMedEierOgKontaktForInnsending()

        every { uploadClient.delete(uuid) } just runs
        every { mellomlagringClient.hentDokumenterMetadata(any()) } returns
            MellomlagringDto(uuid.toString(), emptyList())

        doDelete(
            uri = deleteUrl(uuid),
        )

        assertThat(metadataRepository.findByIdOrNull(uuid)).isNull()
        verify(exactly = 1) { uploadClient.delete(uuid) }
    }

    private fun opprettSoknadMedEierOgKontaktForInnsending(): UUID {
        every { fiksReadClient.getSoknader() } returns listOf()

        val (soknadId, _) =
            doPost(
                uri = createUrl(),
                responseBodyClass = StartSoknadResponseDto::class.java,
            )

        opprettEier(soknadId).also { eierRepository.save(it) }
        opprettKontakt(soknadId).also { kontaktRepository.save(it) }

        return soknadId
    }

    companion object {
        private fun createUrl() = "/soknad/create"

        private fun sendUrl(soknadId: UUID) = "/soknad/$soknadId/send"

        private fun deleteUrl(soknadId: UUID) = "/soknad/$soknadId/delete"
    }
}
