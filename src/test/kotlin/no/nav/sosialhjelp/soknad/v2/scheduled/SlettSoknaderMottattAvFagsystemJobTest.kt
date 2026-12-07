package no.nav.sosialhjelp.soknad.v2.scheduled

import com.ninjasquad.springmockk.MockkBean
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import no.nav.sosialhjelp.soknad.innsending.digisosapi.FiksReadClient
import no.nav.sosialhjelp.soknad.innsending.digisosapi.FiksSoknadStatus
import no.nav.sosialhjelp.soknad.innsending.digisosapi.FiksSoknadStatusListe
import no.nav.sosialhjelp.soknad.slack.IkkeMottattSoknadVarslingService
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadStatus
import no.nav.sosialhjelp.soknad.v2.opprettSoknad
import no.nav.sosialhjelp.soknad.v2.opprettSoknadMetadata
import no.nav.sosialhjelp.soknad.v2.scheduled.jobs.SlettSoknaderMottattAvFagsystemJob
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.repository.findByIdOrNull
import java.time.LocalDateTime
import java.util.UUID

class SlettSoknaderMottattAvFagsystemJobTest : AbstractJobTest() {
    @MockkBean
    private lateinit var fiksReadClient: FiksReadClient

    @MockkBean
    private lateinit var varslingService: IkkeMottattSoknadVarslingService

    @Autowired
    private lateinit var slettMottatteSoknaderJob: SlettSoknaderMottattAvFagsystemJob

    @BeforeEach
    fun setUp() {
        every { varslingService.varsleLost(any(), any()) } just Runs
        metadataRepository.deleteAll()
        soknadRepository.deleteAll()
    }

    @Test
    fun `Skal slette soknader som er registrert mottatt av fagsystem`() =
        runTest {
            val soknadId = UUID.randomUUID()

            val soknadMetadata =
                opprettSoknadMetadata(soknadId, status = SoknadStatus.SENDT, innsendtDato = LocalDateTime.now())
                    .also { metadataRepository.save(it) }
                    .also { opprettSoknad(id = it.soknadId).also { soknadRepository.save(it) } }

            assertThat(soknadRepository.findByIdOrNull(soknadId)).isNotNull()
            assertThat(metadataRepository.findByIdOrNull(soknadId)).isNotNull()

            every { fiksReadClient.getStatusForSoknader(any()) } returns
                createFiksSoknadStatusListe(soknadMetadata.digisosId!!)

            slettMottatteSoknaderJob.slettSoknaderSomErMottattAvFagsystem()

            assertThat(soknadRepository.findByIdOrNull(soknadId)).isNull()
            assertThat(metadataRepository.findByIdOrNull(soknadId)!!.status).isEqualTo(SoknadStatus.MOTTATT_FSL)
            verify(exactly = 1) { varslingService.varsleLost(match { it.soknadId == soknadId }, "Mottatt av fagsystem") }
        }

    @Test
    fun `Skal ikke slette soknader som ikke er registrert mottatt av fagsystem`() =
        runTest {
            val metadata =
                opprettSoknadMetadata(
                    status = SoknadStatus.SENDT,
                    innsendtDato = LocalDateTime.now(),
                )
                    .let { metadataRepository.save(it) }
            val soknadId = opprettSoknad(id = metadata.soknadId).let { soknadRepository.save(it).id }

            assertThat(soknadRepository.findById(soknadId)).isNotEmpty
            assertThat(metadataRepository.findById(soknadId)).isNotEmpty

            every { fiksReadClient.getStatusForSoknader(any()) } returns createEmptyFiksSoknadStatusListe()

            slettMottatteSoknaderJob.slettSoknaderSomErMottattAvFagsystem()

            assertThat(soknadRepository.findById(soknadId)).isNotEmpty
            assertThat(metadataRepository.findById(soknadId).get().status).isEqualTo(SoknadStatus.SENDT)
        }

    @Test
    fun `Skal kun sjekke status hos FIKS for soknader som er sendt`() =
        runTest {
            val metadata =
                opprettSoknadMetadata(status = SoknadStatus.OPPRETTET)
                    .let { metadataRepository.save(it) }
            val soknadId = opprettSoknad(id = metadata.soknadId).let { soknadRepository.save(it).id }

            assertThat(soknadRepository.findById(soknadId)).isNotEmpty
            assertThat(metadataRepository.findById(soknadId)).isNotEmpty

            slettMottatteSoknaderJob.slettSoknaderSomErMottattAvFagsystem()

            verify(exactly = 0) { fiksReadClient.getStatusForSoknader(any()) }

            assertThat(soknadRepository.findById(soknadId)).isNotEmpty
            assertThat(metadataRepository.findById(soknadId).get().status).isEqualTo(SoknadStatus.OPPRETTET)
        }

    private fun createFiksSoknadStatusListe(digisosId: UUID): FiksSoknadStatusListe =
        FiksSoknadStatusListe(
            listOf(
                FiksSoknadStatus(digisosId, true),
            ),
        )

    private fun createEmptyFiksSoknadStatusListe(): FiksSoknadStatusListe = FiksSoknadStatusListe(emptyList())
}
