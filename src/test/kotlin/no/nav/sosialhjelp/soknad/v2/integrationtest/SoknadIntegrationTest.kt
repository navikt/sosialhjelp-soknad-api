package no.nav.sosialhjelp.soknad.v2.integrationtest

import com.ninjasquad.springmockk.MockkBean
import com.ninjasquad.springmockk.MockkSpyBean
import io.getunleash.Unleash
import io.mockk.every
import io.mockk.just
import io.mockk.runs
import no.nav.sosialhjelp.soknad.innsending.digisosapi.FiksReadClient
import no.nav.sosialhjelp.soknad.innsending.digisosapi.SendSoknadClient
import no.nav.sosialhjelp.soknad.innsending.digisosapi.SendSoknadResponse
import no.nav.sosialhjelp.soknad.v2.StartSoknadResponseDto
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadType
import no.nav.sosialhjelp.soknad.v2.opprettSoknad
import no.nav.sosialhjelp.soknad.vedlegg.fiks.MellomlagringClient
import no.nav.sosialhjelp.soknad.vedlegg.fiks.MellomlagringDto
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.data.repository.findByIdOrNull
import java.util.UUID
import kotlin.jvm.optionals.getOrNull

class SoknadIntegrationTest : AbstractIntegrationTest() {
    @MockkBean
    private lateinit var mellomlagringClient: MellomlagringClient

    @MockkSpyBean
    private lateinit var unleash: Unleash

    @MockkBean
    private lateinit var sendSoknadClient: SendSoknadClient

    @MockkBean
    private lateinit var fiksReadClient: FiksReadClient

    @BeforeEach
    fun setup() {
//        clearAllMocks()
        soknadRepository.deleteAll()
        every { uploadClient.delete(any()) } just runs
        every { sendSoknadClient.lastOppFiler(any(), any(), any(), any(), any(), any()) } returns SendSoknadResponse.Success(UUID.randomUUID())
        every { unleash.isEnabled("sosialhjelp.soknad.kort_soknad", false) } returns true
        every { mellomlagringClient.hentDokumenterMetadata(any()) } returns
            MellomlagringDto(UUID.randomUUID().toString(), mellomlagringMetadataList = emptyList())
    }

    @Test
    fun `Opprett soknad skal ikke bli kort hvis bruker ikke har sendt inn soknad de siste 120 dager og ikke har nylige utbetalinger`() {
        every { fiksReadClient.getSoknader() } returns listOf()

        val (id, useKortSoknad) =
            doPost(
                uri = createUrl(),
                responseBodyClass = StartSoknadResponseDto::class.java,
            )

        assertThat(id).isNotNull()
        assertThat(useKortSoknad).isFalse()

        metadataRepository
            .findByIdOrNull(id)!!
            .also { assertThat(it.soknadType).isEqualTo(SoknadType.STANDARD) }
    }

    @Test
    fun `Skal slette lagret soknad`() {
        val lagretSoknadId = opprettSoknad(id = soknadId).let { soknadRepository.save(it).id }

        doDelete(
            uri = "/soknad/$lagretSoknadId/delete",
        ).expectStatus()
            .isNoContent

        assertThat(soknadRepository.findById(lagretSoknadId).getOrNull()).isNull()
    }

    @Test
    fun `Slette soknad som ikke finnes skal gi 404`() {
        val randomUUID = UUID.randomUUID()

        doDelete(
            uri = "/soknad/$randomUUID/delete",
        ).expectStatus()
            .isNotFound
    }

    companion object {
        private fun createUrl() = "/soknad/create"
    }
}
