package no.nav.sosialhjelp.soknad.slack

import no.nav.sosialhjelp.soknad.v2.metadata.SoknadMetadataRepository
import no.nav.sosialhjelp.soknad.v2.opprettSoknadMetadata
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jdbc.test.autoconfigure.DataJdbcTest
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase
import org.springframework.data.repository.findByIdOrNull
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.annotation.Transactional

@DataJdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional
@ActiveProfiles("test", "test-container")
class SlackVarselRepositoryTest {
    @Autowired
    private lateinit var slackVarselRepository: SlackVarselRepository

    @Autowired
    private lateinit var metadataRepository: SoknadMetadataRepository

    @Test
    fun `Lagre og hente SlackVarsel for soknadId`() {
        val metadata = metadataRepository.save(opprettSoknadMetadata())
        val varsel = SlackVarsel(soknadId = metadata.soknadId, messageTimestamp = "1712345678.000100")

        slackVarselRepository.save(varsel)

        assertThat(slackVarselRepository.existsById(metadata.soknadId)).isTrue()
        val lagret = slackVarselRepository.findByIdOrNull(metadata.soknadId)
        assertThat(lagret).isNotNull
        assertThat(lagret!!.soknadId).isEqualTo(metadata.soknadId)
        assertThat(lagret.messageTimestamp).isEqualTo("1712345678.000100")
    }

    @Test
    fun `Sletting av SoknadMetadata sletter tilhorende SlackVarsel`() {
        val metadata = metadataRepository.save(opprettSoknadMetadata())
        slackVarselRepository.save(SlackVarsel(soknadId = metadata.soknadId, messageTimestamp = "1712345678.000100"))
        assertThat(slackVarselRepository.existsById(metadata.soknadId)).isTrue()

        metadataRepository.deleteById(metadata.soknadId)

        assertThat(slackVarselRepository.existsById(metadata.soknadId)).isFalse()
    }
}
