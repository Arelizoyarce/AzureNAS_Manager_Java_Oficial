package com.azurenas.azure_nas_manager;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;

/**
 * Validaciones de rutas y nombres de archivo.
 * Corrige: Path Traversal (CWE-22) y subida de archivos sin validar (CWE-434).
 */
public final class RutaSegura {

    public static final Set<String> EXTENSIONES_PERMITIDAS = Set.of(
            "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "png", "jpg", "jpeg", "zip");

    private RutaSegura() { }

    /**
     * Resuelve {@code nombre} dentro de {@code base} y garantiza que el resultado no salga de esa carpeta
     * (por ejemplo con "../" o rutas absolutas).
     */
    public static Path resolver(Path base, String nombre) {
        if (nombre == null || nombre.isBlank()) {
            throw new IllegalArgumentException("Nombre vacío");
        }
        Path carpeta = base.toAbsolutePath().normalize();
        Path destino = carpeta.resolve(nombre).normalize();
        if (!destino.startsWith(carpeta) || destino.equals(carpeta)) {
            throw new IllegalArgumentException("Ruta no permitida: " + nombre);
        }
        return destino;
    }

    /** Limpia el nombre que envía el navegador al subir un archivo y valida su extensión. */
    public static String nombreArchivo(String original) {
        if (original == null) throw new IllegalArgumentException("Archivo sin nombre");
        String nombre = original.replace('\\', '/');
        nombre = nombre.substring(nombre.lastIndexOf('/') + 1).trim();
        if (nombre.isEmpty() || nombre.equals(".") || nombre.equals("..") || nombre.length() > 150
                || nombre.chars().anyMatch(c -> c < 32 || c == '"')) {
            throw new IllegalArgumentException("Nombre de archivo no válido");
        }
        if (!extensionPermitida(nombre)) {
            throw new IllegalArgumentException("Tipo de archivo no permitido. Permitidos: " + EXTENSIONES_PERMITIDAS);
        }
        return nombre;
    }

    /** Nombre de carpeta: solo letras, números, espacio, punto, guion y guion bajo. */
    public static String nombreCarpeta(String nombre) {
        if (nombre == null || !nombre.trim().matches("[\\p{L}\\p{N} ._-]{1,60}") || nombre.trim().matches("\\.+")) {
            throw new IllegalArgumentException("Nombre de carpeta no válido");
        }
        return nombre.trim();
    }

    public static boolean extensionPermitida(String nombre) {
        int punto = nombre.lastIndexOf('.');
        if (punto < 0 || punto == nombre.length() - 1) return false;
        return EXTENSIONES_PERMITIDAS.contains(nombre.substring(punto + 1).toLowerCase(Locale.ROOT));
    }
}
