@file:Suppress("ktlint:standard:filename")

package no.nav.sosialhjelp.soknad.inntekt.skattbarinntekt.dto.updated

import java.time.LocalDate
import java.time.OffsetDateTime

// Forslag basert på Inntekt API 1.7.0 (OpenAPI) og Skatteetatens dokumentasjon.
// Egen pakke for å unngå navnekollisjon med dagens klasser i dto-pakken.

data class SkattbarInntekt(
    val oppgaveInntektsmottaker: List<OppgaveInntektsmottaker> = emptyList(),
)

data class OppgaveInntektsmottaker(
    val opplysningspliktigId: String,
    val virksomhetId: String? = null,
    // Format yyyy-MM, f.eks. "2018-07"
    val kalendermaaned: String,
    val inntektsmottaker: Inntektsmottaker? = null,
    val skjermet: Boolean? = null,
    val inntekt: List<Inntekt> = emptyList(),
    val fradrag: List<Fradrag> = emptyList(),
    val forskuddstrekk: List<Forskuddstrekk> = emptyList(),
    val oppsummeringstidspunkt: OffsetDateTime? = null,
    val mottaksinformasjon: SkatteetatensMottaksinformasjon? = null,
    val oppholdPaaSvalbardJanMayenOgBilandene: List<OppholdPaaSvalbardJanMayenOgBilandene> = emptyList(),
    val sjoefolksrelatertInformasjon: SjoefolksrelatertInformasjon? = null,
)

data class Inntektsmottaker(
    val personidentifikator: String? = null,
    val avvik: List<Avvik> = emptyList(),
)

// Nøyaktig én av loennsinntekt, ytelseFraOffentlige, pensjonEllerTrygd og naeringsinntekt er satt (oneOf)
data class Inntekt(
    // F.eks. nettoloenn, svalbard, janMayenOgBilandene. Tom streng er lov.
    val skatteOgAvgiftsregel: String? = null,
    val startdatoOpptjeningsperiode: LocalDate? = null,
    val sluttdatoOpptjeningsperiode: LocalDate? = null,
    // kontantytelse, naturalytelse eller utgiftsgodtgjoerelse
    val fordel: String? = null,
    val utloeserArbeidsgiveravgift: Boolean? = null,
    val inngaarIGrunnlagForTrekk: Boolean? = null,
    // Kan være negativt (f.eks. trekkILoennForFerie) og ha desimaler
    val beloep: Double? = null,
    val loennsinntekt: Loennsinntekt? = null,
    val ytelseFraOffentlige: YtelseFraOffentlige? = null,
    val pensjonEllerTrygd: PensjonEllerTrygd? = null,
    val naeringsinntekt: Naeringsinntekt? = null,
    val avvik: List<Avvik> = emptyList(),
)

data class Loennsinntekt(
    // Kodeliste, f.eks. fastloenn, timeloenn, bonus, feriepenger
    val beskrivelse: String? = null,
    val tilleggsinformasjon: Tilleggsinformasjon? = null,
    val spesifikasjon: Spesifikasjon? = null,
    // Antall timer, dager eller døgn avhengig av beskrivelse
    val antall: Double? = null,
)

data class YtelseFraOffentlige(
    // Kodeliste, f.eks. sykepenger, dagpengerVedArbeidsloeshet, foreldrepenger
    val beskrivelse: String? = null,
    val tilleggsinformasjon: Tilleggsinformasjon? = null,
)

data class PensjonEllerTrygd(
    // Kodeliste, f.eks. alderspensjon, ufoerepensjon, barnepensjon
    val beskrivelse: String? = null,
    val tilleggsinformasjon: Tilleggsinformasjon? = null,
)

data class Naeringsinntekt(
    // Kodeliste, f.eks. vederlagDagmammaIEgetHjem, sykepengerTilDagmamma, lottKunTrygdeavgift
    val beskrivelse: String? = null,
    val tilleggsinformasjon: Tilleggsinformasjon? = null,
)

data class Spesifikasjon(
    val skattemessigBosattILand: String? = null,
    // ISO 3166 alpha-2
    val opptjeningsland: String? = null,
    val erOpptjentPaaHjelpefartoey: Boolean? = null,
    val erOpptjentPaaKontinentalsokkel: Boolean? = null,
)

// Nøyaktig ett av feltene er satt (oneOf). inntjeningsforhold og reiseKostOgLosji leveres bare med rettighetssettet Utvidet.
data class Tilleggsinformasjon(
    val bilOgBaat: BilOgBaat? = null,
    val dagmammaIEgenBolig: DagmammaIEgenBolig? = null,
    val etterbetalingsperiode: Periode? = null,
    val inntektPaaNorskKontinentalsokkel: NorskKontinentalsokkel? = null,
    val inntjeningsforhold: String? = null,
    val livrente: Livrente? = null,
    val lottOgPart: LottOgPartInnenFiske? = null,
    val nettoloenn: Nettoloennsordning? = null,
    val pensjon: AldersUfoereEtterlatteAvtalefestetOgKrigspensjon? = null,
    val reiseKostOgLosji: ReiseKostOgLosji? = null,
    val utenlandskArtist: UtenlandskArtist? = null,
    val bonusFraForsvaret: BonusFraForsvaret? = null,
)

data class BilOgBaat(
    val antallKilometer: Double? = null,
    val antallReiser: Long? = null,
    val heravAntallKilometerMellomHjemOgArbeid: Double? = null,
    val listeprisForBil: Double? = null,
    val bilregistreringsnummer: String? = null,
    val erBilPool: Boolean? = null,
    val erAnnenBil: Boolean? = null,
    val erBilUtenforStandardregelen: Boolean? = null,
    val personklassifiseringAvBilbruker: String? = null,
)

data class DagmammaIEgenBolig(
    val antallBarn: Long? = null,
    val antallMaaneder: Long? = null,
)

data class LottOgPartInnenFiske(
    val antallDager: Long? = null,
)

data class AldersUfoereEtterlatteAvtalefestetOgKrigspensjon(
    val grunnpensjonsbeloep: Double? = null,
    val tilleggspensjonsbeloep: Double? = null,
    val ufoeregrad: Long? = null,
    val pensjonsgrad: Long? = null,
    val heravEtterlattepensjon: Double? = null,
    val tidsrom: Periode? = null,
)

data class Livrente(
    val totaltUtbetaltBeloep: Double? = null,
)

data class Nettoloennsordning(
    val oppgrossingstabellnummer: Long? = null,
    val bilinformasjon: BilOgBaat? = null,
    val betaltSkattebeloepIUtlandet: Double? = null,
)

data class NorskKontinentalsokkel(
    val tidsrom: Periode? = null,
    val gjelderLoennFoerste60Dager: Boolean? = null,
)

data class ReiseKostOgLosji(
    // norskPendler, sokkelarbeider, utenlandskPendler, utenlandskPendlerMedSkattekortUtenStandardFradrag, utlendingMedOppholdINorge
    val persontype: String? = null,
    val antallReiser: Long? = null,
)

data class UtenlandskArtist(
    // Årstall, f.eks. "2018"
    val inntektsaar: String? = null,
    val oppgrossingsgrunnlag: Double? = null,
    val trukketArtistskatt: Long? = null,
)

data class BonusFraForsvaret(
    val aaretUtbetalingenGjelderFor: String? = null,
)

data class Periode(
    val startdato: LocalDate,
    val sluttdato: LocalDate,
)

data class Forskuddstrekk(
    // F.eks. svalbard, janMayenOgBilandene, kildeskattPaaPensjon, barnepensjon. Tom streng er lov.
    val beskrivelse: String? = null,
    val beloep: Long? = null,
    val avvik: List<Avvik> = emptyList(),
)

data class Fradrag(
    // F.eks. brakkeleie, premieTilFondOgTrygd, premieTilPensjonsordninger
    val beskrivelse: String? = null,
    val beloep: Double? = null,
    val avvik: List<Avvik> = emptyList(),
)

data class Avvik(
    val id: String? = null,
    val navn: String? = null,
    // avvisning, oeyeblikkelig eller retningslinje
    val alvorlighetsgrad: String? = null,
)

data class SkatteetatensMottaksinformasjon(
    val foersteMottakstidspunkt: OffsetDateTime? = null,
    val sisteMottakstidspunkt: OffsetDateTime? = null,
)

data class OppholdPaaSvalbardJanMayenOgBilandene(
    val oppholdsId: String? = null,
    val startdato: LocalDate? = null,
    val sluttdato: LocalDate? = null,
    val beskrivelse: String? = null,
)

data class SjoefolksrelatertInformasjon(
    val antallDoegnOmbord: Long? = null,
    val antallDoegnOmbordUtenDekkedeSmaautgifter: Long? = null,
)

data class Feil(
    val kode: String? = null,
    val melding: String? = null,
    val korrelasjonsid: String? = null,
)
