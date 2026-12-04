package no.nav.sosialhjelp.soknad.inntekt.navutbetalinger.dto

import com.fasterxml.jackson.annotation.JsonSetter
import com.fasterxml.jackson.annotation.Nulls
import java.math.BigDecimal
import java.time.LocalDate

data class UtbetalDataDto(
    val utbetalinger: List<Utbetaling>?,
    val feilet: Boolean,
)

data class Utbetaling(
    val posteringsdato: LocalDate,
    val utbetaltTil: Aktoer,
    val utbetalingNettobeloep: BigDecimal,
    @param:JsonSetter(nulls = Nulls.FAIL)
    val utbetalingsdato: LocalDate?,
    @param:JsonSetter(nulls = Nulls.FAIL)
    val forfallsdato: LocalDate?,
    @param:JsonSetter(nulls = Nulls.FAIL)
    val utbetalingsmelding: String?,
    @param:JsonSetter(nulls = Nulls.FAIL)
    val utbetaltTilKonto: Bankkonto?,
    val utbetalingsmetode: String,
    val utbetalingsstatus: String,
    @param:JsonSetter(contentNulls = Nulls.FAIL)
    val ytelseListe: List<Ytelse>,
)

data class Ytelse(
    @param:JsonSetter(nulls = Nulls.FAIL)
    val ytelsestype: String?,
    val ytelsesperiode: Periode,
    val ytelseNettobeloep: BigDecimal,
    val rettighetshaver: Aktoer,
    val skattsum: BigDecimal,
    val trekksum: BigDecimal,
    val ytelseskomponentersum: BigDecimal,
    @param:JsonSetter(nulls = Nulls.FAIL, contentNulls = Nulls.FAIL)
    val skattListe: List<Skatt>? = null,
    @param:JsonSetter(nulls = Nulls.FAIL, contentNulls = Nulls.FAIL)
    val trekkListe: List<Trekk>? = null,
    @param:JsonSetter(nulls = Nulls.FAIL, contentNulls = Nulls.FAIL)
    val ytelseskomponentListe: List<Ytelseskomponent>? = null,
    @param:JsonSetter(nulls = Nulls.FAIL)
    val bilagsnummer: String?,
    @param:JsonSetter(nulls = Nulls.FAIL)
    val refundertForOrg: Aktoer?,
)

data class Aktoer(
    val aktoertype: Aktoertype,
    val ident: String,
    @param:JsonSetter(nulls = Nulls.FAIL)
    val navn: String?,
)

enum class Aktoertype {
    PERSON,
    ORGANISASJON,
    SAMHANDLER,
}

data class Ytelseskomponent(
    val ytelseskomponenttype: String,
    @param:JsonSetter(nulls = Nulls.FAIL)
    val satsbeloep: BigDecimal?,
    @param:JsonSetter(nulls = Nulls.FAIL)
    val satstype: String?,
    @param:JsonSetter(nulls = Nulls.FAIL)
    val satsantall: Double?,
    val ytelseskomponentbeloep: BigDecimal,
)

data class Skatt(val skattebeloep: BigDecimal)

data class Trekk(
    val trekktype: String,
    val trekkbeloep: BigDecimal,
    @param:JsonSetter(nulls = Nulls.FAIL)
    val kreditor: String?,
)

data class Bankkonto(
    val kontonummer: String,
    val kontotype: String,
)

data class Periode(
    val fom: LocalDate,
    val tom: LocalDate,
)
