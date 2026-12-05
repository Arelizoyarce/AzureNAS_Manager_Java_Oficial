package com.azurenas.azure_nas_manager.unit;

import com.azurenas.azure_nas_manager.Grupo;
import com.azurenas.azure_nas_manager.Rol;
import com.azurenas.azure_nas_manager.Usuario;

import java.util.HashSet;

/** Objetos de prueba reutilizables para las pruebas unitarias. */
final class TestData {

    private TestData() { }

    static Rol rol(int id, String nombre) {
        Rol r = new Rol();
        r.setId_rol(id);
        r.setNombre(nombre);
        return r;
    }

    static Usuario usuario(long id, String correo, String rol) {
        Usuario u = new Usuario();
        u.setId_usuario(id);
        u.setNombres("Nombre" + id);
        u.setApellidos("Apellido");
        u.setCorreo(correo);
        u.setPassword_hash("$2a$10$hash");
        u.setEstado(true);
        u.setRol(rol == null ? null : rol(rol.equals("ADMINISTRADOR") ? 1 : 2, rol));
        return u;
    }

    static Grupo grupo(long id, String nombre, Usuario creador) {
        Grupo g = new Grupo();
        g.setId_grupo(id);
        g.setNombre(nombre);
        g.setCreador(creador);
        g.setMiembros(new HashSet<>());
        if (creador != null) g.getMiembros().add(creador);
        return g;
    }
}
