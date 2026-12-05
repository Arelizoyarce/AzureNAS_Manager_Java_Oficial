package com.azurenas.azure_nas_manager.unit;

import com.azurenas.azure_nas_manager.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.Authentication;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Unitaria - HomeController (dashboard, grupos y auditoría)")
class HomeControllerTest {

    @Mock private RecursoRepository recursoRepository;
    @Mock private AuditoriaRepository auditoriaRepository;
    @Mock private UsuarioRepository usuarioRepository;
    @Mock private GrupoRepository grupoRepository;
    @Mock private Authentication auth;

    @InjectMocks
    private HomeController controller;

    private final Usuario creador = TestData.usuario(1L, "creador@test.com", "USUARIO");
    private final Usuario otro = TestData.usuario(2L, "otro@test.com", "USUARIO");
    private final Usuario admin = TestData.usuario(3L, "admin@test.com", "ADMINISTRADOR");
    private final Usuario nuevo = TestData.usuario(4L, "nuevo@test.com", "USUARIO");

    private void logueadoComo(Usuario u) {
        when(auth.getName()).thenReturn(u.getCorreo());
        when(usuarioRepository.findByCorreo(u.getCorreo())).thenReturn(Optional.of(u));
    }

    @Nested
    @DisplayName("Permisos sobre miembros de un grupo")
    class PermisosGrupo {

        @Test
        @DisplayName("El creador del grupo puede agregar miembros")
        void creadorAgregaMiembro() {
            Grupo g = TestData.grupo(10L, "Equipo", creador);
            when(grupoRepository.findById(10L)).thenReturn(Optional.of(g));
            when(usuarioRepository.findById(4L)).thenReturn(Optional.of(nuevo));
            logueadoComo(creador);
            RedirectAttributesModelMap ra = new RedirectAttributesModelMap();

            String vista = controller.agregarMiembro(10L, 4L, auth, ra);

            assertThat(vista).isEqualTo("redirect:/dashboard");
            assertThat(g.getMiembros()).contains(nuevo);
            assertThat(ra.getFlashAttributes()).containsKey("mensajeExito");
            verify(grupoRepository).save(g);
        }

        @Test
        @DisplayName("Un administrador puede agregar miembros aunque no sea el creador")
        void adminAgregaMiembro() {
            Grupo g = TestData.grupo(10L, "Equipo", creador);
            when(grupoRepository.findById(10L)).thenReturn(Optional.of(g));
            when(usuarioRepository.findById(4L)).thenReturn(Optional.of(nuevo));
            logueadoComo(admin);
            RedirectAttributesModelMap ra = new RedirectAttributesModelMap();

            controller.agregarMiembro(10L, 4L, auth, ra);

            assertThat(g.getMiembros()).contains(nuevo);
            verify(grupoRepository).save(g);
        }

        @Test
        @DisplayName("Un usuario que no es creador ni admin NO puede agregar miembros")
        void otroUsuarioNoAgregaMiembro() {
            Grupo g = TestData.grupo(10L, "Equipo", creador);
            when(grupoRepository.findById(10L)).thenReturn(Optional.of(g));
            when(usuarioRepository.findById(4L)).thenReturn(Optional.of(nuevo));
            logueadoComo(otro);
            RedirectAttributesModelMap ra = new RedirectAttributesModelMap();

            controller.agregarMiembro(10L, 4L, auth, ra);

            assertThat(g.getMiembros()).doesNotContain(nuevo);
            assertThat(ra.getFlashAttributes()).containsKey("mensajeError");
            verify(grupoRepository, never()).save(any());
            verify(auditoriaRepository, never()).save(any());
        }

        @Test
        @DisplayName("El creador puede quitar miembros")
        void creadorQuitaMiembro() {
            Grupo g = TestData.grupo(10L, "Equipo", creador);
            g.getMiembros().add(nuevo);
            when(grupoRepository.findById(10L)).thenReturn(Optional.of(g));
            when(usuarioRepository.findById(4L)).thenReturn(Optional.of(nuevo));
            logueadoComo(creador);
            RedirectAttributesModelMap ra = new RedirectAttributesModelMap();

            controller.quitarMiembro(10L, 4L, auth, ra);

            assertThat(g.getMiembros()).doesNotContain(nuevo);
            verify(grupoRepository).save(g);
        }

        @Test
        @DisplayName("Un usuario sin permiso NO puede quitar miembros")
        void otroUsuarioNoQuitaMiembro() {
            Grupo g = TestData.grupo(10L, "Equipo", creador);
            g.getMiembros().add(nuevo);
            when(grupoRepository.findById(10L)).thenReturn(Optional.of(g));
            when(usuarioRepository.findById(4L)).thenReturn(Optional.of(nuevo));
            logueadoComo(otro);
            RedirectAttributesModelMap ra = new RedirectAttributesModelMap();

            controller.quitarMiembro(10L, 4L, auth, ra);

            assertThat(g.getMiembros()).contains(nuevo);
            assertThat(ra.getFlashAttributes()).containsKey("mensajeError");
            verify(grupoRepository, never()).save(any());
        }

        @Test
        @DisplayName("Si el grupo no existe no hace nada")
        void grupoInexistente() {
            when(grupoRepository.findById(99L)).thenReturn(Optional.empty());
            when(usuarioRepository.findById(4L)).thenReturn(Optional.of(nuevo));
            logueadoComo(creador);
            RedirectAttributesModelMap ra = new RedirectAttributesModelMap();

            String vista = controller.agregarMiembro(99L, 4L, auth, ra);

            assertThat(vista).isEqualTo("redirect:/dashboard");
            assertThat(ra.getFlashAttributes()).isEmpty();
            verify(grupoRepository, never()).save(any());
        }
    }

    @Nested
    @DisplayName("Creación de grupos por usuarios")
    class CrearGrupo {

        @Test
        @DisplayName("El creador queda como miembro y se registra auditoría con hash SHA-256")
        void crearGrupoIncluyeCreadorYAuditoria() {
            logueadoComo(creador);
            when(usuarioRepository.findAllById(List.of(2L))).thenReturn(List.of(otro));

            String vista = controller.crearGrupoUsuario("Proyecto", List.of(2L), auth);

            ArgumentCaptor<Grupo> grupo = ArgumentCaptor.forClass(Grupo.class);
            verify(grupoRepository).save(grupo.capture());
            assertThat(vista).isEqualTo("redirect:/dashboard?grupoCreado");
            assertThat(grupo.getValue().getCreador()).isSameAs(creador);
            assertThat(grupo.getValue().getMiembros()).containsExactlyInAnyOrder(creador, otro);

            ArgumentCaptor<Auditoria> log = ArgumentCaptor.forClass(Auditoria.class);
            verify(auditoriaRepository).save(log.capture());
            assertThat(log.getValue().getAccion()).isEqualTo("CREAR_GRUPO");
            assertThat(log.getValue().getUsuario_id()).isEqualTo(1L);
            assertThat(log.getValue().getHash_integridad()).matches("[0-9a-f]{64}");
            assertThat(log.getValue().getFecha()).isBeforeOrEqualTo(LocalDateTime.now());
        }
    }

    @Nested
    @DisplayName("Dashboard y vistas")
    class Vistas {

        @Test
        @DisplayName("El dashboard cuenta File Shares y Containers y muestra solo mis grupos")
        void dashboardCuentaRecursosYFiltraGrupos() {
            Usuario sinCarpeta = TestData.usuario(50L, "unit-sin-carpeta@test.com", "USUARIO");
            logueadoComo(sinCarpeta);
            when(recursoRepository.findAll()).thenReturn(List.of(
                    recurso("fs-1", "FILE_SHARE"), recurso("fs-2", "FILE_SHARE"), recurso("ct-1", "CONTAINER")));
            Grupo mio = TestData.grupo(900L, "Mio", sinCarpeta);
            Grupo ajeno = TestData.grupo(901L, "Ajeno", creador);
            when(grupoRepository.findAll()).thenReturn(List.of(mio, ajeno));
            when(auditoriaRepository.count()).thenReturn(7L);
            ExtendedModelMap model = new ExtendedModelMap();

            String vista = controller.dashboard(model, auth);

            assertThat(vista).isEqualTo("dashboard");
            assertThat(model.get("totalFileShares")).isEqualTo(2L);
            assertThat(model.get("totalContainers")).isEqualTo(1L);
            assertThat(model.get("operacionesHoy")).isEqualTo(7L);
            assertThat(model.get("espacioUsado")).isEqualTo(String.format("%.2f MB", 0.0));
            @SuppressWarnings("unchecked")
            List<Grupo> misGrupos = (List<Grupo>) model.get("misGrupos");
            assertThat(misGrupos).containsExactly(mio);
        }

        @Test
        @DisplayName("Rutas simples devuelven su plantilla")
        void vistasSimples() {
            assertThat(controller.inicio()).isEqualTo("index");
            assertThat(controller.login()).isEqualTo("login");
            assertThat(controller.auditoria(new ExtendedModelMap())).isEqualTo("auditoria");
        }
    }

    private static Recurso recurso(String nombre, String tipo) {
        Recurso r = new Recurso();
        r.setNombre(nombre);
        r.setTipo(tipo);
        return r;
    }
}
