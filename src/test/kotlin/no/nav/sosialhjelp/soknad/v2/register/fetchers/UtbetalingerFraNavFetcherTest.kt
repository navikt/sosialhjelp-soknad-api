package no.nav.sosialhjelp.soknad.v2.register.fetchers

import com.ninjasquad.springmockk.MockkBean
import io.mockk.coEvery
import io.mockk.every
import no.nav.sosialhjelp.soknad.inntekt.navutbetalinger.UtbetalingerFraNavClient
import no.nav.sosialhjelp.soknad.inntekt.navutbetalinger.dto.UtbetalDataDto
import no.nav.sosialhjelp.soknad.organisasjon.OrganisasjonService
import no.nav.sosialhjelp.soknad.v2.okonomi.InntektType
import no.nav.sosialhjelp.soknad.v2.okonomi.UtbetalingMedKomponent
import no.nav.sosialhjelp.soknad.v2.register.AbstractOkonomiRegisterDataTest
import no.nav.sosialhjelp.soknad.v2.register.defaultResponseFromNavUtbetalingerClient
import no.nav.sosialhjelp.soknad.v2.soknad.IntegrasjonstatusRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.repository.findByIdOrNull

class UtbetalingerFraNavFetcherTest : AbstractOkonomiRegisterDataTest() {
    @Autowired
    private lateinit var utbetalingerFraNavFetcher: UtbetalingerFraNavFetcher

    @Autowired
    private lateinit var integrasjonstatusRepository: IntegrasjonstatusRepository

    @MockkBean
    private lateinit var navUtbetalingerClient: UtbetalingerFraNavClient

    @MockkBean
    private lateinit var orgService: OrganisasjonService

    @BeforeEach
    override fun setup() {
        super.setup()
        every { orgService.hentOrgNavn(any()) } returns "Nav"
    }

    @Test
    suspend fun `Utbetalinger fra NAV skal lagres i db`() {
        createAnswerForNavUtbetalingerClient()
        utbetalingerFraNavFetcher.fetchAndSave(soknad.id)

        okonomiRepository.findByIdOrNull(soknad.id)!!.also { okonomi ->

            assertThat(okonomi.inntekter.toList())
                .hasSize(1)
                .anyMatch { it.type == InntektType.UTBETALING_NAVYTELSE }

            val inntektDetaljer = okonomi.inntekter.first().inntektDetaljer
            assertThat(inntektDetaljer.detaljer)
                .hasSize(4)
                .allMatch { it is UtbetalingMedKomponent }
        }
        assertThat(integrasjonstatusRepository.findByIdOrNull(soknad.id)!!.feilUtbetalingerNav).isFalse()
    }

    @Test
    suspend fun `Tom liste lagrer ingen Inntekt`() {
        coEvery { navUtbetalingerClient.getUtbetalingerSiste40Dager() } returns
            UtbetalDataDto(utbetalinger = emptyList(), feilet = false)

        utbetalingerFraNavFetcher.fetchAndSave(soknad.id)

        assertThat(okonomiRepository.findByIdOrNull(soknad.id)).isNull()
        assertThat(integrasjonstatusRepository.findByIdOrNull(soknad.id)!!.feilUtbetalingerNav).isFalse()
    }

    @Test
    suspend fun `Returnerer null setter integrasjon-status feilet = true`() {
        coEvery { navUtbetalingerClient.getUtbetalingerSiste40Dager() } returns null

        utbetalingerFraNavFetcher.fetchAndSave(soknad.id)

        assertThat(okonomiRepository.findByIdOrNull(soknad.id)).isNull()

        assertThat(integrasjonstatusRepository.findByIdOrNull(soknad.id)!!.feilUtbetalingerNav).isTrue()
    }

    private fun createAnswerForNavUtbetalingerClient() {
        coEvery { navUtbetalingerClient.getUtbetalingerSiste40Dager() } returns defaultResponseFromNavUtbetalingerClient()
    }
}
