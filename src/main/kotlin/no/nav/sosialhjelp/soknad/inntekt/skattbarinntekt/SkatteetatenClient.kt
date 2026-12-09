package no.nav.sosialhjelp.soknad.inntekt.skattbarinntekt

import kotlinx.coroutines.reactor.awaitSingleOrNull
import no.nav.sosialhjelp.soknad.app.Constants.BEARER
import no.nav.sosialhjelp.soknad.app.LoggingUtils.logger
import no.nav.sosialhjelp.soknad.app.LoggingUtils.maskerFnr
import no.nav.sosialhjelp.soknad.app.MiljoUtils
import no.nav.sosialhjelp.soknad.app.client.config.configureWebClientBuilder
import no.nav.sosialhjelp.soknad.app.client.config.createDefaultHttpClient
import no.nav.sosialhjelp.soknad.app.security.texas.IdentityProvider
import no.nav.sosialhjelp.soknad.app.security.texas.TexasService
import no.nav.sosialhjelp.soknad.app.subjecthandler.currentUserContext
import no.nav.sosialhjelp.soknad.inntekt.skattbarinntekt.dto.SkattbarInntekt
import no.nav.sosialhjelp.soknad.inntekt.skattbarinntekt.dto.Sokedata
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.stereotype.Component
import org.springframework.web.reactive.function.client.WebClient
import org.springframework.web.reactive.function.client.WebClientResponseException
import org.springframework.web.reactive.function.client.bodyToMono
import tools.jackson.module.kotlin.jacksonObjectMapper
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Component
class SkatteetatenClient(
    @Value("\${skatteetaten_api_baseurl}") baseurl: String,
    private val texasService: TexasService,
    webClientBuilder: WebClient.Builder,
) {
    private val skatteetatenWebClient: WebClient =
        webClientBuilder
            .configureWebClientBuilder(createDefaultHttpClient())
            .baseUrl(baseurl)
            .build()

    suspend fun hentSkattbarinntekt(): SkattbarInntektResponse = runCatching { doHentSkattbarInntekt(createSokedata()) }.getOrElse { e -> handleError(e) }

    private suspend fun doHentSkattbarInntekt(sokedata: Sokedata): SkattbarInntektResponse =
        skatteetatenWebClient
            .get()
            .uri(
                "{personidentifikator}/inntekter?fraOgMed={fom}&tilOgMed={tom}",
                sokedata.identifikator,
                sokedata.fom.format(formatter),
                sokedata.tom.format(formatter),
            ).accept(MediaType.APPLICATION_JSON)
            .header(HttpHeaders.AUTHORIZATION, BEARER + getMaskinportenToken())
            .retrieve()
            .bodyToMono<String>()
            .awaitSingleOrNull()
            .also {
                if (MiljoUtils.isNonProduction()) {
                    logger.info("*** INNTEKT FRA SKATT *** : ${if (it.isNullOrBlank()) "null" else it}")
                }
            }?.let { SkattbarInntektResponse.Success(jacksonObjectMapper().readValue(it, SkattbarInntekt::class.java)) }
            ?: error("Respons fra Skatteetaten er null?")

    private fun handleError(e: Throwable): SkattbarInntektResponse =
        when (e) {
            is WebClientResponseException.NotFound -> {
                SkattbarInntektResponse.NotFound(maskerFnr(e.responseBodyAsString) ?: "ingen feilmelding")
            }

            is WebClientResponseException -> {
                val msg = "Klarer ikke hente skatteopplysninger ${maskerFnr(e.responseBodyAsString)} status ${e.statusCode}"
                SkattbarInntektResponse.Error(msg, e)
            }

            else -> {
                SkattbarInntektResponse.Error("Klarer ikke hente skatteopplysninger", e)
            }
        }

    private suspend fun createSokedata(): Sokedata =
        Sokedata(
            identifikator = currentUserContext().userId,
            fom = LocalDate.now().minusMonths(16),
//            fom = LocalDate.now().minusMonths(if (LocalDate.now().dayOfMonth > 10) 1 else 2.toLong()),
            tom = LocalDate.now(),
        )

    private fun getMaskinportenToken(): String = texasService.getToken(IdentityProvider.M2M, "skatteetaten:inntekt")

    companion object {
        private val formatter = DateTimeFormatter.ofPattern("yyyy-MM")
        private val logger by logger()
    }
}

sealed interface SkattbarInntektResponse {
    class Success(
        val inntekt: SkattbarInntekt,
    ) : SkattbarInntektResponse

    class Error(
        val error: String,
        val cause: Throwable,
    ) : SkattbarInntektResponse

    class NotFound(
        val message: String,
    ) : SkattbarInntektResponse
}
