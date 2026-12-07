package no.nav.sosialhjelp.soknad.app.exceptions

import java.net.URI

data class UnauthorizedMelding(
    val loginUrl: URI,
)
