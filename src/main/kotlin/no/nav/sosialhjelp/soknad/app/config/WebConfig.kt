package no.nav.sosialhjelp.soknad.app.config

import no.nav.sosialhjelp.soknad.api.feiledesoknader.AdminController.Companion.ADMIN_BASE_PATH
import no.nav.sosialhjelp.soknad.v2.interceptor.SoknadAccessInterceptor
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Profile
import org.springframework.web.servlet.HandlerInterceptor
import org.springframework.web.servlet.config.annotation.InterceptorRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer

@Configuration
@Profile("!no-interceptor")
class WebConfig(
    private val soknadApiInterceptors: List<SoknadApiHandlerInterceptor>,
) : WebMvcConfigurer {
    override fun addInterceptors(registry: InterceptorRegistry) {
        soknadApiInterceptors.forEach { interceptor ->
            val registration = registry.addInterceptor(interceptor)
            if (interceptor is SoknadAccessInterceptor) {
                registration.excludePathPatterns("$ADMIN_BASE_PATH/**")
            }
        }
    }
}

// alle klasser som arver dette vil automatisk bli lagt til i registry
interface SoknadApiHandlerInterceptor : HandlerInterceptor
