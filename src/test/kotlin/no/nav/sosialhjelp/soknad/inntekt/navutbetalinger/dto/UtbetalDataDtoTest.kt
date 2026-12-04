package no.nav.sosialhjelp.soknad.inntekt.navutbetalinger.dto

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import tools.jackson.databind.exc.MismatchedInputException
import tools.jackson.module.kotlin.jacksonObjectMapper
import tools.jackson.module.kotlin.readValue
import java.math.BigDecimal
import java.time.LocalDate

class UtbetalDataDtoTest {
    private val mapper = jacksonObjectMapper()
    private val aktoer = mapOf("aktoertype" to "PERSON", "ident" to "test-ident")
    private val periode = mapOf("fom" to "2026-01-01", "tom" to "2026-01-31")
    private val utbetaling =
        mapOf(
            "posteringsdato" to "2026-02-01",
            "utbetaltTil" to aktoer,
            "utbetalingNettobeloep" to BigDecimal("999.50"),
            "utbetalingsmetode" to "Bankkontooverføring",
            "utbetalingsstatus" to "Utbetalt",
            "ytelseListe" to emptyList<Any>(),
        )
    private val schemas: List<Pair<Class<*>, Map<String, Any>>> =
        listOf(
            Utbetaling::class.java to utbetaling,
            Ytelse::class.java to
                mapOf(
                    "ytelsesperiode" to periode,
                    "ytelseNettobeloep" to BigDecimal("999.50"),
                    "rettighetshaver" to aktoer,
                    "skattsum" to BigDecimal.ZERO,
                    "trekksum" to BigDecimal.ZERO,
                    "ytelseskomponentersum" to BigDecimal("999.50"),
                ),
            Aktoer::class.java to aktoer,
            Ytelseskomponent::class.java to
                mapOf("ytelseskomponenttype" to "Grunnpensjon", "ytelseskomponentbeloep" to BigDecimal("999.50")),
            Skatt::class.java to mapOf("skattebeloep" to BigDecimal("99.90")),
            Trekk::class.java to mapOf("trekktype" to "Trekk", "trekkbeloep" to BigDecimal("100.00")),
            Bankkonto::class.java to mapOf("kontonummer" to "test-konto", "kontotype" to "Norsk bankkonto"),
            Periode::class.java to periode,
        )
    private val optionalFields =
        mapOf(
            Utbetaling::class.java to listOf("utbetalingsdato", "forfallsdato", "utbetalingsmelding", "utbetaltTilKonto"),
            Ytelse::class.java to
                listOf("ytelsestype", "skattListe", "trekkListe", "ytelseskomponentListe", "bilagsnummer", "refundertForOrg"),
            Aktoer::class.java to listOf("navn"),
            Ytelseskomponent::class.java to listOf("satsbeloep", "satstype", "satsantall"),
            Trekk::class.java to listOf("kreditor"),
        )

    @TestFactory
    fun `optional fields can be omitted`() =
        schemas.map { (type, properties) ->
            dynamicTest(type.simpleName) {
                assertThat(mapper.readValue(mapper.writeValueAsString(properties), type)).isNotNull()
            }
        }

    @TestFactory
    fun `optional fields cannot be explicitly null`() =
        schemas.flatMap { (type, properties) ->
            optionalFields[type].orEmpty().map { field ->
                dynamicTest("${type.simpleName}.$field null") {
                    assertThrows<MismatchedInputException> {
                        mapper.readValue(mapper.writeValueAsString(properties + (field to null)), type)
                    }
                }
            }
        }

    @TestFactory
    fun `list elements cannot be null`() =
        schemas.flatMap { (type, properties) ->
            val fields =
                when (type) {
                    Utbetaling::class.java -> listOf("ytelseListe")
                    Ytelse::class.java -> listOf("skattListe", "trekkListe", "ytelseskomponentListe")
                    else -> emptyList()
                }
            fields.map { field ->
                dynamicTest("${type.simpleName}.$field contains null") {
                    assertThrows<MismatchedInputException> {
                        mapper.readValue(mapper.writeValueAsString(properties + (field to listOf(null))), type)
                    }
                }
            }
        }

    @TestFactory
    fun `required fields cannot be omitted or null`() =
        schemas.flatMap { (type, properties) ->
            properties.keys.flatMap { field ->
                listOf(
                    dynamicTest("${type.simpleName}.$field missing") {
                        assertThrows<MismatchedInputException> {
                            mapper.readValue(mapper.writeValueAsString(properties - field), type)
                        }
                    },
                    dynamicTest("${type.simpleName}.$field null") {
                        assertThrows<MismatchedInputException> {
                            mapper.readValue(mapper.writeValueAsString(properties + (field to null)), type)
                        }
                    },
                )
            }
        }

    @Test
    fun `response is an array and an empty benefit list is valid`() {
        val response = mapper.readValue<List<Utbetaling>>(mapper.writeValueAsString(listOf(utbetaling)))

        assertThat(response).hasSize(1)
        assertThat(response.single().posteringsdato).isEqualTo(LocalDate.of(2026, 2, 1))
        assertThat(response.single().utbetalingNettobeloep).isEqualByComparingTo("999.50")
        assertThat(response.single().ytelseListe).isEmpty()
        assertThat(response.single().utbetalingsdato).isNull()
    }

    @ParameterizedTest
    @EnumSource(Aktoertype::class)
    fun `documented actor types are accepted`(type: Aktoertype) {
        val json = mapper.writeValueAsString(aktoer + ("aktoertype" to type.name))

        assertThat(mapper.readValue<Aktoer>(json).aktoertype).isEqualTo(type)
    }

    @Test
    fun `unknown actor type is rejected`() {
        val json = mapper.writeValueAsString(aktoer + ("aktoertype" to "UKJENT"))

        assertThrows<MismatchedInputException> { mapper.readValue<Aktoer>(json) }
    }
}
