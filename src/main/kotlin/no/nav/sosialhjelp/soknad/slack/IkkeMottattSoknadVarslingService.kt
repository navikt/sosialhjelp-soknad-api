package no.nav.sosialhjelp.soknad.slack

import no.nav.sosialhjelp.soknad.app.LoggingUtils.logger
import no.nav.sosialhjelp.soknad.v2.metadata.SoknadMetadata
import org.springframework.beans.factory.annotation.Value
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import java.time.format.DateTimeFormatter
import java.util.UUID

@Service
class IkkeMottattSoknadVarslingService(
    private val slackClient: SlackClient,
    private val slackVarselRepository: SlackVarselRepository,
    @param:Value("\${slack.adminpanel-url}")
    private val adminpanelUrl: String,
) {
    fun varsleNyIkkeMottatt(metadata: SoknadMetadata) {
        runCatching {
            if (slackVarselRepository.existsById(metadata.soknadId)) return
            val melding = lagIkkeMottattMelding(metadata)
            val timestamp = slackClient.postMessage(melding)
            if (!timestamp.isNullOrBlank()) {
                slackVarselRepository.save(
                    SlackVarsel(
                        soknadId = metadata.soknadId,
                        messageTimestamp = timestamp,
                    ),
                )
            }
        }.onFailure { e ->
            log.error("Feil ved Slack-varsling for ikke-mottatt soknadId=${metadata.soknadId}", e)
        }
    }

    fun varsleSakAvklart(
        soknadId: UUID,
        aarsak: String,
    ) {
        val messageTimestamp =
            runCatching { slackVarselRepository.findByIdOrNull(soknadId)?.messageTimestamp }
                .onFailure { e -> log.error("Feil ved henting av Slack-varsel for soknadId=$soknadId", e) }
                .getOrNull() ?: return

        runCatching {
            slackClient.addReaction(messageTimestamp, RESOLVED_EMOJI)
        }.onFailure { e ->
            log.error("Feil ved legging til Slack-reaksjon for soknadId=$soknadId", e)
        }

        runCatching {
            slackClient.postMessage(":white_check_mark: Sak løst: $aarsak", threadTimestamp = messageTimestamp)
        }.onFailure { e ->
            log.error("Feil ved posting av tråd-svar i Slack for soknadId=$soknadId", e)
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
