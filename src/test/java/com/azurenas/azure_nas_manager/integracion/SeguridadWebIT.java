package com.azurenas.azure_nas_manager.integracion;

import com.azurenas.azure_nas_manager.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Integración capa web + seguridad: controllers, Spring Security, Thymeleaf y JPA (H2) funcionando juntos.
 */
@SpringBootTest
@AutoConfigureMockMvc
@DisplayName("Integración - Autenticación y control de acceso")
class SeguridadWebIT {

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

    @Test
    @DisplayName("Páginas públicas responden 200 sin sesión")
    void paginasPublicas() throws Exception {
        mvc.perform(get("/")).andExpect(status().isOk()).andExpect(view().name("index"));
        mvc.perform(get("/login")).andExpect(status().isOk()).andExpect(view().name("login"));
    }

    @Test
    @DisplayName("Sin sesión, las páginas privadas redirigen al login")
    void privadasRedirigenAlLogin() throws Exception {
        for (String ruta : new String[]{"/dashboard", "/explorador", "/busqueda", "/transferencias", "/admin"}) {
            mvc.perform(get(ruta))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrlPattern("**/login"));
        }
    }

    @Test
    @DisplayName("Login correcto de administrador redirige al dashboard con ROLE_ADMINISTRADOR")
    void loginAdminCorrecto() throws Exception {
        mvc.perform(formLogin("/login").user(DatosPrueba.ADMIN).password(DatosPrueba.PASSWORD))
                .andExpect(redirectedUrl("/dashboard"))
                .andExpect(authenticated().withUsername(DatosPrueba.ADMIN).withRoles("ADMINISTRADOR"));
    }

    @Test
    @DisplayName("Login con contraseña incorrecta vuelve a /login?error")
    void loginIncorrecto() throws Exception {
        mvc.perform(formLogin("/login").user(DatosPrueba.USUARIO).password("incorrecta"))
                .andExpect(redirectedUrl("/login?error"))
                .andExpect(unauthenticated());
    }

    @Test
    @DisplayName("Login con usuario inexistente es rechazado")
    void loginUsuarioInexistente() throws Exception {
        mvc.perform(formLogin("/login").user("nadie@test.com").password("x"))
                .andExpect(redirectedUrl("/login?error"))
                .andExpect(unauthenticated());
    }

    @Test
    @DisplayName("Un USUARIO recibe 403 en Admin y Auditoría")
    void usuarioNoEntraAAdmin() throws Exception {
        for (String ruta : new String[]{"/admin", "/auditoria", "/admin/exportar-auditoria"}) {
            mvc.perform(get(ruta).with(user(DatosPrueba.USUARIO).roles("USUARIO")))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    @DisplayName("Un ADMINISTRADOR entra al panel admin y a auditoría")
    void adminEntraAAdmin() throws Exception {
        mvc.perform(get("/admin").with(user(DatosPrueba.ADMIN).roles("ADMINISTRADOR")))
                .andExpect(status().isOk())
                .andExpect(view().name("admin"))
                .andExpect(model().attributeExists("usuarios", "grupos", "logs", "statUsuarios"));
        mvc.perform(get("/auditoria").with(user(DatosPrueba.ADMIN).roles("ADMINISTRADOR")))
                .andExpect(status().isOk())
                .andExpect(view().name("auditoria"));
    }

    @Test
    @DisplayName("Logout cierra la sesión y redirige a /login?logout")
    void logoutRedirige() throws Exception {
        mvc.perform(get("/logout").with(user(DatosPrueba.USUARIO).roles("USUARIO")))
                .andExpect(redirectedUrl("/login?logout"));
    }
}
