package no.nav.sosialhjelp.soknad.v2.metadata

import no.nav.sosialhjelp.soknad.app.LoggingUtils.logger
import no.nav.sosialhjelp.soknad.app.exceptions.SoknadFinnesIkkeException
import no.nav.sosialhjelp.soknad.app.subjecthandler.TokenUtils
import no.nav.sosialhjelp.soknad.v2.json.generate.TimestampUtil.nowWithMillis
import no.nav.sosialhjelp.soknad.v2.lifecycle.SoknadSendtInfo
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.util.UUID

const val GAMMEL_SOKNAD_ARBEIDSDAGER = 2

interface SoknadMetadataService {
    fun findMetadataForStatus(status: SoknadStatus): List<SoknadMetadata>

    fun findMetadataForStatus(status: List<SoknadStatus>): List<SoknadMetadata>

    fun updateSoknadStatus(
        soknadId: UUID,
        soknadStatus: SoknadStatus,
    )

    fun deleteAll(soknadIds: List<UUID>)

    fun findOlderThan(timestamp: LocalDateTime): List<UUID>

    fun getAllMetadataForPerson(personId: String): List<SoknadMetadata>

    fun findMetadataForPersonSendtInnAfter(
        personId: String,
        date: LocalDateTime,
    ): List<SoknadMetadata>

    fun findOldSoknaderStatusSendt(): List<SoknadMetadata>

    fun getMetadataForSoknad(soknadId: UUID): SoknadMetadata

    fun updateSlackMessageTs(
        soknadId: UUID,
        slackMessageTs: String,
    )
}

interface SoknadMetadataJobService {
    fun findMetadataForStatus(status: SoknadStatus): List<SoknadMetadata>

    fun saveMetadatas(metadatas: List<SoknadMetadata>)
}

@Component
@Transactional
class SoknadMetadataServiceImpl(
    private val metadataRepository: SoknadMetadataRepository,
) : SoknadMetadataService, SoknadMetadataJobService {
    fun createSoknadMetadata(
        soknadId: UUID,
        isKort: Boolean,
    ): SoknadMetadata {
        return SoknadMetadata(
            soknadId = soknadId,
            personId = TokenUtils.getUserIdFromToken(),
            soknadType = if (isKort) SoknadType.KORT else SoknadType.STANDARD,
        )
            .let { metadataRepository.save(it) }
    }

    @Transactional(readOnly = true)
    override fun getMetadataForSoknad(soknadId: UUID): SoknadMetadata = findMetadataOrError(soknadId)

    @Transactional(readOnly = true)
    fun getMetadatasForIds(soknadIds: List<UUID>): List<SoknadMetadata> = metadataRepository.findAllById(soknadIds)

    @Transactional(readOnly = true)
    override fun getAllMetadataForPerson(personId: String): List<SoknadMetadata> {
        return metadataRepository.findByPersonId(personId)
    }

    fun setInnsendingstidspunkt(
        soknadId: UUID,
        sendtInn: LocalDateTime,
    ): LocalDateTime {
        logger.info("Setter innsendingstidspunkt: $sendtInn")
        return findMetadataOrError(soknadId)
            .run { copy(tidspunkt = tidspunkt.copy(sendtInn = sendtInn, sistEndret = sendtInn)) }
            .also { metadataRepository.save(it) }
            .tidspunkt.sendtInn ?: error("SoknadMetadata skal ha tidspunkt for sendt inn")
    }

    fun updateSoknadSendt(
        soknadId: UUID,
        kommunenummer: String,
        digisosId: UUID,
        innsendingsTidspunkt: LocalDateTime,
    ) {
        findMetadataOrError(soknadId)
            .run {
                copy(
                    status = SoknadStatus.SENDT,
                    mottakerKommunenummer = kommunenummer,
                    digisosId = digisosId,
                    tidspunkt = tidspunkt.copy(sendtInn = innsendingsTidspunkt, sistEndret = innsendingsTidspunkt),
                )
            }
            .also { metadataRepository.save(it) }
    }

    fun updateSendingFeilet(soknadId: UUID) {
        findMetadataOrError(soknadId)
            .run { copy(status = SoknadStatus.INNSENDING_FEILET, tidspunkt = tidspunkt.copy(sendtInn = null, sistEndret = nowWithMillis())) }
            .also { metadataRepository.save(it) }
    }

    fun deleteMetadata(soknadId: UUID) {
        metadataRepository.deleteById(soknadId)
    }

    @Transactional(readOnly = true)
    fun getNumberOfSoknaderSentAfter(
        personId: String,
        minusDays: LocalDateTime,
    ): Int =
        metadataRepository.findByPersonId(personId)
            .filter {
                it.status in
                    listOf(
                        SoknadStatus.SENDT,
                        SoknadStatus.MOTTATT_FSL,
                        SoknadStatus.MANUELT_KVITTERT_UT,
                    )
            }
            .count { metadata ->
                metadata.tidspunkt.sendtInn?.isAfter(minusDays)
                    ?: error("SoknadMetadata skal ha tidspunkt for sendt inn")
            }

    @Transactional(readOnly = true)
    fun getSoknadType(soknadId: UUID): SoknadType = findMetadataOrError(soknadId).soknadType

    @Transactional
    fun updateSoknadType(
        soknadId: UUID,
        soknadType: SoknadType,
    ) {
        findMetadataOrError(soknadId)
            .run { copy(soknadType = soknadType, tidspunkt = tidspunkt.copy(sistEndret = nowWithMillis())) }
            .also { metadataRepository.save(it) }
    }

    override fun updateSoknadStatus(
        soknadId: UUID,
        soknadStatus: SoknadStatus,
    ) {
        findMetadataOrError(soknadId)
            .run { copy(status = soknadStatus, tidspunkt = tidspunkt.copy(sistEndret = nowWithMillis())) }
            .also { metadataRepository.save(it) }
    }

    override fun updateSlackMessageTs(
        soknadId: UUID,
        slackMessageTs: String,
    ) {
        metadataRepository.updateSlackMessageTs(soknadId, slackMessageTs)
    }

    @Transactional(readOnly = true)
    override fun findOlderThan(timestamp: LocalDateTime): List<UUID> {
        return metadataRepository.findSoknadIdsOlderThan(timestamp)
    }

    override fun deleteAll(soknadIds: List<UUID>) {
        metadataRepository.deleteAllById(soknadIds)
    }

    @Transactional(readOnly = true)
    fun getSoknadSendtInfo(soknadId: UUID): SoknadSendtInfo {
        return findMetadataOrError(soknadId)
            .let {
                SoknadSendtInfo(
                    digisosId = it.digisosId ?: error("DigisosId finnes ikke"),
                    isKortSoknad = it.soknadType == SoknadType.KORT,
                    navEnhetNavn = it.mottakerKommunenummer ?: error("Mottaker kommunenummer finnes ikke"),
                    innsendingTidspunkt = it.tidspunkt.sendtInn ?: error("Innsendingstidspunkt finnes ikke"),
                )
            }
    }

    @Transactional(readOnly = true)
    override fun findMetadataForStatus(status: SoknadStatus): List<SoknadMetadata> =
        metadataRepository.findMetadataByStatus(listOf(status))

    @Transactional
    override fun saveMetadatas(metadatas: List<SoknadMetadata>) {
        metadataRepository.saveAll(metadatas)
    }

    @Transactional(readOnly = true)
    override fun findMetadataForStatus(status: List<SoknadStatus>): List<SoknadMetadata> =
        metadataRepository.findMetadataByStatus(status)

    @Transactional(readOnly = true)
    override fun findMetadataForPersonSendtInnAfter(
        personId: String,
        date: LocalDateTime,
    ): List<SoknadMetadata> = metadataRepository.findInnsendteSoknaderForPersonAfter(personId, date)

    @Transactional(readOnly = true)
    override fun findOldSoknaderStatusSendt(): List<SoknadMetadata> =
        findMetadataForStatus(SoknadStatus.SENDT).filter { it.sendtInnIsOlderThanWorkingDays(GAMMEL_SOKNAD_ARBEIDSDAGER) }

    private fun findMetadataOrError(soknadId: UUID): SoknadMetadata {
        return metadataRepository.findByIdOrNull(soknadId) ?: throw SoknadFinnesIkkeException(soknadId)
    }

    companion object {
        private val logger by logger()
    }
}

private fun SoknadMetadata.sendtInnIsOlderThanWorkingDays(days: Int): Boolean =
    tidspunkt.sendtInn?.isBefore(nowWithMillis().subtractWorkingDays(days)) ?: error("Metadata mangler 'sendt_inn'")

private fun LocalDateTime.subtractWorkingDays(days: Int): LocalDateTime =
    generateSequence(minusDays(1)) { it.minusDays(1) }
        .filter { it.dayOfWeek !in weekend }
        .take(days)
        .last()

private val weekend = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
