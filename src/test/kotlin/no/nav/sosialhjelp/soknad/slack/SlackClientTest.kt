package no.nav.sosialhjelp.soknad.slack

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.web.reactive.function.client.WebClient
import org.springframework.web.reactive.function.client.WebClientResponseException

class SlackClientTest {
    private lateinit var mockWebServer: MockWebServer
    private lateinit var slackClient: SlackClient

    @BeforeEach
    fun setUp() {
        mockWebServer = MockWebServer()
        mockWebServer.start()
        slackClient =
            SlackClient(
                botToken = "xoxb-test-token",
                channelId = "C12345678",
                baseUrl = mockWebServer.url("/").toString().removeSuffix("/"),
                webClientBuilder = WebClient.builder(),
            )
    }

    @AfterEach
    fun tearDown() {
        mockWebServer.shutdown()
    }

    @Test
    fun `postMessage returnerer ts nar Slack svarer ok true`() {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .setBody("""{"ok": true, "ts": "1712345678.000100"}"""),
        )

        val ts = slackClient.postMessage("Hei fra test")

        assertThat(ts).isEqualTo("1712345678.000100")
        val request = mockWebServer.takeRequest()
        assertThat(request.path).isEqualTo("/chat.postMessage")
        assertThat(request.getHeader(HttpHeaders.AUTHORIZATION)).isEqualTo("Bearer xoxb-test-token")
        val body = request.body.readUtf8()
        assertThat(body).contains(""""channel":"C12345678"""")
        assertThat(body).contains(""""text":"Hei fra test"""")
        assertThat(body).doesNotContain("thread_ts")
    }

    @Test
    fun `postMessage sender thread_ts nar oppgitt`() {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .setBody("""{"ok": true, "ts": "1712345678.000200"}"""),
        )

        val timestamp = slackClient.postMessage("Svar i tråd", threadTimestamp = "1712345678.000100")

        assertThat(timestamp).isEqualTo("1712345678.000200")
        val body = mockWebServer.takeRequest().body.readUtf8()
        assertThat(body).contains(""""thread_ts":"1712345678.000100"""")
    }

    @Test
    fun `postMessage returnerer null nar Slack svarer ok false`() {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .setBody("""{"ok": false, "error": "channel_not_found"}"""),
        )

        val ts = slackClient.postMessage("Hei")

        assertThat(ts).isNull()
    }

    @Test
    fun `postMessage kaster exception ved HTTP-feil`() {
        mockWebServer.enqueue(MockResponse().setResponseCode(500).setBody("Internal Server Error"))

        assertThatThrownBy { slackClient.postMessage("Hei") }
            .isInstanceOf(WebClientResponseException::class.java)
    }

    @Test
    fun `addReaction sender forventet innhold`() {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .setBody("""{"ok": true}"""),
        )

        slackClient.addReaction("1712345678.000100", "white_check_mark")

        val request = mockWebServer.takeRequest()
        assertThat(request.path).isEqualTo("/reactions.add")
        assertThat(request.getHeader(HttpHeaders.AUTHORIZATION)).isEqualTo("Bearer xoxb-test-token")
        val body = request.body.readUtf8()
        assertThat(body).contains(""""channel":"C12345678"""")
        assertThat(body).contains(""""timestamp":"1712345678.000100"""")
        assertThat(body).contains(""""name":"white_check_mark"""")
    }

    @Test
    fun `addReaction handterer already_reacted uten a kaste`() {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .setBody("""{"ok": false, "error": "already_reacted"}"""),
        )

        slackClient.addReaction("1712345678.000100", "white_check_mark")

        assertThat(mockWebServer.requestCount).isEqualTo(1)
    }

    @Test
    fun `klient sender ikke kall når token eller channelId mangler`() {
        val disabledClient =
            SlackClient(
                botToken = "",
                channelId = "C12345678",
                baseUrl = mockWebServer.url("/").toString().removeSuffix("/"),
                webClientBuilder = WebClient.builder(),
            )

        assertThat(disabledClient.postMessage("Skal ikke sendes")).isNull()
        disabledClient.addReaction("1712345678.000100", "white_check_mark")

        assertThat(mockWebServer.requestCount).isZero()
    }
}
