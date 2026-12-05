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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Integración de los flujos principales: dashboard, grupos, transferencias, explorador,
 * búsqueda y exportación a Excel, pasando por todas las capas (web, seguridad, JPA y disco).
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@DisplayName("Integración - Flujos principales de la aplicación")
class FlujosWebIT {

    private static final Path CARPETA_USUARIO = Paths.get("uploads", DatosPrueba.USUARIO);

    @Autowired private MockMvc mvc;
    @Autowired private RolRepository roles;
    @Autowired private UsuarioRepository usuarios;
    @Autowired private GrupoRepository grupos;
    @Autowired private AuditoriaRepository auditorias;
    @Autowired private PasswordEncoder encoder;

    @BeforeEach
    void datos() {
        DatosPrueba.crearUsuarios(roles, usuarios, encoder);
    }

    @AfterEach
    void limpiar() {
        DatosPrueba.limpiar(grupos, auditorias, usuarios, roles);
    }

    @AfterAll
    static void borrarArchivos() throws Exception {
        FileSystemUtils.deleteRecursively(CARPETA_USUARIO);
    }

    @Test
    @Order(1)
    @DisplayName("Dashboard muestra métricas del usuario logueado")
    void dashboard() throws Exception {
        mvc.perform(get("/dashboard").with(user(DatosPrueba.USUARIO).roles("USUARIO")))
                .andExpect(status().isOk())
                .andExpect(view().name("dashboard"))
                .andExpect(model().attributeExists("usuarioLogueado", "totalFileShares", "totalContainers",
                        "espacioUsado", "archivosSubidos", "misGrupos"));
    }

    @Test
    @Order(2)
    @DisplayName("Un usuario crea un grupo y queda como creador y miembro")
    void crearGrupo() throws Exception {
        mvc.perform(post("/crear-grupo-usuario")
                        .param("nombreGrupo", "Grupo IT Flujos")
                        .with(csrf())
                        .with(user(DatosPrueba.USUARIO).roles("USUARIO")))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard?grupoCreado"));

        List<Grupo> todos = grupos.findAll();
        assertThat(todos).hasSize(1);
        assertThat(todos.get(0).getCreador().getCorreo()).isEqualTo(DatosPrueba.USUARIO);
        assertThat(todos.get(0).getMiembros()).extracting(Usuario::getCorreo).contains(DatosPrueba.USUARIO);
        assertThat(auditorias.findAll()).extracting(Auditoria::getAccion).contains("CREAR_GRUPO");
    }

    @Test
    @Order(3)
    @DisplayName("Subir archivo lo guarda en la carpeta del usuario y registra auditoría")
    void subirArchivo() throws Exception {
        MockMultipartFile archivo = new MockMultipartFile("archivo", "prueba-it.txt", "text/plain", "hola AzureNAS".getBytes());

        mvc.perform(multipart("/subir-archivo-real").file(archivo).with(csrf()).with(user(DatosPrueba.USUARIO).roles("USUARIO")))
                .andExpect(redirectedUrl("/transferencias"))
                .andExpect(flash().attributeExists("mensajeExito"));

        assertThat(Files.readString(CARPETA_USUARIO.resolve("prueba-it.txt"))).isEqualTo("hola AzureNAS");
        assertThat(auditorias.findAll()).extracting(Auditoria::getAccion).contains("SUBIR");
    }

    @Test
    @Order(4)
    @DisplayName("El archivo subido aparece en transferencias, explorador y búsqueda")
    void archivoVisibleEnVistas() throws Exception {
        mvc.perform(get("/transferencias").with(user(DatosPrueba.USUARIO).roles("USUARIO")))
                .andExpect(status().isOk())
                .andExpect(model().attribute("archivosSubidos", hasItem("prueba-it.txt")));
        mvc.perform(get("/explorador").with(user(DatosPrueba.USUARIO).roles("USUARIO")))
                .andExpect(status().isOk())
                .andExpect(model().attribute("archivos", hasItem("prueba-it.txt")));
        mvc.perform(get("/busqueda").param("q", "PRUEBA").param("ext", ".txt")
                        .with(user(DatosPrueba.USUARIO).roles("USUARIO")))
                .andExpect(status().isOk())
                .andExpect(model().attribute("resultados", contains("prueba-it.txt")));
    }

    @Test
    @Order(5)
    @DisplayName("Descargar devuelve el contenido como adjunto")
    void descargarArchivo() throws Exception {
        mvc.perform(get("/descargar-archivo").param("nombre", "prueba-it.txt")
                        .with(user(DatosPrueba.USUARIO).roles("USUARIO")))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", startsWith("attachment")))
                .andExpect(header().string("Content-Disposition", containsString("prueba-it.txt")))
                .andExpect(content().string("hola AzureNAS"));
    }

    @Test
    @Order(6)
    @DisplayName("Eliminar borra el archivo del disco")
    void eliminarArchivo() throws Exception {
        mvc.perform(post("/eliminar-archivo").param("archivo", "prueba-it.txt")
                        .with(csrf())
                        .with(user(DatosPrueba.USUARIO).roles("USUARIO")))
                .andExpect(redirectedUrl("/explorador"))
                .andExpect(flash().attributeExists("mensajeExito"));

        assertThat(Files.exists(CARPETA_USUARIO.resolve("prueba-it.txt"))).isFalse();
    }

    @Test
    @Order(7)
    @DisplayName("El administrador exporta la auditoría a Excel (.xlsx)")
    void exportarAuditoriaExcel() throws Exception {
        byte[] excel = mvc.perform(get("/admin/exportar-auditoria").with(user(DatosPrueba.ADMIN).roles("ADMINISTRADOR")))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=auditoria_azurenas.xlsx"))
                .andReturn().getResponse().getContentAsByteArray();

        // Un .xlsx es un ZIP: empieza con la firma "PK"
        assertThat(excel).startsWith((byte) 'P', (byte) 'K');
    }
}
