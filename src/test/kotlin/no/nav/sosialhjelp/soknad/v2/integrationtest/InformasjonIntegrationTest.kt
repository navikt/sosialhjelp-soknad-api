package no.nav.sosialhjelp.soknad.v2.integrationtest

import com.ninjasquad.springmockk.MockkBean
import io.mockk.every
import no.nav.sosialhjelp.soknad.adressesok.AdressesokClient
import no.nav.sosialhjelp.soknad.adressesok.domain.AdresseForslag
import no.nav.sosialhjelp.soknad.adressesok.domain.AdresseForslagType
import no.nav.sosialhjelp.soknad.adressesok.dto.AdressesokHitDto
import no.nav.sosialhjelp.soknad.adressesok.dto.AdressesokResultDto
import no.nav.sosialhjelp.soknad.adressesok.dto.VegadresseDto
import no.nav.sosialhjelp.soknad.api.informasjon.AdresseSokInput
import no.nav.sosialhjelp.soknad.api.informasjon.SessionResponse
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadStatus
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadStatus.INNSENDING_FEILET
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadStatus.OPPRETTET
import no.nav.sosialhjelp.soknad.v2.opprettSoknad
import no.nav.sosialhjelp.soknad.v2.scheduled.createMetadata
import no.nav.sosialhjelp.soknad.v2.scheduled.nowMinusDays
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.data.repository.findByIdOrNull
import java.time.LocalDateTime
import java.util.UUID

class InformasjonIntegrationTest : AbstractIntegrationTest() {
    @MockkBean
    private lateinit var adressesokClient: AdressesokClient

    @BeforeEach
    fun setUp() {
        metadataRepository.deleteAll()
    }

    @Test
    fun `Skal returnere riktige open soknader`() {
        createMetadataAndSoknad(nowMinusDays(10), SoknadStatus.SENDT, personId = USER_ID)
        createMetadataAndSoknad(nowMinusDays(10), INNSENDING_FEILET, personId = USER_ID)
        createMetadataAndSoknad(nowMinusDays(10), OPPRETTET, personId = USER_ID)
        metadataRepository.createMetadata(nowMinusDays(10), SoknadStatus.MOTTATT_FSL, personId = USER_ID)

        val pabegyntSoknadDtos =
            doGet(
                uri = URL,
                responseBodyClass = SessionResponse::class.java,
            ).let { dto ->
                assertThat(dto.open).hasSize(2)
                dto.open
            }

        pabegyntSoknadDtos
            .map { metadataRepository.findByIdOrNull(it.soknadId)!! }
            .also { metadatas ->
                assertThat(metadatas)
                    .allMatch { it.status == OPPRETTET || it.status == INNSENDING_FEILET }
            }
    }

    @Test
    fun `Skal returnere riktige adresser for både GET og POST`() {
        val vegadresse =
            VegadresseDto(
                matrikkelId = "matrikkelId",
                husnummer = 1,
                husbokstav = "B",
                adressenavn = "Testveien",
                kommunenavn = "Oslo",
                kommunenummer = "0301",
                postnummer = "0123",
                poststed = "Oslo",
                bydelsnummer = "030101",
            )
        every { adressesokClient.getAdressesokResult(any()) } returns
            AdressesokResultDto(
                hits =
                    listOf(
                        AdressesokHitDto(vegadresse, 1F),
                        AdressesokHitDto(vegadresse.copy(husnummer = 2, husbokstav = null, bydelsnummer = null), 1F),
                    ),
                pageNumber = 1,
                totalPages = 1,
                totalHits = 2,
            )

        val forventetAdresse =
            AdresseForslag(
                adresse = "Testveien",
                husnummer = "1",
                husbokstav = "B",
                kommunenummer = "0301",
                kommunenavn = "Oslo",
                postnummer = "0123",
                poststed = "Oslo",
                geografiskTilknytning = "030101",
                bydelsnummer = "030101",
                type = AdresseForslagType.GATEADRESSE,
            )
        val forventedeAdresser =
            listOf(
                forventetAdresse,
                forventetAdresse.copy(husnummer = "2", husbokstav = null, geografiskTilknytning = "0301", bydelsnummer = null),
            )

        val getResponse =
            doGetList(
                uri = "$ADRESSESOK_URL?sokestreng=Testveien",
                responseBodyClass = AdresseForslag::class.java,
            )
        val postResponse =
            doPostList(
                uri = ADRESSESOK_URL,
                requestBody = AdresseSokInput(sokestreng = "Testveien"),
                responseBodyClass = AdresseForslag::class.java,
            )

        assertThat(getResponse).containsExactlyElementsOf(forventedeAdresser)
        assertThat(postResponse).containsExactlyElementsOf(forventedeAdresser)
    }

    @Test
    fun `Finnes det soknader som er for gamle skal disse slettes og ikke returneres`() {
        val soknadId1 = createMetadataAndSoknad(nowMinusDays(10), INNSENDING_FEILET, personId = USER_ID)
        val soknadId2 = createMetadataAndSoknad(nowMinusDays(10), OPPRETTET, personId = USER_ID)
        createMetadataAndSoknad(nowMinusDays(20), INNSENDING_FEILET, personId = USER_ID)
        createMetadataAndSoknad(nowMinusDays(15), OPPRETTET, personId = USER_ID)

        metadataRepository.findAll().also { assertThat(it).hasSize(4) }

        doGet(
            uri = URL,
            responseBodyClass = SessionResponse::class.java,
        ).also { dto ->
            assertThat(dto.open)
                .hasSize(2)
                .allMatch { it.soknadId == soknadId1 || it.soknadId == soknadId2 }
        }

        metadataRepository.findAll().also {
            assertThat(it)
                .hasSize(2)
                .allMatch { it.soknadId == soknadId1 || it.soknadId == soknadId2 }
        }
    }

    companion object {
        private const val URL = "/informasjon/session"
        private const val ADRESSESOK_URL = "/informasjon/adressesok"
    }

    private fun createMetadataAndSoknad(
        opprettet: LocalDateTime,
        status: SoknadStatus,
        sendtInn: LocalDateTime = LocalDateTime.now(),
        personId: String,
    ): UUID {
        val soknadId = metadataRepository.createMetadata(opprettet, status, sendtInn = sendtInn, personId = personId)
        opprettSoknad(id = soknadId).also { soknadRepository.save(it) }

        return soknadId
    }
}
