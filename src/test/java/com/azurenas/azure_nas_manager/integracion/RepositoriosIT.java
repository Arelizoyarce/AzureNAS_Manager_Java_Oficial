package com.azurenas.azure_nas_manager.integracion;

import com.azurenas.azure_nas_manager.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integración capa de persistencia: repositorios JPA contra una base H2 real (en memoria).
 */
@DataJpaTest
@DisplayName("Integración - Repositorios JPA (H2)")
class RepositoriosIT {

    @Autowired private UsuarioRepository usuarioRepository;
    @Autowired private RolRepository rolRepository;
    @Autowired private GrupoRepository grupoRepository;
    @Autowired private AuditoriaRepository auditoriaRepository;
    @Autowired private RecursoRepository recursoRepository;

    private Usuario guardarUsuario(String correo, Rol rol) {
        Usuario u = new Usuario();
        u.setNombres("QA");
        u.setApellidos("Tester");
        u.setCorreo(correo);
        u.setPassword_hash("$2a$10$hash");
        u.setEstado(true);
        u.setFecha_creacion(LocalDateTime.now());
        u.setRol(rol);
        return usuarioRepository.save(u);
    }

    private Rol guardarRol(String nombre) {
        Rol r = new Rol();
        r.setNombre(nombre);
        return rolRepository.save(r);
    }

    @Test
    @DisplayName("findByCorreo encuentra al usuario con su rol")
    void buscarUsuarioPorCorreo() {
        Rol admin = guardarRol("ADMINISTRADOR");
        guardarUsuario("repo-admin@test.com", admin);

        assertThat(usuarioRepository.findByCorreo("repo-admin@test.com"))
                .hasValueSatisfying(u -> assertThat(u.getRol().getNombre()).isEqualTo("ADMINISTRADOR"));
        assertThat(usuarioRepository.findByCorreo("no-existe@test.com")).isEmpty();
    }

    @Test
    @DisplayName("findByNombre encuentra roles existentes")
    void buscarRolPorNombre() {
        guardarRol("USUARIO");

        assertThat(rolRepository.findByNombre("USUARIO")).isPresent();
        assertThat(rolRepository.findByNombre("INVITADO")).isEmpty();
    }

    @Test
    @DisplayName("Un grupo guarda su creador y sus miembros (tabla grupo_usuario)")
    void grupoConMiembros() {
        Rol rol = guardarRol("USUARIO");
        Usuario a = guardarUsuario("repo-a@test.com", rol);
        Usuario b = guardarUsuario("repo-b@test.com", rol);
        Grupo g = new Grupo();
        g.setNombre("Grupo IT");
        g.setCreador(a);
        g.setMiembros(new HashSet<>(Set.of(a, b)));

        Long id = grupoRepository.save(g).getId_grupo();
        Grupo leido = grupoRepository.findById(id).orElseThrow();

        assertThat(leido.getCreador().getCorreo()).isEqualTo("repo-a@test.com");
        assertThat(leido.getMiembros()).extracting(Usuario::getCorreo)
                .containsExactlyInAnyOrder("repo-a@test.com", "repo-b@test.com");
    }

    @Test
    @DisplayName("La auditoría se lista de la más reciente a la más antigua")
    void auditoriaOrdenadaPorFechaDesc() {
        auditoriaRepository.save(log("VIEJA", LocalDateTime.now().minusDays(2)));
        auditoriaRepository.save(log("NUEVA", LocalDateTime.now()));
        auditoriaRepository.save(log("MEDIA", LocalDateTime.now().minusDays(1)));

        List<Auditoria> logs = auditoriaRepository.findAllByOrderByFechaDesc();

        assertThat(logs).extracting(Auditoria::getAccion).containsExactly("NUEVA", "MEDIA", "VIEJA");
    }

    @Test
    @DisplayName("Búsqueda de recursos por nombre o tipo ignorando mayúsculas")
    void buscarRecursos() {
        recursoRepository.save(recurso("fs-seguridad-info", "FILE_SHARE"));
        recursoRepository.save(recurso("ct-historico-2015", "CONTAINER"));

        assertThat(recursoRepository.findByNombreContainingIgnoreCaseOrTipoContainingIgnoreCase("SEGURIDAD", "SEGURIDAD"))
                .extracting(Recurso::getNombre).containsExactly("fs-seguridad-info");
        assertThat(recursoRepository.findByNombreContainingIgnoreCaseOrTipoContainingIgnoreCase("container", "container"))
                .extracting(Recurso::getNombre).containsExactly("ct-historico-2015");
    }

    private static Auditoria log(String accion, LocalDateTime fecha) {
        Auditoria a = new Auditoria();
        a.setModulo("Test");
        a.setAccion(accion);
        a.setFecha(fecha);
        return a;
    }

    private static Recurso recurso(String nombre, String tipo) {
        Recurso r = new Recurso();
        r.setNombre(nombre);
        r.setTipo(tipo);
        r.setEstado("ACTIVO");
        r.setFecha_registro(LocalDateTime.now());
        return r;
    }
}
