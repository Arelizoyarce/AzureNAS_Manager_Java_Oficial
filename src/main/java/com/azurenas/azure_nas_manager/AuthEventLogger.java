package com.azurenas.azure_nas_manager;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.event.AbstractAuthenticationFailureEvent;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.WebAuthenticationDetails;
import org.springframework.stereotype.Component;

/** Deja trazabilidad de inicios de sesión correctos y fallidos (sin registrar la contraseña). */
@Component
public class AuthEventLogger {

    private static final Logger log = LoggerFactory.getLogger("security.auth");

    private final String usuarioMonitor;

    public AuthEventLogger(@Value("${monitor.user:monitor}") String usuarioMonitor) {
        this.usuarioMonitor = usuarioMonitor;
    }

    @EventListener
    public void exito(AuthenticationSuccessEvent e) {
        // Prometheus se autentica cada 15 s: no se registra para no llenar el log
        if (usuarioMonitor.equals(e.getAuthentication().getName())) {
            return;
        }
        log.info("evento=LOGIN_OK usuario={} ip={}", e.getAuthentication().getName(), ip(e.getAuthentication()));
    }

    @EventListener
    public void fallo(AbstractAuthenticationFailureEvent e) {
        log.warn("evento=LOGIN_FALLIDO usuario={} motivo={} ip={}",
                e.getAuthentication().getName(), e.getException().getClass().getSimpleName(), ip(e.getAuthentication()));
    }

    /** La IP sirve para detectar muchos intentos fallidos desde un mismo origen. */
    private static String ip(Authentication auth) {
        return auth.getDetails() instanceof WebAuthenticationDetails d ? d.getRemoteAddress() : "desconocida";
    }
}
