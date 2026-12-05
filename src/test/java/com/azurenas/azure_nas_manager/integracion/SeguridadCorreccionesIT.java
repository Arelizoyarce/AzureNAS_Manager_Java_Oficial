package com.azurenas.azure_nas_manager.integracion;

import com.azurenas.azure_nas_manager.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.util.FileSystemUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Pruebas de regresión de seguridad: verifican que las observaciones encontradas con
 * OWASP ZAP y Postman (path traversal, IDOR, CSRF, cabeceras, subida de archivos) quedaron corregidas.
 */
@SpringBootTest
@AutoConfigureMockMvc
@DisplayName("Integración - Correcciones de seguridad (OWASP)")
class SeguridadCorreccionesIT {

    @Autowired private MockMvc mvc;
    @Autowired private RolRepository roles;
    @Autowired private UsuarioRepository usuarios;
    @Autowired private GrupoRepository grupos;
    @Autowired private AuditoriaRepository auditorias;
    @Autowired private PasswordEncoder encoder;

    private Long grupoAjenoId;
    private Long grupoPropioId;

    @BeforeEach
    void datos() {
        DatosPrueba.crearUsuarios(roles, usuarios, encoder);
        Usuario admin = usuarios.findByCorreo(DatosPrueba.ADMIN).orElseThrow();
        Usuario usuario = usuarios.findByCorreo(DatosPrueba.USUARIO).orElseThrow();
        grupoAjenoId = grupos.save(grupo("Grupo ajeno", admin)).getId_grupo();
        grupoPropioId = grupos.save(grupo("Grupo propio", usuario)).getId_grupo();
    }

    @AfterEach
    void limpiar() throws Exception {
        FileSystemUtils.deleteRecursively(Paths.get("uploads", "grupo_" + grupoAjenoId));
        FileSystemUtils.deleteRecursively(Paths.get("uploads", "grupo_" + grupoPropioId));
        FileSystemUtils.deleteRecursively(Paths.get("uploads", DatosPrueba.USUARIO));
        DatosPrueba.limpiar(grupos, auditorias, usuarios, roles);
    }

    private static Grupo grupo(String nombre, Usuario creador) {
        Grupo g = new Grupo();
        g.setNombre(nombre);
        g.setCreador(creador);
        g.setMiembros(new HashSet<>(Set.of(creador)));
        return g;
    }

    @Test
    @DisplayName("SEG-01 Path traversal: ../../pom.xml responde 400 y no entrega el archivo")
    void pathTraversalBloqueado() throws Exception {
        mvc.perform(get("/descargar-archivo").param("nombre", "../../pom.xml")
                        .with(user(DatosPrueba.USUARIO).roles("USUARIO")))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("SEG-02 IDOR: un usuario que no es miembro recibe 403 al descargar de un grupo ajeno")
    void idorDescargaBloqueado() throws Exception {
        Path carpeta = Paths.get("uploads", "grupo_" + grupoAjenoId);
        Files.createDirectories(carpeta);
        Files.writeString(carpeta.resolve("confidencial.txt"), "secreto");

        mvc.perform(get("/grupo/descargar-archivo").param("grupoId", grupoAjenoId.toString()).param("nombre", "confidencial.txt")
                        .with(user(DatosPrueba.USUARIO).roles("USUARIO")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("SEG-03 IDOR: un usuario que no es miembro recibe 403 al subir a un grupo ajeno")
    void idorSubidaBloqueada() throws Exception {
        MockMultipartFile archivo = new MockMultipartFile("archivo", "intruso.txt", "text/plain", "x".getBytes());

        mvc.perform(multipart("/grupo/subir-archivo").file(archivo).param("grupoId", grupoAjenoId.toString())
                        .with(csrf()).with(user(DatosPrueba.USUARIO).roles("USUARIO")))
                .andExpect(status().isForbidden());

        assertThat(Files.exists(Paths.get("uploads", "grupo_" + grupoAjenoId, "intruso.txt"))).isFalse();
    }

    @Test
    @DisplayName("El miembro de un grupo sí puede subir y descargar sus archivos")
    void miembroUsaSuGrupo() throws Exception {
        MockMultipartFile archivo = new MockMultipartFile("archivo", "acta.txt", "text/plain", "acta del grupo".getBytes());

        mvc.perform(multipart("/grupo/subir-archivo").file(archivo).param("grupoId", grupoPropioId.toString())
                        .with(csrf()).with(user(DatosPrueba.USUARIO).roles("USUARIO")))
                .andExpect(redirectedUrl("/dashboard"))
                .andExpect(flash().attributeExists("mensajeExito"));
        mvc.perform(get("/grupo/descargar-archivo").param("grupoId", grupoPropioId.toString()).param("nombre", "acta.txt")
                        .with(user(DatosPrueba.USUARIO).roles("USUARIO")))
                .andExpect(status().isOk())
                .andExpect(content().string("acta del grupo"));
    }

    @Test
    @DisplayName("SEG-04 Descargar un archivo inexistente responde 404 y no lo crea")
    void archivoInexistenteNoSeCrea() throws Exception {
        mvc.perform(get("/descargar-archivo").param("nombre", "no-existe.txt")
                        .with(user(DatosPrueba.USUARIO).roles("USUARIO")))
                .andExpect(status().isNotFound());

        assertThat(Files.exists(Paths.get("uploads", DatosPrueba.USUARIO, "no-existe.txt"))).isFalse();
    }

    @Test
    @DisplayName("SEG-05 CSRF: un POST sin token es rechazado con 403")
    void postSinCsrfRechazado() throws Exception {
        mvc.perform(post("/crear-carpeta").param("nombreCarpeta", "csrf")
                        .with(user(DatosPrueba.USUARIO).roles("USUARIO")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("SEG-05 CSRF: el formulario de login incluye el token _csrf")
    void loginIncluyeTokenCsrf() throws Exception {
        mvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("name=\"_csrf\"")));
    }

    @Test
    @DisplayName("SEG-06 Cabeceras de seguridad presentes (CSP, X-Frame-Options, nosniff, Permissions-Policy)")
    void cabecerasDeSeguridad() throws Exception {
        mvc.perform(get("/login"))
                .andExpect(header().string("Content-Security-Policy", containsString("frame-ancestors 'none'")))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().exists("Permissions-Policy"))
                .andExpect(header().exists("Referrer-Policy"));
    }

    @Test
    @DisplayName("Subida de un tipo de archivo no permitido (.exe) es rechazada")
    void extensionNoPermitida() throws Exception {
        MockMultipartFile archivo = new MockMultipartFile("archivo", "virus.exe", "application/octet-stream", "MZ".getBytes());

        mvc.perform(multipart("/subir-archivo-real").file(archivo).with(csrf()).with(user(DatosPrueba.USUARIO).roles("USUARIO")))
                .andExpect(redirectedUrl("/transferencias"))
                .andExpect(flash().attributeExists("mensajeError"));

        assertThat(Files.exists(Paths.get("uploads", DatosPrueba.USUARIO, "virus.exe"))).isFalse();
    }

    @Test
    @DisplayName("Crear carpeta con ../ es rechazado")
    void carpetaConTraversal() throws Exception {
        mvc.perform(post("/crear-carpeta").param("nombreCarpeta", "../../fuera")
                        .with(csrf()).with(user(DatosPrueba.USUARIO).roles("USUARIO")))
                .andExpect(flash().attributeExists("mensajeError"));

        assertThat(Files.exists(Paths.get("fuera"))).isFalse();
    }

    @Test
    @DisplayName("Transferir a un destino que no es un usuario ni un grupo válido es rechazado")
    void transferirDestinoInvalido() throws Exception {
        Path carpeta = Files.createDirectories(Paths.get("uploads", DatosPrueba.USUARIO));
        Files.writeString(carpeta.resolve("nota.txt"), "nota");

        mvc.perform(post("/transferir-archivo").param("archivo", "nota.txt").param("destino", "../../tmp")
                        .with(csrf()).with(user(DatosPrueba.USUARIO).roles("USUARIO")))
                .andExpect(flash().attributeExists("mensajeError"));
    }
}
