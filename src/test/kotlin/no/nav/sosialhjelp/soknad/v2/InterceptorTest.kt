package no.nav.sosialhjelp.soknad.v2

import io.mockk.every
import no.nav.sosialhjelp.soknad.app.exceptions.SoknadApiError
import no.nav.sosialhjelp.soknad.app.exceptions.SoknadApiErrorType
import no.nav.sosialhjelp.soknad.app.security.texas.IdentityProvider
import no.nav.sosialhjelp.soknad.app.security.texas.TokenResponse
import no.nav.sosialhjelp.soknad.v2.familie.EktefelleInput
import no.nav.sosialhjelp.soknad.v2.familie.FamilieRepository
import no.nav.sosialhjelp.soknad.v2.familie.SivilstandInput
import no.nav.sosialhjelp.soknad.v2.familie.Sivilstatus
import no.nav.sosialhjelp.soknad.v2.integrationtest.AbstractIntegrationTest
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadMetadata
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadMetadataRepository
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadStatus
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadType
import no.nav.sosialhjelp.soknad.v2.metadata.Tidspunkt
import no.nav.sosialhjelp.soknad.v2.navn.NavnInput
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.fail
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.data.repository.findByIdOrNull
import org.springframework.http.MediaType
import org.springframework.test.web.reactive.server.expectBody
import org.springframework.web.reactive.function.BodyInserters
import java.time.LocalDateTime
import java.util.UUID

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class InterceptorTest : AbstractIntegrationTest() {
    @Autowired
    private lateinit var soknadMetadataRepository: SoknadMetadataRepository

    @Autowired
    private lateinit var familieRepository: FamilieRepository

    @Test
    fun `PUT til familie skal kaste exception hvis bruker ikke har tilgang`() {
        val soknad = soknadRepository.save(opprettSoknad(id = soknadId, eierPersonId = "69691337420"))
        val token = mockOAuth2Server.issueIdPortenToken(subject = "abc")

        val result =
            webTestClient
                .put()
                .uri("/soknad/${soknad.id}/familie/sivilstatus")
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer ${token.serialize()}")
                .body(
                    BodyInserters.fromValue(
                        SivilstandInput(Sivilstatus.GIFT, EktefelleInput("123", NavnInput(fornavn = "Ola", etternavn = "Nordmann"))),
                    ),
                ).exchange()
                .expectStatus()
                .isForbidden
                .expectBody(SoknadApiError::class.java)
                .returnResult()
                .responseBody!!

        assertThat(result.message).isEqualTo("Ikke tilgang til ressurs")
    }

    @Test
    fun `PUT til familie skal ikke kaste exception hvis bruker har tilgang`() {
        val soknad = soknadRepository.save(opprettSoknad(id = soknadId, eierPersonId = USER_ID))
        val token = mockOAuth2Server.issueIdPortenToken()

        webTestClient
            .put()
            .uri("/soknad/${soknad.id}/familie/sivilstatus")
            .accept(MediaType.APPLICATION_JSON)
            .header("Authorization", "Bearer ${token.serialize()}")
            .body(
                BodyInserters.fromValue(
                    SivilstandInput(Sivilstatus.GIFT, EktefelleInput("121337", NavnInput(fornavn = "Ola", etternavn = "Nordmann"))),
                ),
            ).exchange()
            .expectStatus()
            .isOk
            .expectBody<Any>()
            .returnResult()
            .responseBody!!

        familieRepository.findByIdOrNull(soknad.id)?.let {
            assertThat(it.ektefelle?.personId).isEqualTo("121337")
        }
            ?: fail("Finner ikke familie")
    }

    @Test
    fun `Eksternt kall til en soknad som ikke lenger har status OPPRETTET skal returnere feil`() {
        val soknadId = UUID.randomUUID()

        soknadMetadataRepository.save(
            SoknadMetadata(
                soknadId = soknadId,
                personId = USER_ID,
                status = SoknadStatus.SENDT,
                tidspunkt =
                    Tidspunkt(
                        opprettet = LocalDateTime.now().minusDays(25),
                        sendtInn = LocalDateTime.now().minusDays(20),
                    ),
                mottakerKommunenummer = "0301",
                digisosId = UUID.randomUUID(),
                soknadType = SoknadType.STANDARD,
            ),
        )

        doGetFullResponse("/soknad/$soknadId/utgifter/barneutgifter")
            .expectStatus()
            .isForbidden
            .expectBody(SoknadApiError::class.java)
            .returnResult()
            .responseBody
            .also { apiError ->
                assertThat(apiError!!.error).isEqualTo(SoknadApiErrorType.Forbidden)
            }
    }

    @Test
    fun `Admin resolve av sendt soknad skal ikke blokkeres av SoknadAccessInterceptor`() {
        val sendtSoknadId = UUID.randomUUID()

        soknadMetadataRepository.save(
            SoknadMetadata(
                soknadId = sendtSoknadId,
                personId = USER_ID,
                status = SoknadStatus.SENDT,
                tidspunkt =
                    Tidspunkt(
                        opprettet = LocalDateTime.now().minusDays(5),
                        sendtInn = LocalDateTime.now().minusDays(4),
                    ),
                mottakerKommunenummer = "0301",
                digisosId = UUID.randomUUID(),
                soknadType = SoknadType.STANDARD,
            ),
        )

        val entraToken = "valid-entra-token"
        every {
            texasClient.validateToken(IdentityProvider.ENTRA_ID.value, entraToken)
        } returns
            TokenResponse.ValidationResponse(active = true).apply {
                claims["sub"] = "admin-user"
                claims["oid"] = "admin-oid"
            }

        webTestClient
            .post()
            .uri("/admin/soknad/$sendtSoknadId/resolve")
            .header("Authorization", "Bearer $entraToken")
            .exchange()
            .expectStatus()
            .isNoContent

        assertThat(soknadMetadataRepository.findByIdOrNull(sendtSoknadId)?.status)
            .isEqualTo(SoknadStatus.MANUELT_KVITTERT_UT)
    }
}
