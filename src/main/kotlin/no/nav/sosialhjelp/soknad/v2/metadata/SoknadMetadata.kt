package no.nav.sosialhjelp.soknad.v2.metadata

import no.nav.sosialhjelp.soknad.v2.config.repository.DomainRoot
import no.nav.sosialhjelp.soknad.v2.config.repository.UpsertRepository
import org.springframework.data.annotation.Id
import org.springframework.data.jdbc.repository.query.Modifying
import org.springframework.data.jdbc.repository.query.Query
import org.springframework.data.relational.core.mapping.Embedded
import org.springframework.data.relational.core.mapping.Table
import org.springframework.data.repository.ListCrudRepository
import org.springframework.stereotype.Repository
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.UUID

@Repository
interface SoknadMetadataRepository :
    UpsertRepository<SoknadMetadata>,
    ListCrudRepository<SoknadMetadata, UUID> {
    @Query("select soknad_id from soknad_metadata where opprettet < :timestamp")
    fun findSoknadIdsOlderThan(timestamp: LocalDateTime): List<UUID>

    fun findByPersonId(personId: String): List<SoknadMetadata>

    @Query("select * from soknad_metadata where status in (:status)")
    fun findMetadataByStatus(status: List<SoknadStatus>): List<SoknadMetadata>

    @Query("select * from soknad_metadata where digisos_id = :digisosId")
    fun findMetadataByDigisosId(digisosId: String): SoknadMetadata?

    @Query("select * from soknad_metadata where person_id = :personId and status in ('SENDT', 'MOTTATT_FSL') and sendt_inn > :fromDate")
    fun findInnsendteSoknaderForPersonAfter(
        personId: String,
        fromDate: LocalDateTime,
    ): List<SoknadMetadata>

    @Modifying
    @Query("update soknad_metadata set slack_message_ts = :slackMessageTs where soknad_id = :soknadId")
    fun updateSlackMessageTs(
        soknadId: UUID,
        slackMessageTs: String,
    )
}

@Table
data class SoknadMetadata(
    @Id val soknadId: UUID,
    val personId: String,
    val status: SoknadStatus = SoknadStatus.OPPRETTET,
    @Embedded.Empty
    val tidspunkt: Tidspunkt = Tidspunkt(),
    val mottakerKommunenummer: String? = null,
    val digisosId: UUID? = null,
    val soknadType: SoknadType = SoknadType.STANDARD,
    val slackMessageTs: String? = null,
) : DomainRoot {
    override fun getDbId() = soknadId

    init {
        validate()
    }
}

enum class SoknadType {
    STANDARD,
    KORT,
}

data class Tidspunkt(
    val opprettet: LocalDateTime = LocalDateTime.now().truncatedTo(ChronoUnit.MILLIS),
    var sistEndret: LocalDateTime = opprettet,
    val sendtInn: LocalDateTime? = null,
)

enum class SoknadStatus {
    OPPRETTET,
    INNSENDING_FEILET,
    SENDT,
    MOTTATT_FSL,
    MANUELT_KVITTERT_UT,
}

private fun SoknadMetadata.validate() {
    if (status in listOf(SoknadStatus.SENDT, SoknadStatus.MOTTATT_FSL, SoknadStatus.MANUELT_KVITTERT_UT)) {
        if (tidspunkt.sendtInn == null) error("Mangler innsendt dato for innsendt søknad.")
        if (mottakerKommunenummer == null) error("Mangler mottaker for innsendt søknad.")
        if (digisosId == null) error("Mangler digisosId for innsendt søknad.")
        if (mottakerKommunenummer.length != 4) error("Kommunenummer ikke 4 siffer")
    }
}
