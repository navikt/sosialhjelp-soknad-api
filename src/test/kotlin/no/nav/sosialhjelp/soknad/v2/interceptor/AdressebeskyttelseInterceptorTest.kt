package no.nav.sosialhjelp.soknad.v2.interceptor

import com.nimbusds.jwt.SignedJWT
import com.ninjasquad.springmockk.MockkBean
import com.ninjasquad.springmockk.MockkSpyBean
import io.mockk.clearAllMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import no.nav.security.mock.oauth2.MockOAuth2Server
import no.nav.sosialhjelp.soknad.MockOAuth2Initializer
import no.nav.sosialhjelp.soknad.app.exceptions.SoknadApiError
import no.nav.sosialhjelp.soknad.app.exceptions.SoknadApiErrorType
import no.nav.sosialhjelp.soknad.app.security.texas.TexasClient
import no.nav.sosialhjelp.soknad.app.security.texas.TokenResponse
import no.nav.sosialhjelp.soknad.app.subjecthandler.TokenUtils
import no.nav.sosialhjelp.soknad.personalia.person.HentPersonClient
import no.nav.sosialhjelp.soknad.personalia.person.PersonService
import no.nav.sosialhjelp.soknad.personalia.person.dto.AdressebeskyttelseDto
import no.nav.sosialhjelp.soknad.personalia.person.dto.Gradering
import no.nav.sosialhjelp.soknad.personalia.person.dto.Gradering.STRENGT_FORTROLIG
import no.nav.sosialhjelp.soknad.personalia.person.dto.Gradering.UGRADERT
import no.nav.sosialhjelp.soknad.personalia.person.dto.PersonAdressebeskyttelseDto
import no.nav.sosialhjelp.soknad.v2.integrationtest.AbstractIntegrationTest.Companion.USER_ID
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadMetadataRepository
import no.nav.sosialhjelp.soknad.v2.opprettSoknad
import no.nav.sosialhjelp.soknad.v2.opprettSoknadMetadata
import no.nav.sosialhjelp.soknad.v2.soknad.SoknadRepository
import no.nav.sosialhjelp.soknad.v2.soknad.SoknadService
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.ContextConfiguration
import org.springframework.test.web.reactive.server.WebTestClient
import org.springframework.test.web.reactive.server.expectBody
import java.util.UUID

@Import(TestCacheConfig::class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ContextConfiguration(initializers = [MockOAuth2Initializer::class])
@AutoConfigureWebTestClient(timeout = "PT36000S")
@ActiveProfiles("no-redis", "test", "test-container")
class AdressebeskyttelseInterceptorTest {
    @Autowired
    private lateinit var soknadService: SoknadService

    @Autowired
    private lateinit var soknadMetadataRepository: SoknadMetadataRepository

    @Autowired
    private lateinit var soknadRepository: SoknadRepository

    @Autowired
    private lateinit var webClient: WebTestClient

    @MockkSpyBean
    private lateinit var personService: PersonService

    @MockkBean
    private lateinit var hentPersonClient: HentPersonClient

    @MockkSpyBean
    private lateinit var adressebeskyttelseInterceptor: AdressebeskyttelseInterceptor

    @MockkBean
    private lateinit var texasClient: TexasClient

    @Value("\${idporten.audience}")
    protected lateinit var idportenAudience: String

    @Suppress("SpringJavaInjectionPointsAutowiringInspection")
    @Autowired
    protected lateinit var mockOAuth2Server: MockOAuth2Server

    protected lateinit var token: SignedJWT

    protected lateinit var soknadId: UUID

    @BeforeEach
    fun before() {
        clearAllMocks()
        soknadMetadataRepository.deleteAll()
        coEvery { hentPersonClient.hentAdressebeskyttelse() } returns createAdressebeskyttelseDto(STRENGT_FORTROLIG)
        token =
            mockOAuth2Server.issueToken(
                "idporten",
                USER_ID,
                idportenAudience,
                claims =
                    mapOf(
                        "acr" to "idporten-loa-high",
                        "client_id" to idportenAudience,
                    ),
            )
        every { texasClient.validateToken(any(), any()) } returns
            TokenResponse
                .ValidationResponse(true)
                .apply {
                    claims.putAll(
                        mapOf(
                            "acr" to "idporten-loa-high",
                            "sub" to USER_ID,
                            "aud" to "someaudience",
                        ),
                    )
                }
    }

    @AfterEach
    fun teardown() {
        verify(exactly = 1) { adressebeskyttelseInterceptor.preHandle(any(), any(), any()) }
        clearAllMocks()
    }

    @Test
    fun `Kall til Session skal kaste exception ved adressebeskyttelse`() {
        webClient
            .doGetFullReponse(
                uri = "/informasjon/session",
                token = token,
            ).expectStatus()
            .isForbidden
            .expectBody<SoknadApiError>()
            .returnResult()
            .responseBody
            .also { assertThat(it?.error).isEqualTo(SoknadApiErrorType.NoAccess) }

        verify(exactly = 0) { personService.onSendSoknadHasAdressebeskyttelse(any()) }
        verify(exactly = 1) { personService.hasAdressebeskyttelse(any()) }
    }

    @Test
    fun `Kall til et annet endepunkt med adressebeskyttelse skal returnere FORBIDDEN`() {
        coEvery { hentPersonClient.hentAdressebeskyttelse() } returns createAdressebeskyttelseDto(STRENGT_FORTROLIG)

        webClient
            .doPostFullResponse(
                uri = "/soknad/create",
                token = token,
            ).expectStatus()
            .isForbidden
            .expectBody<SoknadApiError>()
            .returnResult()
            .responseBody
            .also { soknadApiError ->
                assertThat(soknadApiError?.error).isEqualTo(SoknadApiErrorType.NoAccess)
            }

        verify(exactly = 0) { personService.onSendSoknadHasAdressebeskyttelse(any()) }
        verify(exactly = 1) { personService.hasAdressebeskyttelse(any()) }
    }

    @Test
    fun `Send soknad skal ikke hente fra cache`() {
        val uuid = UUID.randomUUID()

        webClient
            .doPostFullResponse(
                uri = "/soknad/$uuid/send",
                token = token,
            ).expectStatus()
            .isForbidden
            .expectBody<SoknadApiError>()
            .returnResult()
            .responseBody
            .also { soknadApiError ->
                assertThat(soknadApiError?.error).isEqualTo(SoknadApiErrorType.NoAccess)
            }

        verify(exactly = 1) { personService.onSendSoknadHasAdressebeskyttelse(any()) }
        verify(exactly = 0) { personService.hasAdressebeskyttelse(any()) }
    }

    @Test
    fun `HasAdressebeskyttelse skal fjerne eksisterende soknader`() {
        mockkObject(TokenUtils)

        val metadata =
            opprettSoknadMetadata()
                .also { metadata -> soknadMetadataRepository.save(metadata) }
                .let { metadata -> opprettSoknad(id = metadata.soknadId) }
                .also { soknad -> soknadRepository.save(soknad) }

        every { TokenUtils.getToken() } returns "test-token"
        every { TokenUtils.getUserIdFromToken() } returns metadata.eierPersonId

        soknadService.findOpenSoknadIds(metadata.eierPersonId).also { assertThat(it).hasSize(1) }

        webClient
            .doGetFullReponse(
                uri = "/informasjon/session",
                token = token,
            ).expectStatus()
            .isForbidden
            .expectBody<SoknadApiError>()
            .returnResult()
            .responseBody
            .also { assertThat(it?.error).isEqualTo(SoknadApiErrorType.NoAccess) }

        soknadService.findOpenSoknadIds(metadata.eierPersonId).also { assertThat(it).isEmpty() }
        soknadMetadataRepository.findAll().also { assertThat(it).isEmpty() }

        verify(exactly = 0) { personService.onSendSoknadHasAdressebeskyttelse(any()) }
        verify(exactly = 1) { personService.hasAdressebeskyttelse(any()) }

        unmockkObject(TokenUtils)
    }
}

private fun createAdressebeskyttelseDto(gradering: Gradering = UGRADERT): PersonAdressebeskyttelseDto = PersonAdressebeskyttelseDto(listOf(AdressebeskyttelseDto(gradering)))

private fun WebTestClient.doGetFullReponse(
    uri: String,
    token: SignedJWT,
): WebTestClient.ResponseSpec =
    get()
        .uri(uri)
        .header("Authorization", "Bearer ${token.serialize()}")
        .accept(MediaType.APPLICATION_JSON)
        .exchange()

private fun WebTestClient.doPostFullResponse(
    uri: String,
    token: SignedJWT,
): WebTestClient.ResponseSpec =
    post()
        .uri(uri)
        .header("Authorization", "Bearer ${token.serialize()}")
        .contentType(MediaType.APPLICATION_JSON)
        .accept(MediaType.APPLICATION_JSON)
        .exchange()
