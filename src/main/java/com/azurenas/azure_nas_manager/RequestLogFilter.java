package com.azurenas.azure_nas_manager;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * Registra cada petición HTTP con un formato estructurado (clave=valor):
 * método, ruta, estado, duración, usuario, IP y un requestId que se repite en
 * todos los logs de esa petición. Nunca registra contraseñas ni cuerpos.
 *
 * Se ejecuta ANTES de Spring Security para que también queden registradas las
 * peticiones que la seguridad rechaza (redirección al login, 403 por CSRF, etc.),
 * que son las más útiles para detectar intentos sospechosos.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RequestLogFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger("http.access");

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String p = request.getRequestURI();
        // Evita ruido: recursos estáticos y sondeos de monitoreo (Render, Prometheus, UptimeRobot)
        return p.startsWith("/css/") || p.startsWith("/js/") || p.startsWith("/actuator/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        long inicio = System.currentTimeMillis();
        String requestId = UUID.randomUUID().toString().substring(0, 8);
        MDC.put("requestId", requestId);
        MDC.put("usuario", usuario(req));
        res.setHeader("X-Request-Id", requestId);
        try {
            chain.doFilter(req, res);
        } finally {
            long ms = System.currentTimeMillis() - inicio;
            int status = res.getStatus();
            MDC.put("usuario", usuario(req)); // en el login el usuario recién existe al terminar
            String msg = "metodo={} ruta={} estado={} duracion_ms={} ip={}";
            if (status >= 500) {
                log.error(msg, req.getMethod(), req.getRequestURI(), status, ms, ip(req));
            } else if (status >= 400) {
                log.warn(msg, req.getMethod(), req.getRequestURI(), status, ms, ip(req));
            } else {
                log.info(msg, req.getMethod(), req.getRequestURI(), status, ms, ip(req));
            }
            MDC.clear();
        }
    }

    /** Usuario de la sesión (el contexto de seguridad ya fue limpiado al volver a este filtro). */
    private static String usuario(HttpServletRequest req) {
        HttpSession sesion = req.getSession(false);
        if (sesion != null && sesion.getAttribute("SPRING_SECURITY_CONTEXT") instanceof SecurityContext ctx) {
            Authentication auth = ctx.getAuthentication();
            if (auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken)) {
                return auth.getName();
            }
        }
        return "anonimo";
    }

    /** IP real del cliente: Render coloca la IP original en X-Forwarded-For. */
    static String ip(HttpServletRequest req) {
        String xff = req.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            return xff.split(",")[0].trim();
        }
        return req.getRemoteAddr();
    }
}
