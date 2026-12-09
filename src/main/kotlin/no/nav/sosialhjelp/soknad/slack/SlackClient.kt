package no.nav.sosialhjelp.soknad.slack

import com.fasterxml.jackson.annotation.JsonInclude
import com.fasterxml.jackson.annotation.JsonProperty
import io.netty.channel.ChannelOption
import no.nav.sosialhjelp.soknad.app.LoggingUtils.logger
import no.nav.sosialhjelp.soknad.app.client.config.configureWebClientBuilder
import no.nav.sosialhjelp.soknad.app.client.config.createDefaultHttpClient
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.stereotype.Component
import org.springframework.web.reactive.function.client.WebClient
import org.springframework.web.reactive.function.client.bodyToMono
import java.time.Duration

@Component
class SlackClient(
    @param:Value("\${slack.bot-token:}") private val botToken: String,
    @param:Value("\${slack.channel-id:}") private val channelId: String,
    @param:Value("\${slack.api-base-url:https://slack.com/api}") private val baseUrl: String,
    webClientBuilder: WebClient.Builder,
) {
    private val isEnabled: Boolean = botToken.isNotBlank() && channelId.isNotBlank()

    private val webClient: WebClient =
        webClientBuilder
            .configureWebClientBuilder(
                createDefaultHttpClient()
                    .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, Duration.ofSeconds(5).toMillis().toInt())
                    .responseTimeout(Duration.ofSeconds(10)),
            ).baseUrl(baseUrl)
            .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            .build()

    fun postMessage(
        text: String,
        threadTs: String? = null,
    ): String? {
        if (!isEnabled) {
            log.debug("Hopper over chat.postMessage: Slack-varsling er deaktivert (mangler SLACK_BOT_TOKEN eller SLACK_CHANNEL_ID)")
            return null
        }

        val response =
            webClient
                .post()
                .uri("/chat.postMessage")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $botToken")
                .bodyValue(
                    SlackPostMessageRequest(
                        channel = channelId,
                        text = text,
                        threadTs = threadTs,
                    ),
                ).retrieve()
                .bodyToMono<SlackPostMessageResponse>()
                .block()

        if (response == null || !response.ok) {
            log.error("Feil ved sending av Slack-melding (chat.postMessage): error=${response?.error}")
            return null
        }

        return response.ts
    }

    fun addReaction(
        timestamp: String,
        emojiName: String,
    ) {
        if (!isEnabled) {
            log.debug("Hopper over reactions.add: Slack-varsling er deaktivert (mangler SLACK_BOT_TOKEN eller SLACK_CHANNEL_ID)")
            return
        }

        val response =
            webClient
                .post()
                .uri("/reactions.add")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $botToken")
                .bodyValue(
                    SlackAddReactionRequest(
                        channel = channelId,
                        timestamp = timestamp,
                        name = emojiName,
                    ),
                ).retrieve()
                .bodyToMono<SlackApiResponse>()
                .block()

        if (response == null) {
            log.error("Tom respons fra Slack (reactions.add)")
            return
        }

        if (!response.ok) {
            if (response.error == ALREADY_REACTED) {
                log.debug("Reaksjon '$emojiName' finnes allerede på melding ts=$timestamp")
            } else {
                log.error("Feil ved legging til Slack-reaksjon (reactions.add): error=${response.error}")
            }
        }
    }

    companion object {
        private val log by logger()
        private const val ALREADY_REACTED = "already_reacted"
    }
}

private data class SlackPostMessageRequest(
    val channel: String,
    val text: String,
    @field:JsonProperty("thread_ts")
    @field:JsonInclude(JsonInclude.Include.NON_NULL)
    val threadTs: String? = null,
)

private data class SlackAddReactionRequest(
    val channel: String,
    val timestamp: String,
    val name: String,
)

private data class SlackPostMessageResponse(
    val ok: Boolean,
    val ts: String? = null,
    val error: String? = null,
)

private data class SlackApiResponse(
    val ok: Boolean,
    val error: String? = null,
)
