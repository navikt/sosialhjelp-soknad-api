package no.nav.sosialhjelp.soknad.v2.config.repository

import org.postgresql.util.PSQLException
import org.springframework.data.jdbc.core.JdbcAggregateTemplate
import java.sql.SQLException
import java.util.UUID

/**
 * Rot-objektet for et aggregat.
 * dbId vil være den unike id'en i databasen uavhengig av semantisk forhold 1-1 eller 1-n
 */
interface DomainRoot {
    fun getDbId(): UUID
}

/**
 * UpsertRepository er et fragment interface med egen implementasjon.
 * Overskriver signaturen til ListCrudRepository, slik at disse metodene erstatter default.
 */
interface UpsertRepository<T : DomainRoot> {
    fun <S : T> save(s: S): S

    fun <S : T> saveAll(entities: Iterable<S>): List<S>
}

class UpsertRepositoryImpl<T : DomainRoot>(
    private val template: JdbcAggregateTemplate,
) : UpsertRepository<T> {
    override fun <S : T> save(s: S): S =
        withSafePersistenceErrors(s) {
            when (template.existsById(s.getDbId(), s.javaClass)) {
                true -> template.update(s)
                false -> template.insert(s)
            }
        }

    override fun <S : T> saveAll(entities: Iterable<S>): List<S> = template.saveAll(entities).toList()
}

internal fun <T> withSafePersistenceErrors(
    element: DomainRoot,
    persist: () -> T,
): T =
    try {
        persist()
    } catch (failure: Exception) {
        val causes = generateSequence<Throwable>(failure) { it.cause }.toList()
        val sqlErrors = causes.filterIsInstance<SQLException>()
        val serverError =
            sqlErrors
                .asSequence()
                .flatMap { generateSequence(it) { error -> error.nextException } }
                .filterIsInstance<PSQLException>()
                .firstNotNullOfOrNull { it.serverErrorMessage }
        val message =
            buildString {
                append("Save failed for element: ${element.javaClass.name} with id: ${element.getDbId()}")
                append("; causes=${causes.joinToString(" -> ") { it.javaClass.name }}")
                (serverError?.sqlState ?: sqlErrors.firstOrNull()?.sqlState)?.let { append("; sqlState=$it") }
                serverError?.table?.let { append("; table=$it") }
                serverError?.constraint?.let { append("; constraint=$it") }
            }
        throw RuntimeException(message).apply { stackTrace = failure.stackTrace }
    }
