package no.nav.sosialhjelp.soknad.slack

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jdbc.test.autoconfigure.DataJdbcTest
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase
import org.springframework.data.repository.findByIdOrNull
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@DataJdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional
@ActiveProfiles("test", "test-container")
class SlackVarselRepositoryTest {
    @Autowired
    private lateinit var slackVarselRepository: SlackVarselRepository

    @Test
    fun `Lagre og hente SlackVarsel for soknadId`() {
        val soknadId = UUID.randomUUID()
        val varsel = SlackVarsel(soknadId = soknadId, messageTimestamp = "1712345678.000100")

        slackVarselRepository.save(varsel)

        assertThat(slackVarselRepository.existsById(soknadId)).isTrue()
        val lagret = slackVarselRepository.findByIdOrNull(soknadId)
        assertThat(lagret).isNotNull
        assertThat(lagret!!.soknadId).isEqualTo(soknadId)
        assertThat(lagret.messageTimestamp).isEqualTo("1712345678.000100")
    }
}
