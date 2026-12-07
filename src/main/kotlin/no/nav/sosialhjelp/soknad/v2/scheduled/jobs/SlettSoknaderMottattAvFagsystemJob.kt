package no.nav.sosialhjelp.soknad.v2.scheduled.jobs

import no.nav.sosialhjelp.soknad.app.LoggingUtils.logger
import no.nav.sosialhjelp.soknad.innsending.digisosapi.DigisosApiJobService
import no.nav.sosialhjelp.soknad.slack.IkkeMottattSoknadVarslingService
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadMetadata
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadMetadataService
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadStatus.MOTTATT_FSL
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadStatus.SENDT
import no.nav.sosialhjelp.soknad.v2.scheduled.AbstractJob
import no.nav.sosialhjelp.soknad.v2.scheduled.LeaderElection
import no.nav.sosialhjelp.soknad.v2.soknad.SoknadJobService
import org.springframework.context.annotation.Profile
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.util.UUID

@Profile("!local")
@Component
class SlettSoknaderMottattAvFagsystemJob(
    leaderElection: LeaderElection,
    private val metadataJobService: SoknadMetadataService,
    private val soknadJobService: SoknadJobService,
    private val digisosApiService: DigisosApiJobService,
    private val varslingService: IkkeMottattSoknadVarslingService,
) : AbstractJob(leaderElection, "Slette mottatte soknader", logger) {
    @Scheduled(cron = "0 */10 * * * *")
    fun slettSoknaderSomErMottattAvFagsystem() = doInJob { findAndDeleteMottatteSoknader() }

    private fun findAndDeleteMottatteSoknader() {
        val metadatas = metadataJobService.findMetadataForStatus(SENDT)

        metadatas
            .mapNotNull { metadata -> metadata.getDigisosId() }
            .let { digisosIdsSendt -> digisosApiService.getDigisosIdsStatusMottatt(digisosIdsSendt) }
            .let { digisosIdsMottatt -> metadatas.filter { digisosIdsMottatt.contains(it.digisosId) } }
            .also { mottatteMetadatas -> handleMottatteSoknader(mottatteMetadatas) }
    }

    // Kastes det exception her...
    // ... vil det stoppe opp oppdateringen for mange andre objekter også
    private fun SoknadMetadata.getDigisosId(): UUID? =
        digisosId.also { if (digisosId == null) logger.error("DigisosId er null for $soknadId") }

    private fun handleMottatteSoknader(mottatteMetadatas: List<SoknadMetadata>) {
        if (mottatteMetadatas.isNotEmpty()) {
            val mottatteIds = mottatteMetadatas.map { it.soknadId }
            soknadJobService.deleteSoknaderByIds(mottatteIds)
            logger.info("Slettet ${mottatteIds.size} med status MOTTATT hos FIKS")
            mottatteMetadatas.forEach { metadata ->
                metadataJobService.updateSoknadStatus(metadata.soknadId, MOTTATT_FSL)
                varslingService.varsleLost(metadata, "Mottatt av fagsystem")
            }
        }
    }

    companion object {
        private val logger by logger()
    }
}
