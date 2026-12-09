package no.nav.sosialhjelp.soknad.v2.register.fetchers.person

import kotlinx.coroutines.test.runTest
import no.nav.sosialhjelp.soknad.app.subjecthandler.UserContextElement
import no.nav.sosialhjelp.soknad.v2.kontakt.KontaktRepository
import no.nav.sosialhjelp.soknad.v2.kontakt.MatrikkelAdresse
import no.nav.sosialhjelp.soknad.v2.kontakt.VegAdresse
import no.nav.sosialhjelp.soknad.v2.register.fetchers.AbstractPersonDataFetcherTest
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.fail
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.repository.findByIdOrNull

class AdresseFetcherTest : AbstractPersonDataFetcherTest() {
    @Autowired
    private lateinit var kontaktRepository: KontaktRepository

    @Test
    suspend fun `Hente fra PDL skal lagre data i db`() =
        runTest(UserContextElement("token", "05058548523")) {
            val dto = createAnswerForHentPersonUgift().bostedsadresse?.let { it[0].vegadresse } ?: fail("Fant ikke adresse")

            fetchPerson.fetchAndSave(soknad.id)

            kontaktRepository
                .findByIdOrNull(soknad.id)
                ?.adresser
                ?.folkeregistrert
                ?.let {
                    val vegAdresse = it as VegAdresse
                    assertThat(vegAdresse.gatenavn).isEqualTo(dto.adressenavn)
                    assertThat(vegAdresse.postnummer).isEqualTo(dto.postnummer)
                }
                ?: fail("Fant ikke Kontakt for soknad")
        }

    @Test
    suspend fun `Hente person med matrikkeladresse skal lagres i db`() =
        runTest(UserContextElement("token", "05058548523")) {
            val dto = createAnswerForHentPersonUgiftMedMatrikkelAdresse()

            fetchPerson.fetchAndSave(soknad.id)

            kontaktRepository.findByIdOrNull(soknad.id)?.adresser?.folkeregistrert?.let {
                assertThat(it).isInstanceOf(MatrikkelAdresse::class.java)
                assertThat((it as MatrikkelAdresse).gaardsnummer).isEqualTo(dto.matrikkelnummer?.gaardsnummer)
            }
                ?: fail("Fant ikke Kontakt i db")
        }
}
