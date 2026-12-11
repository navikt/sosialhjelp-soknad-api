package no.nav.sosialhjelp.soknad.slack

import no.nav.sosialhjelp.soknad.v2.config.repository.DomainRoot
import no.nav.sosialhjelp.soknad.v2.config.repository.UpsertRepository
import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Table
import org.springframework.data.repository.ListCrudRepository
import org.springframework.stereotype.Repository
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.UUID

@Repository
interface SlackVarselRepository :
    UpsertRepository<SlackVarsel>,
    ListCrudRepository<SlackVarsel, UUID>

@Table("slack_varsel")
data class SlackVarsel(
    @Id val soknadId: UUID,
    val messageTimestamp: String,
    val opprettet: LocalDateTime = LocalDateTime.now().truncatedTo(ChronoUnit.MILLIS),
) : DomainRoot {
    override fun getDbId() = soknadId
}
