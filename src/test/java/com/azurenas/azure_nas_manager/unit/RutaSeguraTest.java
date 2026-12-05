package com.azurenas.azure_nas_manager.unit;

import com.azurenas.azure_nas_manager.RutaSegura;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.nio.file.Paths;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Unitaria - RutaSegura (path traversal y validación de archivos)")
class RutaSeguraTest {

    private final Path base = Paths.get("uploads", "usuario@test.com");

    @Test
    @DisplayName("Un nombre normal se resuelve dentro de la carpeta del usuario")
    void nombreNormal() {
        Path r = RutaSegura.resolver(base, "informe.pdf");

        assertThat(r).startsWithRaw(base.toAbsolutePath().normalize());
        assertThat(r.getFileName().toString()).isEqualTo("informe.pdf");
    }

    @ParameterizedTest(name = "Rechaza \"{0}\"")
    @ValueSource(strings = {"../../pom.xml", "../otro@test.com/secreto.pdf", "/etc/passwd", "..", ".", " "})
    @DisplayName("Rechaza rutas que salen de la carpeta permitida")
    void rechazaPathTraversal(String nombre) {
        assertThatThrownBy(() -> RutaSegura.resolver(base, nombre)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Del nombre subido se quita cualquier ruta (Windows o Linux)")
    void limpiaNombreSubido() {
        assertThat(RutaSegura.nombreArchivo("C:\\Users\\ana\\Informe.docx")).isEqualTo("Informe.docx");
        assertThat(RutaSegura.nombreArchivo("../../Informe.xlsx")).isEqualTo("Informe.xlsx");
    }

    @ParameterizedTest(name = "Rechaza \"{0}\"")
    @ValueSource(strings = {"virus.exe", "script.sh", "pagina.html", "sin_extension", "archivo.", "a\"b.pdf"})
    @DisplayName("Rechaza tipos de archivo no permitidos o nombres peligrosos")
    void rechazaArchivosNoPermitidos(String nombre) {
        assertThatThrownBy(() -> RutaSegura.nombreArchivo(nombre)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest(name = "Acepta \"{0}\"")
    @ValueSource(strings = {"Informe.PDF", "datos.csv", "foto.jpeg", "(AC-S04) Avance Final.docx"})
    @DisplayName("Acepta documentos de oficina, imágenes y texto")
    void aceptaArchivosPermitidos(String nombre) {
        assertThat(RutaSegura.nombreArchivo(nombre)).isEqualTo(nombre);
    }

    @Test
    @DisplayName("Valida nombres de carpeta")
    void validaCarpetas() {
        assertThat(RutaSegura.nombreCarpeta(" Informes 2026 ")).isEqualTo("Informes 2026");
        assertThatThrownBy(() -> RutaSegura.nombreCarpeta("../fuera")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RutaSegura.nombreCarpeta("..")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RutaSegura.nombreCarpeta("a/b")).isInstanceOf(IllegalArgumentException.class);
    }
}
