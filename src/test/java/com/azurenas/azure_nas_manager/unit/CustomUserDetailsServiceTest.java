package com.azurenas.azure_nas_manager.unit;

import com.azurenas.azure_nas_manager.CustomUserDetailsService;
import com.azurenas.azure_nas_manager.Usuario;
import com.azurenas.azure_nas_manager.UsuarioRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Unitaria - CustomUserDetailsService (autenticación)")
class CustomUserDetailsServiceTest {

    @Mock
    private UsuarioRepository usuarioRepository;

    @InjectMocks
    private CustomUserDetailsService service;

    @Test
    @DisplayName("Carga un administrador con ROLE_ADMINISTRADOR")
    void cargaAdministradorConSuRol() {
        Usuario admin = TestData.usuario(1L, "admin@test.com", "ADMINISTRADOR");
        when(usuarioRepository.findByCorreo("admin@test.com")).thenReturn(Optional.of(admin));

        UserDetails details = service.loadUserByUsername("admin@test.com");

        assertThat(details.getUsername()).isEqualTo("admin@test.com");
        assertThat(details.getPassword()).isEqualTo(admin.getPassword_hash());
        assertThat(details.getAuthorities()).extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_ADMINISTRADOR");
    }

    @Test
    @DisplayName("Si el usuario no tiene rol, se le asigna USUARIO por defecto")
    void usuarioSinRolRecibeRolUsuario() {
        Usuario sinRol = TestData.usuario(2L, "sinrol@test.com", null);
        when(usuarioRepository.findByCorreo("sinrol@test.com")).thenReturn(Optional.of(sinRol));

        UserDetails details = service.loadUserByUsername("sinrol@test.com");

        assertThat(details.getAuthorities()).extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_USUARIO");
    }

    @Test
    @DisplayName("Un correo inexistente lanza UsernameNotFoundException")
    void correoInexistenteLanzaExcepcion() {
        when(usuarioRepository.findByCorreo("nadie@test.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.loadUserByUsername("nadie@test.com"))
                .isInstanceOf(UsernameNotFoundException.class);
    }
}
