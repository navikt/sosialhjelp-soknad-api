package no.nav.sosialhjelp.soknad.v2.scheduled.jobs

import no.nav.sosialhjelp.soknad.app.LoggingUtils.logger
import no.nav.sosialhjelp.soknad.innsending.digisosapi.FiksReadClient
import no.nav.sosialhjelp.soknad.metrics.SoknadMottattMetricsService
import no.nav.sosialhjelp.soknad.slack.IkkeMottattSoknadVarslingService
import no.nav.sosialhjelp.soknad.v2.metadata.GAMMEL_SOKNAD_ARBEIDSDAGER
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadMetadata
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadMetadataService
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadStatus
import no.nav.sosialhjelp.soknad.v2.scheduled.AbstractJob
import no.nav.sosialhjelp.soknad.v2.scheduled.LeaderElection
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import org.springframework.web.reactive.function.client.WebClientResponseException

@Component
class SjekkStatusSendtJob(
    leaderElection: LeaderElection,
    private val metadataJobService: SoknadMetadataService,
    private val metricsService: SoknadMottattMetricsService,
    private val fiksReadClient: FiksReadClient,
    private val varslingService: IkkeMottattSoknadVarslingService,
) : AbstractJob(leaderElection, JOB_NAME, logger) {
    // TODO Hver 4 time (MIDLERTIDIG 5 min for preprod-testing — sett tilbake til "0 0 */1 * * MON-FRI" før merge)
    @Scheduled(cron = "0 */5 * * * *")
    fun doCheckSoknaderStatusSendt() {
        doInJob {
            val soknaderTooOld = metadataJobService.findOldSoknaderStatusSendt()

            if (soknaderTooOld.isNotEmpty()) {
                logger.info("Fant ${soknaderTooOld.size} soknader med status SENDT som er eldre enn $GAMMEL_SOKNAD_ARBEIDSDAGER arbeidsdager. Sjekker om de har innsynsfil.")

                val innsynsfilStatus = soknaderTooOld.associateWith { it.hasInnsynsfil() }
                val soknaderHasInnsynsfil = innsynsfilStatus.filterValues { it == true }.keys
                val soknaderUtenInnsynsfil = innsynsfilStatus.filterValues { it == false }.keys

                if (soknaderHasInnsynsfil.isNotEmpty()) {
                    logger.info("Fant ${soknaderHasInnsynsfil.size} soknader med status SENDT som har innsynsfil. Markerer som MOTTATT_FSL.")
                    soknaderHasInnsynsfil.forEach { it.markAsMottatt() }
                }

                if (soknaderUtenInnsynsfil.isNotEmpty()) {
                    logger.info("Fant ${soknaderUtenInnsynsfil.size} soknader med status SENDT som ikke har innsynsfil. Sjekk Slack-varsling for mer informasjon.")
                    soknaderUtenInnsynsfil.forEach { varslingService.varsleNyIkkeMottatt(it) }
                }
            }

            metadataJobService
                .findOldSoknaderStatusSendt()
                .also { metricsService.setAntallGamleSoknaderStatusSendt(it.size) }
        }
    }

    // finnes digisosSak.digisosSoker.metadata - så finnes også innsynsfilen
    private fun SoknadMetadata.hasInnsynsfil(): Boolean? =
        runCatching { fiksReadClient.getDigisosSakMedSporingsId(getDigisosId()).digisosSoker?.metadata != null }
            .getOrElse { e ->
                if (e.cause is WebClientResponseException.NotFound) {
                    logger.warn("DigisosSak ikke funnet hos Fiks (404). Behandler som manglende innsynsfil. digisosId=$digisosId")
                    false
                } else {
                    logger.error("Feil ved henting av DigisosSak fra Fiks. digisosId=$digisosId", e)
                    null
                }
            }

    private fun SoknadMetadata.markAsMottatt() {
        runCatching { metadataJobService.updateSoknadStatus(soknadId, SoknadStatus.MOTTATT_FSL) }
            .onSuccess { varslingService.varsleSakAvklart(soknadId, "Mottatt av fagsystem (innsynsfil)") }
            .onFailure { e -> logger.error("Feil ved oppdatering av soknadId=$soknadId til status MOTTATT_FSL", e) }
    }

    private fun SoknadMetadata.getDigisosId() = digisosId ?: error("Soknad med id $soknadId har status SENDT, men digisosId er null. Kan ikke sjekke om innsynsfil finnes.")

    companion object {
        private val logger by logger()
        private val JOB_NAME = "Sjekk soknader ikke mottatt av FS"
    }
}
