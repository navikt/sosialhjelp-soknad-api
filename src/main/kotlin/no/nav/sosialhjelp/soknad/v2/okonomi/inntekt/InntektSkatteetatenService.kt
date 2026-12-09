package no.nav.sosialhjelp.soknad.v2.okonomi.inntekt

import no.nav.sosialhjelp.soknad.app.LoggingUtils.logger
import no.nav.sosialhjelp.soknad.v2.okonomi.Inntekt
import no.nav.sosialhjelp.soknad.v2.okonomi.InntektType.JOBB
import no.nav.sosialhjelp.soknad.v2.okonomi.InntektType.UTBETALING_SKATTEETATEN
import no.nav.sosialhjelp.soknad.v2.okonomi.OkonomiDetaljer
import no.nav.sosialhjelp.soknad.v2.okonomi.OkonomiService
import no.nav.sosialhjelp.soknad.v2.okonomi.Utbetaling
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import tools.jackson.module.kotlin.jacksonObjectMapper
import java.util.UUID

interface InntektSkatteetatenService {
    fun getInntektSkatt(soknadId: UUID): Inntekt?

    fun saveUtbetalinger(
        soknadId: UUID,
        utbetalinger: List<Utbetaling>,
    )

    fun createJobbElement(soknadId: UUID)

    fun clearInntektSkatt(soknadId: UUID)
}

@Service
class InntektSkatteetatenServiceImpl(
    private val okonomiService: OkonomiService,
) : InntektSkatteetatenService {
    @Transactional(readOnly = true)
    override fun getInntektSkatt(soknadId: UUID): Inntekt? = okonomiService.getInntekter(soknadId).find { it.type == UTBETALING_SKATTEETATEN }

    @Transactional
    override fun saveUtbetalinger(
        soknadId: UUID,
        utbetalinger: List<Utbetaling>,
    ) {
        logger.info("*** LAGRER UTBETALINGER ***: ${jacksonObjectMapper().writeValueAsString(utbetalinger)}")
        if (utbetalinger.isNotEmpty()) {
            Inntekt(
                type = UTBETALING_SKATTEETATEN,
                inntektDetaljer =
                    OkonomiDetaljer(
                        detaljer = utbetalinger,
                    ),
            ).also { okonomiService.addElementToOkonomi(soknadId, it) }
        }
    }

    // hvis fetch fra skatt feiler, opprettes en dokumentasjonskrav så bruker kan laste opp selv
    @Transactional
    override fun createJobbElement(soknadId: UUID) {
        okonomiService.removeElementFromOkonomi(soknadId, UTBETALING_SKATTEETATEN)
        okonomiService.addElementToOkonomi(soknadId, type = JOBB)
    }

    override fun clearInntektSkatt(soknadId: UUID) {
        okonomiService.removeElementFromOkonomi(soknadId, UTBETALING_SKATTEETATEN)
    }

    companion object {
        private val logger by logger()
    }
}
