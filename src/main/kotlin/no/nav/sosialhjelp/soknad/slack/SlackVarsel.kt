package no.nav.sosialhjelp.soknad.slack

import no.nav.sosialhjelp.soknad.v2.config.repository.DomainRoot
import no.nav.sosialhjelp.soknad.v2.config.repository.UpsertRepository
import no.nav.sosialhjelp.soknad.v2.json.generate.TimestampUtil.nowWithMillis
import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Table
import org.springframework.data.repository.ListCrudRepository
import org.springframework.stereotype.Repository
import java.time.LocalDateTime
import java.util.UUID

@Repository
interface SlackVarselRepository :
    UpsertRepository<SlackVarsel>,
    ListCrudRepository<SlackVarsel, UUID>

@Table("slack_varsel")
data class SlackVarsel(
    @Id val soknadId: UUID,
    // Slacks unike meldings-ID ("ts", f.eks. "1712345678.000100") som kreves eksakt som streng for reaksjoner og trådsvar
    val messageId: String,
    val opprettet: LocalDateTime = nowWithMillis(),
) : DomainRoot {
    override fun getDbId() = soknadId
}
