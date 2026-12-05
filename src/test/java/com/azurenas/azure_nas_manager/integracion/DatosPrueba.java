package com.azurenas.azure_nas_manager.integracion;

import com.azurenas.azure_nas_manager.*;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;

/** Crea y limpia los datos que necesitan las pruebas de integración web. */
final class DatosPrueba {

    static final String ADMIN = "it-admin@test.com";
    static final String USUARIO = "it-usuario@test.com";
    static final String PASSWORD = "Clave#2026";

    private DatosPrueba() { }

    static void crearUsuarios(RolRepository roles, UsuarioRepository usuarios, PasswordEncoder encoder) {
        Rol admin = roles.findByNombre("ADMINISTRADOR").orElseGet(() -> roles.save(rol("ADMINISTRADOR")));
        Rol usuario = roles.findByNombre("USUARIO").orElseGet(() -> roles.save(rol("USUARIO")));
        if (usuarios.findByCorreo(ADMIN).isEmpty()) usuarios.save(usuario(ADMIN, "Admin", admin, encoder));
        if (usuarios.findByCorreo(USUARIO).isEmpty()) usuarios.save(usuario(USUARIO, "Usuario", usuario, encoder));
    }

    static void limpiar(GrupoRepository grupos, AuditoriaRepository auditorias, UsuarioRepository usuarios, RolRepository roles) {
        grupos.deleteAll();
        auditorias.deleteAll();
        usuarios.deleteAll();
        roles.deleteAll();
    }

    private static Rol rol(String nombre) {
        Rol r = new Rol();
        r.setNombre(nombre);
        return r;
    }

    private static Usuario usuario(String correo, String nombre, Rol rol, PasswordEncoder encoder) {
        Usuario u = new Usuario();
        u.setNombres(nombre);
        u.setApellidos("IT");
        u.setCorreo(correo);
        u.setPassword_hash(encoder.encode(PASSWORD));
        u.setEstado(true);
        u.setFecha_creacion(LocalDateTime.now());
        u.setRol(rol);
        return u;
    }
}
