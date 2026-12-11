package no.nav.sosialhjelp.soknad.v2.scheduled

import com.ninjasquad.springmockk.MockkBean
import com.ninjasquad.springmockk.MockkSpyBean
import io.mockk.CapturingSlot
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.slot
import io.mockk.unmockkObject
import io.mockk.verify
import no.nav.sosialhjelp.api.fiks.DigisosSak
import no.nav.sosialhjelp.api.fiks.exceptions.FiksException
import no.nav.sosialhjelp.soknad.app.exceptions.IkkeFunnetException
import no.nav.sosialhjelp.soknad.innsending.digisosapi.FiksReadClient
import no.nav.sosialhjelp.soknad.metrics.SoknadMottattMetricsService
import no.nav.sosialhjelp.soknad.slack.IkkeMottattSoknadVarslingService
import no.nav.sosialhjelp.soknad.v2.json.generate.TimestampUtil
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadMetadata
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadMetadataServiceImpl
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadStatus
import no.nav.sosialhjelp.soknad.v2.opprettSoknadMetadata
import no.nav.sosialhjelp.soknad.v2.scheduled.jobs.SjekkStatusSendtJob
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataAccessResourceFailureException
import org.springframework.data.repository.findByIdOrNull
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.web.reactive.function.client.WebClientResponseException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class SjekkStatusSendtJobTest : AbstractJobTest() {
    @Autowired
    private lateinit var sjekkStatusSendtJob: SjekkStatusSendtJob

    @MockkSpyBean
    private lateinit var metricsService: SoknadMottattMetricsService

    @MockkBean
    private lateinit var fiksReadClient: FiksReadClient

    @MockkBean
    private lateinit var varslingService: IkkeMottattSoknadVarslingService

    @MockkSpyBean
    private lateinit var metadataService: SoknadMetadataServiceImpl

    private var capturedOutput: CapturingSlot<Int> = slot()

    @BeforeEach
    fun setup() {
        every { metricsService.setAntallGamleSoknaderStatusSendt(capture(capturedOutput)) } just Runs
        every { fiksReadClient.getDigisosSakMedSporingsId(any()) } returns
            mockk<DigisosSak> { every { digisosSoker } returns null }
        every { varslingService.varsleNyIkkeMottatt(any()) } just Runs
        every { varslingService.varsleSakAvklart(any(), any()) } just Runs
        every { metadataService.updateSoknadStatus(any(), any()) } answers { callOriginal() }
        metadataRepository.deleteAll()
        mockkObject(TimestampUtil)
    }

    @AfterEach
    fun teardown() {
        unmockkObject(TimestampUtil)
    }

    @Test
    fun `Soknad sendt mandag kl 12 er for gammel onsdag etter kl 12`() {
        every { metricsService.doInitialize() } just Runs

        val monday = findPreviousDayOfWeek(DayOfWeek.MONDAY, 12)
        val tuesday = monday.plusDays(1)

        val gammelSoknad = createSoknadSendtAtDay(monday)
        val nySoknad = createSoknadSendtAtDay(tuesday)
        mockInnsynsfil(nySoknad)

        every { TimestampUtil.nowWithMillis() } returns setTimestampForJob(monday.plusDays(2), 13)

        sjekkStatusSendtJob.doCheckSoknaderStatusSendt()

        verify(exactly = 1) { metricsService.setAntallGamleSoknaderStatusSendt(capturedOutput.captured) }
        assertThat(metadataRepository.findAll()).hasSize(2)
        assertThat(capturedOutput.captured).isEqualTo(1)
        verify(exactly = 1) { fiksReadClient.getDigisosSakMedSporingsId(checkNotNull(gammelSoknad.digisosId)) }
        verify(exactly = 0) { fiksReadClient.getDigisosSakMedSporingsId(checkNotNull(nySoknad.digisosId)) }
        assertThat(metadataRepository.findByIdOrNull(nySoknad.soknadId)?.status).isEqualTo(SoknadStatus.SENDT)
    }

    @Test
    fun `Soknad sendt i helg kl 12 er ikke for gammel pa tirsdag etter kl 12`() {
        val saturday = findPreviousDayOfWeek(DayOfWeek.SATURDAY, 12)
        val sunday = saturday.plusDays(1)

        createSoknadSendtAtDay(saturday)
        createSoknadSendtAtDay(sunday)

        every { TimestampUtil.nowWithMillis() } returns setTimestampForJob(sunday.plusDays(2), 13)

        sjekkStatusSendtJob.doCheckSoknaderStatusSendt()

        verify(exactly = 1) { metricsService.setAntallGamleSoknaderStatusSendt(capturedOutput.captured) }
        assertThat(metadataRepository.findAll()).hasSize(2)
        assertThat(capturedOutput.captured).isEqualTo(0)
        verify(exactly = 0) { fiksReadClient.getDigisosSakMedSporingsId(any()) }
    }

    @Test
    fun `Soknad sendt i helg kl 12 er for gammel pa onsdag etter kl 12`() {
        val saturday = findPreviousDayOfWeek(DayOfWeek.SATURDAY, 12)
        val sunday = saturday.plusDays(1)

        createSoknadSendtAtDay(saturday)
        createSoknadSendtAtDay(sunday)

        every { TimestampUtil.nowWithMillis() } returns setTimestampForJob(sunday.plusDays(3), 13)

        sjekkStatusSendtJob.doCheckSoknaderStatusSendt()

        verify(exactly = 1) { metricsService.setAntallGamleSoknaderStatusSendt(capturedOutput.captured) }
        assertThat(metadataRepository.findAll()).hasSize(2)
        assertThat(capturedOutput.captured).isEqualTo(2)
        verify(exactly = 2) { fiksReadClient.getDigisosSakMedSporingsId(any()) }
    }

    @Test
    fun `Skal bare markere gamle soknader med innsynsfil som mottatt`() {
        val monday = findPreviousDayOfWeek(DayOfWeek.MONDAY, 12)
        val medInnsynsfil = createSoknadSendtAtDay(monday)
        val utenDigisosSoker = createSoknadSendtAtDay(monday)
        mockInnsynsfil(medInnsynsfil)
        every { TimestampUtil.nowWithMillis() } returns setTimestampForJob(monday.plusDays(2), 13)

        sjekkStatusSendtJob.doCheckSoknaderStatusSendt()

        assertThat(metadataRepository.findByIdOrNull(medInnsynsfil.soknadId)?.status).isEqualTo(SoknadStatus.MOTTATT_FSL)
        assertThat(metadataRepository.findByIdOrNull(utenDigisosSoker.soknadId)?.status).isEqualTo(SoknadStatus.SENDT)
        verify(exactly = 1) { metadataService.updateSoknadStatus(medInnsynsfil.soknadId, SoknadStatus.MOTTATT_FSL) }
        verify(exactly = 1) { metadataService.updateSoknadStatus(any(), any()) }
        verify(exactly = 1) { varslingService.varsleSakAvklart(medInnsynsfil.soknadId, "Mottatt av fagsystem (innsynsfil)") }
        verify(exactly = 1) { varslingService.varsleNyIkkeMottatt(utenDigisosSoker) }
        assertThat(capturedOutput.captured).isEqualTo(1)
    }

    @Test
    fun `Skal sette metrics til 0 nar alle gamle soknader er mottatt`() {
        val monday = findPreviousDayOfWeek(DayOfWeek.MONDAY, 12)
        val metadata = createSoknadSendtAtDay(monday)
        mockInnsynsfil(metadata)
        every { TimestampUtil.nowWithMillis() } returns setTimestampForJob(monday.plusDays(2), 13)

        sjekkStatusSendtJob.doCheckSoknaderStatusSendt()

        assertThat(metadataRepository.findByIdOrNull(metadata.soknadId)?.status).isEqualTo(SoknadStatus.MOTTATT_FSL)
        verify(exactly = 1) { metricsService.setAntallGamleSoknaderStatusSendt(0) }
    }

    @Test
    fun `Skal nullstille metrics nar ingen gamle soknader gjenstar ved neste kjoring`() {
        val monday = findPreviousDayOfWeek(DayOfWeek.MONDAY, 12)
        val metadata = createSoknadSendtAtDay(monday)
        every { TimestampUtil.nowWithMillis() } returns setTimestampForJob(monday.plusDays(2), 13)

        sjekkStatusSendtJob.doCheckSoknaderStatusSendt()
        assertThat(capturedOutput.captured).isEqualTo(1)

        metadataRepository.deleteById(metadata.soknadId)
        sjekkStatusSendtJob.doCheckSoknaderStatusSendt()

        verify(exactly = 1) { metricsService.setAntallGamleSoknaderStatusSendt(1) }
        verify(exactly = 1) { metricsService.setAntallGamleSoknaderStatusSendt(0) }
        verify(exactly = 1) { fiksReadClient.getDigisosSakMedSporingsId(any()) }
        assertThat(capturedOutput.captured).isZero()
    }

    @Test
    fun `Skal beholde soknad som SENDT ved Fiks-feil og behandle de andre soknadene`() {
        val monday = findPreviousDayOfWeek(DayOfWeek.MONDAY, 12)
        val feiletSoknad = createSoknadSendtAtDay(monday)
        val mottattSoknad = createSoknadSendtAtDay(monday)
        every { fiksReadClient.getDigisosSakMedSporingsId(checkNotNull(feiletSoknad.digisosId)) } throws
            FiksException("Fiks er utilgjengelig", null)
        mockInnsynsfil(mottattSoknad)
        every { TimestampUtil.nowWithMillis() } returns setTimestampForJob(monday.plusDays(2), 13)

        sjekkStatusSendtJob.doCheckSoknaderStatusSendt()

        assertThat(metadataRepository.findByIdOrNull(feiletSoknad.soknadId)?.status).isEqualTo(SoknadStatus.SENDT)
        assertThat(metadataRepository.findByIdOrNull(mottattSoknad.soknadId)?.status).isEqualTo(SoknadStatus.MOTTATT_FSL)
        verify(exactly = 0) { metadataService.updateSoknadStatus(feiletSoknad.soknadId, any()) }
        verify(exactly = 0) { varslingService.varsleNyIkkeMottatt(feiletSoknad) }
        verify(exactly = 1) { varslingService.varsleSakAvklart(mottattSoknad.soknadId, "Mottatt av fagsystem (innsynsfil)") }
        assertThat(capturedOutput.captured).isEqualTo(1)
    }

    @Test
    fun `Skal varsle Slack nar Fiks svarer 404 Not Found og hoppe over ved 403 Forbidden`() {
        val monday = findPreviousDayOfWeek(DayOfWeek.MONDAY, 12)
        val ikkeFunnetSoknad = createSoknadSendtAtDay(monday)
        val forbiddenSoknad = createSoknadSendtAtDay(monday)
        val notFoundCause = WebClientResponseException.create(HttpStatus.NOT_FOUND.value(), "Not Found", HttpHeaders.EMPTY, ByteArray(0), null)
        val forbiddenCause = WebClientResponseException.create(HttpStatus.FORBIDDEN.value(), "Forbidden", HttpHeaders.EMPTY, ByteArray(0), null)

        every { fiksReadClient.getDigisosSakMedSporingsId(checkNotNull(ikkeFunnetSoknad.digisosId)) } throws
            IkkeFunnetException("Hente digisosSak feilet: 404", notFoundCause)
        every { fiksReadClient.getDigisosSakMedSporingsId(checkNotNull(forbiddenSoknad.digisosId)) } throws
            IkkeFunnetException("Hente digisosSak feilet: 403", forbiddenCause)
        every { TimestampUtil.nowWithMillis() } returns setTimestampForJob(monday.plusDays(2), 13)

        sjekkStatusSendtJob.doCheckSoknaderStatusSendt()

        verify(exactly = 1) { varslingService.varsleNyIkkeMottatt(match { it.soknadId == ikkeFunnetSoknad.soknadId }) }
        verify(exactly = 0) { varslingService.varsleNyIkkeMottatt(match { it.soknadId == forbiddenSoknad.soknadId }) }
    }

    @Test
    fun `Skal telle mislykket statusoppdatering og prove igjen ved neste kjoring`() {
        val monday = findPreviousDayOfWeek(DayOfWeek.MONDAY, 12)
        val feiletSoknad = createSoknadSendtAtDay(monday)
        val mottattSoknad = createSoknadSendtAtDay(monday)
        mockInnsynsfil(feiletSoknad)
        mockInnsynsfil(mottattSoknad)
        every { metadataService.updateSoknadStatus(feiletSoknad.soknadId, SoknadStatus.MOTTATT_FSL) } throws
            DataAccessResourceFailureException("Databaseoppdatering feilet")
        every { TimestampUtil.nowWithMillis() } returns setTimestampForJob(monday.plusDays(2), 13)

        sjekkStatusSendtJob.doCheckSoknaderStatusSendt()

        assertThat(metadataRepository.findByIdOrNull(feiletSoknad.soknadId)?.status).isEqualTo(SoknadStatus.SENDT)
        assertThat(metadataRepository.findByIdOrNull(mottattSoknad.soknadId)?.status).isEqualTo(SoknadStatus.MOTTATT_FSL)
        verify(exactly = 0) { varslingService.varsleSakAvklart(feiletSoknad.soknadId, any()) }
        verify(exactly = 1) { varslingService.varsleSakAvklart(mottattSoknad.soknadId, "Mottatt av fagsystem (innsynsfil)") }
        assertThat(capturedOutput.captured).isEqualTo(1)

        every { metadataService.updateSoknadStatus(feiletSoknad.soknadId, SoknadStatus.MOTTATT_FSL) } answers { callOriginal() }
        sjekkStatusSendtJob.doCheckSoknaderStatusSendt()

        assertThat(metadataRepository.findByIdOrNull(feiletSoknad.soknadId)?.status).isEqualTo(SoknadStatus.MOTTATT_FSL)
        verify(exactly = 2) { fiksReadClient.getDigisosSakMedSporingsId(checkNotNull(feiletSoknad.digisosId)) }
        verify(exactly = 1) { fiksReadClient.getDigisosSakMedSporingsId(checkNotNull(mottattSoknad.digisosId)) }
        verify(exactly = 1) { metricsService.setAntallGamleSoknaderStatusSendt(1) }
        verify(exactly = 1) { metricsService.setAntallGamleSoknaderStatusSendt(0) }
        assertThat(capturedOutput.captured).isZero()
    }

    private fun mockInnsynsfil(soknadMetadata: SoknadMetadata) {
        every { fiksReadClient.getDigisosSakMedSporingsId(checkNotNull(soknadMetadata.digisosId)) } returns
            mockk<DigisosSak> {
                every { digisosSoker } returns
                    mockk { every { metadata } returns "innsynsfil-id" }
            }
    }

    private fun createSoknadSendtAtDay(localDateTime: LocalDateTime): SoknadMetadata =
        opprettSoknadMetadata(
            status = SoknadStatus.SENDT,
            opprettetDato = localDateTime.minusHours(1),
            innsendtDato = localDateTime,
        ).let { metadataRepository.save(it) }

    private fun setTimestampForJob(
        timestamp: LocalDateTime,
        hour: Int,
    ): LocalDateTime = LocalDateTime.of(timestamp.toLocalDate(), LocalTime.of(hour, 0))

    private fun findPreviousDayOfWeek(
        dayOfWeek: DayOfWeek,
        hour: Int,
    ): LocalDateTime {
        var timestampAtHour = LocalDateTime.of(LocalDate.now(), LocalTime.of(hour, 0))
        if (timestampAtHour.dayOfWeek == dayOfWeek) return timestampAtHour

        while (timestampAtHour.dayOfWeek != dayOfWeek) {
            timestampAtHour = timestampAtHour.minusDays(1)
        }
        return timestampAtHour
    }
}
