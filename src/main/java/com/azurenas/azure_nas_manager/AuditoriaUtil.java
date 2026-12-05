package com.azurenas.azure_nas_manager;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Funciones comunes de auditoría: hash de integridad e IP real del cliente. */
public final class AuditoriaUtil {

    private AuditoriaUtil() { }

    public static String sha256(String datos) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(datos.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            return "ERROR_HASH";
        }
    }

    /** IP del cliente de la petición actual (con server.forward-headers-strategy respeta el proxy de Render). */
    public static String ipCliente() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            HttpServletRequest request = attrs.getRequest();
            return request.getRemoteAddr();
        }
        return "desconocida";
    }
}
