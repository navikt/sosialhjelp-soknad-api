package no.nav.sosialhjelp.soknad.v2.lifecycle

import no.nav.sbl.soknadsosialhjelp.soknad.JsonData
import no.nav.sbl.soknadsosialhjelp.soknad.JsonInternalSoknad
import no.nav.sosialhjelp.soknad.app.LoggingUtils.logger
import no.nav.sosialhjelp.soknad.metrics.VedleggskravStatistikkUtil
import no.nav.sosialhjelp.soknad.v2.SoknadValidator
import no.nav.sosialhjelp.soknad.v2.dokumentasjon.UploadClient
import no.nav.sosialhjelp.soknad.v2.json.generate.JsonInternalSoknadGenerator
import no.nav.sosialhjelp.soknad.v2.json.generate.TimestampUtil.nowWithMillis
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadMetadataServiceImpl
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadStatus
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadType
import org.springframework.stereotype.Component
import java.time.LocalDateTime
import java.util.UUID

@Component
class SendSoknadHandler(
    private val jsonGenerator: JsonInternalSoknadGenerator,
    private val validators: List<SoknadValidator>,
    private val sendSoknadManager: SendSoknadManager,
    private val metadataService: SoknadMetadataServiceImpl,
    private val soknadMottattHandler: SoknadMottattHandler,
    private val uploadClient: UploadClient,
) {
    fun doSendAndReturnInfo(
        soknadId: UUID,
    ): SoknadSendtInfo {
        validators.forEach { it.validate(soknadId) }

        val innsendingstidspunkt = metadataService.setInnsendingstidspunkt(soknadId, nowWithMillis())

        val json = jsonGenerator.createJsonInternalSoknad(soknadId).withoutVedleggUtenFilerForKort()
        val navEnhet = sendSoknadManager.getNavEnhetForSending(soknadId)

        val digisosId =
            runCatching { sendSoknadManager.doSendSoknad(soknadId, json, navEnhet.kommunenummer) }
                .onSuccess { digisosId ->
                    metadataService.updateSoknadSendt(
                        soknadId = soknadId,
                        kommunenummer = navEnhet.kommunenummer,
                        digisosId = digisosId,
                        innsendingsTidspunkt = innsendingstidspunkt,
                    )
                }.onFailure { e -> handleError(soknadId, navEnhet, e) }
                .getOrThrow()
                .also {
                    runCatching { uploadClient.delete(soknadId, keepMellomlagring = true) }
                        .onFailure { e -> logger.warn("Kunne ikke slette opplastinger for søknad $soknadId", e) }
                }

        json.checkDuplicateUtbetalinger()

        logger.info("Sendt (kort=${metadataService.isKortSoknad(soknadId)}) søknad til FIKS med DigisosId: $digisosId")

        VedleggskravStatistikkUtil.genererVedleggskravStatistikk(json)

        return metadataService.getSoknadSendtInfo(soknadId).copy(navEnhetNavn = navEnhet.enhetsnavn)
    }

    fun getDeletionDate(soknadId: UUID): LocalDateTime =
        metadataService
            .getMetadataForSoknad(soknadId)
            .run {
                when (status) {
                    SoknadStatus.INNSENDING_FEILET -> tidspunkt.opprettet.plusDays(19)
                    else -> tidspunkt.opprettet.plusDays(14)
                }
            }

    private fun handleError(
        soknadId: UUID,
        navEnhet: NavEnhetForSending,
        e: Throwable,
    ): Nothing {
        when (e) {
            is AlleredeMottattException -> {
                soknadMottattHandler.resolveSoknadMottatt(soknadId, navEnhet, e.digisosId)
            }

            is MottakPabegyntException -> {
                throw e
            }

            else -> {
                metadataService.updateSendingFeilet(soknadId)
                throw e
            }
        }
    }

    companion object {
        internal val logger by logger()
    }
}

private fun SoknadMetadataServiceImpl.isKortSoknad(soknadId: UUID) = getSoknadType(soknadId) == SoknadType.KORT

data class SoknadSendtInfo(
    val digisosId: UUID,
    val navEnhetNavn: String?,
    val isKortSoknad: Boolean,
    val innsendingTidspunkt: LocalDateTime,
)

/* I en kort søknad må man ha et vedleggobjekt for å kunne vise fram opplastingsboksen på frontend,
   men det er ikke riktig at de skal ha status VedleggKreves og dermed vises som vedleggskrav på innsyn.
   Fjerner derfor alle vedlegg som ikke har filer før søknad, PDF-er og statistikk lages.
 */
internal fun JsonInternalSoknad.withoutVedleggUtenFilerForKort(): JsonInternalSoknad {
    if (checkNotNull(soknad) { "Søknad mangler" }.data.soknadstype != JsonData.Soknadstype.KORT) return this

    SendSoknadHandler.logger.info("Søknadstype er KORT, fjerner alle vedlegg som ikke har filer")
    val vedlegg = checkNotNull(vedlegg) { "Vedlegg mangler" }
    return copy(vedlegg = vedlegg.copy(vedlegg = vedlegg.vedlegg.filter { it.filer.isNotEmpty() }))
}

private fun JsonInternalSoknad.checkDuplicateUtbetalinger() {
    val soknad = requireNotNull(soknad)
    val duplicates =
        soknad.data.okonomi.opplysninger.utbetaling
            .groupBy { listOf(it.tittel, it.utbetalingsdato, it.netto, it.brutto) }
            .filter { it.value.size > 1 }

    val totalDuplicatesCount = duplicates.values.sumOf { it.size }

    if (totalDuplicatesCount > 0) {
        SendSoknadHandler.logger.info(
            "Søknad sendt, ut av ${soknad.data.okonomi.opplysninger.utbetaling.size} " +
                "utbetaling(er) så er det $totalDuplicatesCount som er identiske utbetaling(er)",
        )
    }
}

data class NavEnhetForSending(
    val kommunenummer: String,
    val enhetsnavn: String?,
)
