package no.nav.sosialhjelp.soknad.slack

import no.nav.sosialhjelp.soknad.app.LoggingUtils.logger
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadMetadata
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadMetadataService
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import java.time.format.DateTimeFormatter

@Service
class IkkeMottattSoknadVarslingService(
    private val slackClient: SlackClient,
    private val soknadMetadataService: SoknadMetadataService,
    @param:Value("\${slack.adminpanel-url:https://www.ansatt.nav.no/sosialhjelp/adminpanel/ikke-mottatte-soknader}")
    private val adminpanelUrl: String,
) {
    fun varsleNyIkkeMottatt(metadata: SoknadMetadata) {
        if (metadata.slackMessageTs != null) return

        runCatching {
            val melding = lagIkkeMottattMelding(metadata)
            val ts = slackClient.postMessage(melding)
            if (!ts.isNullOrBlank()) {
                soknadMetadataService.updateSlackMessageTs(metadata.soknadId, ts)
            }
        }.onFailure { e ->
            log.error("Feil ved Slack-varsling for ikke-mottatt soknadId=${metadata.soknadId}", e)
        }
    }

    fun varsleLost(
        metadata: SoknadMetadata,
        aarsak: String,
    ) {
        val slackMessageTs = metadata.slackMessageTs ?: return

        runCatching {
            slackClient.addReaction(slackMessageTs, RESOLVED_EMOJI)
        }.onFailure { e ->
            log.error("Feil ved legging til Slack-reaksjon for soknadId=${metadata.soknadId}", e)
        }

        runCatching {
            slackClient.postMessage(":white_check_mark: Sak løst: $aarsak", threadTs = slackMessageTs)
        }.onFailure { e ->
            log.error("Feil ved posting av tråd-svar i Slack for soknadId=${metadata.soknadId}", e)
        }
    }

    private fun lagIkkeMottattMelding(metadata: SoknadMetadata): String {
        val innsendt = metadata.tidspunkt.sendtInn?.format(DATE_TIME_FORMATTER) ?: "Ukjent"
        return buildString {
            appendLine(":warning: *Ny ikke-mottatt søknad*")
            appendLine("• *Kommunenummer:* ${metadata.mottakerKommunenummer ?: "Ukjent"}")
            appendLine("• *Innsendt:* $innsendt")
            appendLine("• *Søknadstype:* ${metadata.soknadType}")
            appendLine("• *DigisosId:* `${metadata.digisosId}`")
            appendLine("• *SoknadId:* `${metadata.soknadId}`")
            append("<$adminpanelUrl|Åpne i adminpanel>")
        }
    }

    companion object {
        private val log by logger()
        private const val RESOLVED_EMOJI = "white_check_mark"
        private val DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")
    }
}
