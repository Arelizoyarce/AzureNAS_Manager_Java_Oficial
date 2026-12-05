package com.azurenas.azure_nas_manager.unit;

import com.azurenas.azure_nas_manager.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.ui.ExtendedModelMap;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Unitaria - AdminController (gestión de usuarios y grupos)")
class AdminControllerTest {

    @Mock private UsuarioRepository usuarioRepo;
    @Mock private RolRepository rolRepo;
    @Mock private AuditoriaRepository audRepo;
    @Mock private GrupoRepository grupoRepo;
    @Mock private PasswordEncoder encoder;

    @InjectMocks
    private AdminController controller;

    @Test
    @DisplayName("Crear usuario: encripta la contraseña, asigna rol USUARIO y registra auditoría")
    void crearUsuarioEncriptaYAsignaRol() {
        Rol rolUsuario = TestData.rol(2, "USUARIO");
        when(rolRepo.findByNombre("USUARIO")).thenReturn(Optional.of(rolUsuario));
        when(encoder.encode("Secreta#1")).thenReturn("HASH");

        String vista = controller.crearUsuario("Ana", "ana@test.com", "Secreta#1");

        ArgumentCaptor<Usuario> captor = ArgumentCaptor.forClass(Usuario.class);
        verify(usuarioRepo).save(captor.capture());
        Usuario guardado = captor.getValue();
        assertThat(vista).isEqualTo("redirect:/admin?exito");
        assertThat(guardado.getCorreo()).isEqualTo("ana@test.com");
        assertThat(guardado.getPassword_hash()).isEqualTo("HASH").isNotEqualTo("Secreta#1");
        assertThat(guardado.getRol()).isSameAs(rolUsuario);
        assertThat(guardado.getEstado()).isTrue();
        assertThat(guardado.getFecha_creacion()).isNotNull();
        verify(audRepo).save(any(Auditoria.class));
    }

    @Test
    @DisplayName("Crear usuario: si el rol USUARIO no existe, lo crea")
    void crearUsuarioCreaRolSiNoExiste() {
        when(rolRepo.findByNombre("USUARIO")).thenReturn(Optional.empty());
        when(rolRepo.save(any(Rol.class))).thenAnswer(inv -> inv.getArgument(0));

        controller.crearUsuario("Luis", "luis@test.com", "Clave#2026");

        ArgumentCaptor<Rol> captor = ArgumentCaptor.forClass(Rol.class);
        verify(rolRepo).save(captor.capture());
        assertThat(captor.getValue().getNombre()).isEqualTo("USUARIO");
    }

    @Test
    @DisplayName("Crear usuario: rechaza un correo que ya existe")
    void crearUsuarioRechazaCorreoDuplicado() {
        when(usuarioRepo.findByCorreo("ana@test.com")).thenReturn(Optional.of(TestData.usuario(5L, "ana@test.com", "USUARIO")));

        String vista = controller.crearUsuario("Ana", "ana@test.com", "Secreta#1");

        assertThat(vista).isEqualTo("redirect:/admin?error=correoDuplicado");
        verify(usuarioRepo, never()).save(any());
    }

    @Test
    @DisplayName("Crear usuario: rechaza contraseñas de menos de 8 caracteres")
    void crearUsuarioRechazaPasswordCorta() {
        String vista = controller.crearUsuario("Ana", "ana2@test.com", "123");

        assertThat(vista).isEqualTo("redirect:/admin?error=passwordCorta");
        verify(usuarioRepo, never()).save(any());
    }

    @Test
    @DisplayName("Crear grupo: guarda los miembros seleccionados")
    void crearGrupoConMiembros() {
        Usuario u1 = TestData.usuario(10L, "u1@test.com", "USUARIO");
        Usuario u2 = TestData.usuario(11L, "u2@test.com", "USUARIO");
        when(usuarioRepo.findAllById(List.of(10L, 11L))).thenReturn(List.of(u1, u2));

        String vista = controller.crearGrupo("Finanzas", List.of(10L, 11L));

        ArgumentCaptor<Grupo> captor = ArgumentCaptor.forClass(Grupo.class);
        verify(grupoRepo).save(captor.capture());
        assertThat(vista).isEqualTo("redirect:/admin?grupoCreado");
        assertThat(captor.getValue().getNombre()).isEqualTo("Finanzas");
        assertThat(captor.getValue().getMiembros()).containsExactlyInAnyOrder(u1, u2);
    }

    @Test
    @DisplayName("Crear grupo sin miembros no consulta usuarios")
    void crearGrupoSinMiembros() {
        controller.crearGrupo("Vacío", null);

        verify(usuarioRepo, never()).findAllById(any());
        verify(grupoRepo).save(any(Grupo.class));
    }

    @Test
    @DisplayName("Panel admin: carga estadísticas y listas en el modelo")
    void panelAdminCargaEstadisticas() {
        when(usuarioRepo.count()).thenReturn(3L);
        when(grupoRepo.count()).thenReturn(4L);
        when(audRepo.count()).thenReturn(40L);
        ExtendedModelMap model = new ExtendedModelMap();

        String vista = controller.panelAdmin(model);

        assertThat(vista).isEqualTo("admin");
        assertThat(model.get("statUsuarios")).isEqualTo(3L);
        assertThat(model.get("statGrupos")).isEqualTo(4L);
        assertThat(model.get("statAuditorias")).isEqualTo(40L);
        assertThat(model).containsKeys("usuarios", "grupos", "logs");
    }

    @Test
    @DisplayName("Consola PowerShell: muestra el comando y lo registra en auditoría")
    void powershellRegistraComando() {
        ExtendedModelMap model = new ExtendedModelMap();

        String vista = controller.powershell("azcopy copy origen destino", model);

        assertThat(vista).isEqualTo("admin");
        assertThat((String) model.get("resultadoConsola")).contains("azcopy copy origen destino");
        ArgumentCaptor<Auditoria> captor = ArgumentCaptor.forClass(Auditoria.class);
        verify(audRepo).save(captor.capture());
        assertThat(captor.getValue().getAccion()).isEqualTo("POWERSHELL");
        assertThat(captor.getValue().getHash_integridad()).matches("[0-9a-f]{64}");
    }
}
