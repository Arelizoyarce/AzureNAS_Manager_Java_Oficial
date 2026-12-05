package com.azurenas.azure_nas_manager;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Controller
public class HomeController {

    private final RecursoRepository recursoRepository;
    private final AuditoriaRepository auditoriaRepository;
    private final UsuarioRepository usuarioRepository;
    private final GrupoRepository grupoRepository;
    private final Path rootLocation = Paths.get("uploads");

    public HomeController(RecursoRepository recursoRepository, AuditoriaRepository auditoriaRepository, UsuarioRepository usuarioRepository, GrupoRepository grupoRepository) {
        this.recursoRepository = recursoRepository;
        this.auditoriaRepository = auditoriaRepository;
        this.usuarioRepository = usuarioRepository;
        this.grupoRepository = grupoRepository;
    }

    private void log(String mod, String acc, String desc, String username) {
        Auditoria a = new Auditoria();
        a.setModulo(mod); a.setAccion(acc); a.setDescripcion(desc);
        a.setIp_usuario(AuditoriaUtil.ipCliente()); a.setFecha(LocalDateTime.now());
        Usuario u = usuarioRepository.findByCorreo(username).orElse(null);
        a.setUsuario_id(u != null ? u.getId_usuario() : null);
        a.setHash_integridad(AuditoriaUtil.sha256(mod + acc + desc + a.getFecha().toString()));
        auditoriaRepository.save(a);
    }

    // ===================== CONTROL DE ACCESO (corrige IDOR) =====================

    private static boolean esAdmin(Usuario u) {
        return u != null && u.getRol() != null && "ADMINISTRADOR".equals(u.getRol().getNombre());
    }

    /** Un usuario puede usar los archivos de un grupo si es administrador, creador o miembro. */
    private static boolean puedeAccederGrupo(Usuario u, Grupo g) {
        if (u == null || g == null) return false;
        if (esAdmin(u)) return true;
        Long id = u.getId_usuario();
        boolean esCreador = g.getCreador() != null && id.equals(g.getCreador().getId_usuario());
        boolean esMiembro = g.getMiembros() != null && g.getMiembros().stream().anyMatch(m -> id.equals(m.getId_usuario()));
        return esCreador || esMiembro;
    }

    /** Devuelve el grupo si el usuario tiene acceso; si no, responde 404 o 403. */
    private Grupo grupoAutorizado(Long grupoId, Authentication auth) {
        Grupo g = grupoRepository.findById(grupoId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Grupo no encontrado"));
        Usuario u = usuarioRepository.findByCorreo(auth.getName()).orElse(null);
        if (!puedeAccederGrupo(u, g)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No perteneces a este grupo");
        }
        return g;
    }

    private List<Grupo> gruposAccesibles(Usuario u) {
        if (u == null) return List.of();
        return grupoRepository.findAll().stream().filter(g -> puedeAccederGrupo(u, g)).toList();
    }

    /** Busca un archivo en la carpeta del usuario y luego solo en los grupos a los que tiene acceso. */
    private Path buscarArchivo(String username, String nombre) {
        Path propio = RutaSegura.resolver(rootLocation.resolve(username), nombre);
        if (Files.exists(propio)) return propio;
        Usuario u = usuarioRepository.findByCorreo(username).orElse(null);
        for (Grupo g : gruposAccesibles(u)) {
            Path enGrupo = RutaSegura.resolver(rootLocation.resolve("grupo_" + g.getId_grupo()), nombre);
            if (Files.exists(enGrupo)) return enGrupo;
        }
        return null;
    }

    private static void enviarArchivo(Path file, String nombre, boolean preview, HttpServletResponse response) throws IOException {
        response.setContentType("application/octet-stream");
        ContentDisposition cd = (preview ? ContentDisposition.inline() : ContentDisposition.attachment())
                .filename(nombre, StandardCharsets.UTF_8).build();
        response.setHeader("Content-Disposition", cd.toString());
        Files.copy(file, response.getOutputStream());
        response.flushBuffer();
    }

    @GetMapping("/") public String inicio() { return "index"; }
    @GetMapping("/login") public String login() { return "login"; }

    @GetMapping("/dashboard")
    public String dashboard(Model model, Authentication auth) {
        String username = auth.getName();
        Usuario usuarioLogueado = usuarioRepository.findByCorreo(username).orElse(null);
        
        List<Recurso> recursos = recursoRepository.findAll();
        long totalBytes = 0; long totalArchivos = 0;
        Path userDir = rootLocation.resolve(username);
        try {
            if (Files.exists(userDir)) {
                List<Path> files = Files.list(userDir).filter(Files::isRegularFile).toList();
                totalArchivos = files.size();
                totalBytes = files.stream().mapToLong(p -> p.toFile().length()).sum();
            }
        } catch (IOException e) {}

        double mb = (double) totalBytes / (1024 * 1024);
        
        model.addAttribute("usuarioLogueado", usuarioLogueado);
        model.addAttribute("usuarios", usuarioRepository.findAll()); 
        
        List<Grupo> misGrupos = new ArrayList<>();
        if (usuarioLogueado != null) {
            misGrupos = grupoRepository.findAll().stream()
                .filter(g -> (g.getMiembros() != null && g.getMiembros().contains(usuarioLogueado))
                        || (g.getCreador() != null && g.getCreador().equals(usuarioLogueado)))
                .toList();
        }
        model.addAttribute("misGrupos", misGrupos);

        Map<Long, List<String>> archivosPorGrupo = new HashMap<>();
        for (Grupo g : misGrupos) {
            List<String> files = new ArrayList<>();
            Path groupDir = rootLocation.resolve("grupo_" + g.getId_grupo());
            try {
                if (Files.exists(groupDir)) {
                    Files.list(groupDir).forEach(p -> files.add(p.getFileName().toString()));
                }
            } catch (IOException e) {}
            archivosPorGrupo.put(g.getId_grupo(), files);
        }
        model.addAttribute("archivosPorGrupo", archivosPorGrupo);
        
        model.addAttribute("recursos", recursos);
        model.addAttribute("totalFileShares", recursos.stream().filter(r -> "FILE_SHARE".equals(r.getTipo())).count());
        model.addAttribute("totalContainers", recursos.stream().filter(r -> "CONTAINER".equals(r.getTipo())).count());
        model.addAttribute("operacionesHoy", auditoriaRepository.count());
        model.addAttribute("espacioUsado", String.format("%.2f MB", mb));
        model.addAttribute("archivosSubidos", totalArchivos);
        
        return "dashboard";
    }

    @PostMapping("/crear-grupo-usuario")
    public String crearGrupoUsuario(@RequestParam String nombreGrupo, @RequestParam(required = false) List<Long> usuariosIds, Authentication auth) {
        String username = auth.getName();
        Usuario creador = usuarioRepository.findByCorreo(username).orElse(null);
        
        Grupo g = new Grupo();
        g.setNombre(nombreGrupo);
        g.setDescripcion("Grupo creado por " + username);
        g.setCreador(creador);
        
        Set<Usuario> miembros = new HashSet<>();
        if (creador != null) miembros.add(creador);
        if (usuariosIds != null) miembros.addAll(usuarioRepository.findAllById(usuariosIds));
        
        g.setMiembros(miembros);
        grupoRepository.save(g);
        log("Dashboard", "CREAR_GRUPO", "El usuario creó el grupo: " + nombreGrupo, username);
        return "redirect:/dashboard?grupoCreado";
    }

    @PostMapping("/grupo/agregar-miembro")
    public String agregarMiembro(@RequestParam Long grupoId, @RequestParam Long usuarioId, Authentication auth, RedirectAttributes ra) {
        Grupo g = grupoRepository.findById(grupoId).orElse(null);
        Usuario u = usuarioRepository.findById(usuarioId).orElse(null);
        Usuario current = usuarioRepository.findByCorreo(auth.getName()).orElse(null);

        if (g != null && u != null && current != null) {
            boolean isCreador = g.getCreador() != null && g.getCreador().getId_usuario().equals(current.getId_usuario());
            boolean isAdmin = current.getRol() != null && current.getRol().getNombre().equals("ADMINISTRADOR");
            
            if (isCreador || isAdmin) {
                g.getMiembros().add(u);
                grupoRepository.save(g);
                log("Dashboard", "AGREGAR_MIEMBRO", "Añadió a " + u.getNombres() + " al grupo " + g.getNombre(), auth.getName());
                ra.addFlashAttribute("mensajeExito", "Miembro añadido correctamente.");
            } else {
                ra.addFlashAttribute("mensajeError", "No tienes permiso para añadir miembros a este grupo.");
            }
        }
        return "redirect:/dashboard";
    }

    @PostMapping("/grupo/quitar-miembro")
    public String quitarMiembro(@RequestParam Long grupoId, @RequestParam Long usuarioId, Authentication auth, RedirectAttributes ra) {
        Grupo g = grupoRepository.findById(grupoId).orElse(null);
        Usuario u = usuarioRepository.findById(usuarioId).orElse(null);
        Usuario current = usuarioRepository.findByCorreo(auth.getName()).orElse(null);

        if (g != null && u != null && current != null) {
            boolean isCreador = g.getCreador() != null && g.getCreador().getId_usuario().equals(current.getId_usuario());
            boolean isAdmin = current.getRol() != null && current.getRol().getNombre().equals("ADMINISTRADOR");
            
            if (isCreador || isAdmin) {
                g.getMiembros().remove(u);
                grupoRepository.save(g);
                log("Dashboard", "QUITAR_MIEMBRO", "Quitó a " + u.getNombres() + " del grupo " + g.getNombre(), auth.getName());
                ra.addFlashAttribute("mensajeExito", "Miembro eliminado correctamente.");
            } else {
                ra.addFlashAttribute("mensajeError", "No tienes permiso para quitar miembros de este grupo.");
            }
        }
        return "redirect:/dashboard";
    }

    @PostMapping("/grupo/subir-archivo")
    public String subirArchivoGrupo(@RequestParam("archivo") MultipartFile archivo, @RequestParam("grupoId") Long grupoId, RedirectAttributes ra, Authentication auth) {
        grupoAutorizado(grupoId, auth);
        if (!archivo.isEmpty()) {
            try {
                String nombre = RutaSegura.nombreArchivo(archivo.getOriginalFilename());
                Path groupDir = rootLocation.resolve("grupo_" + grupoId);
                Files.createDirectories(groupDir);
                Files.copy(archivo.getInputStream(), RutaSegura.resolver(groupDir, nombre), StandardCopyOption.REPLACE_EXISTING);
                log("Grupo", "SUBIR", "Subió " + nombre + " al grupo ID " + grupoId, auth.getName());
                ra.addFlashAttribute("mensajeExito", "¡Archivo subido al grupo exitosamente!");
            } catch (IllegalArgumentException e) {
                ra.addFlashAttribute("mensajeError", e.getMessage());
            } catch (IOException e) {
                ra.addFlashAttribute("mensajeError", "No se pudo subir el archivo.");
            }
        }
        return "redirect:/dashboard";
    }

    @GetMapping("/grupo/descargar-archivo")
    public void descargarArchivoGrupo(@RequestParam("grupoId") Long grupoId, @RequestParam("nombre") String nombre, @RequestParam(value = "preview", required = false, defaultValue = "false") boolean preview, HttpServletResponse response, Authentication auth) {
        grupoAutorizado(grupoId, auth);
        try {
            Path file = RutaSegura.resolver(rootLocation.resolve("grupo_" + grupoId), nombre);
            if (!Files.isRegularFile(file)) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
                return;
            }
            enviarArchivo(file, nombre, preview, response);
            log("Grupo", preview ? "VISTA_PREVIA" : "DESCARGAR", "Accedió a " + nombre, auth.getName());
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nombre de archivo no válido");
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    @PostMapping("/grupo/eliminar-archivo")
    public String eliminarArchivoGrupo(@RequestParam("grupoId") Long grupoId, @RequestParam("nombre") String nombre, RedirectAttributes ra, Authentication auth) {
        grupoAutorizado(grupoId, auth);
        try {
            Path file = RutaSegura.resolver(rootLocation.resolve("grupo_" + grupoId), nombre);
            Files.deleteIfExists(file);
            log("Grupo", "ELIMINAR", "Eliminó " + nombre, auth.getName());
            ra.addFlashAttribute("mensajeExito", "¡Archivo eliminado del grupo!");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("mensajeError", "Nombre de archivo no válido.");
        } catch (IOException e) {
            ra.addFlashAttribute("mensajeError", "No se pudo eliminar el archivo.");
        }
        return "redirect:/dashboard";
    }

    @GetMapping("/explorador")
    public String explorador(@RequestParam(value = "recurso", required = false, defaultValue = "fs-seguridad-info") String recurso, Model model, Authentication auth) {
        String username = auth.getName();
        Usuario usuarioLogueado = usuarioRepository.findByCorreo(username).orElse(null);
        List<String> archivos = new ArrayList<>();
        
        Path userDir = rootLocation.resolve(username);
        try { if (Files.exists(userDir)) Files.list(userDir).forEach(p -> archivos.add(p.getFileName().toString())); } catch (IOException e) { }
        
        List<Grupo> misGrupos = new ArrayList<>();
        if (usuarioLogueado != null) {
            misGrupos = grupoRepository.findAll().stream()
                .filter(g -> (g.getMiembros() != null && g.getMiembros().contains(usuarioLogueado))
                        || (g.getCreador() != null && g.getCreador().equals(usuarioLogueado)))
                .toList();
            for (Grupo g : misGrupos) {
                Path groupDir = rootLocation.resolve("grupo_" + g.getId_grupo());
                try { 
                    if (Files.exists(groupDir)) {
                        Files.list(groupDir).forEach(p -> archivos.add("🏢 [" + g.getNombre() + "] " + p.getFileName().toString())); 
                    }
                } catch (IOException e) { }
            }
        }
        model.addAttribute("misGrupos", misGrupos);
        model.addAttribute("usuarioLogueado", usuarioLogueado);
        model.addAttribute("carpetaActual", recurso + " / 2026 / Informes");
        model.addAttribute("nombreRecurso", recurso);
        model.addAttribute("archivos", archivos);
        model.addAttribute("usuarios", usuarioRepository.findAll()); 
        return "explorador";
    }

    @GetMapping("/busqueda")
    public String busqueda(@RequestParam(value = "q", required = false) String q, @RequestParam(value = "ext", required = false) String ext, Model model, Authentication auth) {
        String username = auth.getName();
        List<String> resultados = new ArrayList<>();
        Path userDir = rootLocation.resolve(username);
        try {
            if (Files.exists(userDir)) {
                Stream<Path> files = Files.list(userDir);
                if (q != null && !q.isEmpty()) files = files.filter(p -> p.getFileName().toString().toLowerCase().contains(q.toLowerCase()));
                if (ext != null && !ext.isEmpty()) files = files.filter(p -> p.getFileName().toString().endsWith(ext));
                resultados = files.map(p -> p.getFileName().toString()).collect(Collectors.toList());
            }
        } catch (IOException e) { }
        if (q != null && !q.isEmpty()) log("Búsqueda", "FILTRAR", "Buscó: " + q, username);
        
        model.addAttribute("usuarioLogueado", usuarioRepository.findByCorreo(username).orElse(null));
        model.addAttribute("resultados", resultados);
        model.addAttribute("query", q);
        return "busqueda";
    }

    @GetMapping("/transferencias")
    public String transferencias(Model model, Authentication auth) {
        String username = auth.getName();
        List<String> subidos = new ArrayList<>();
        Path userDir = rootLocation.resolve(username);
        try { if (Files.exists(userDir)) Files.list(userDir).forEach(p -> subidos.add(p.getFileName().toString())); } catch (IOException e) {}
        model.addAttribute("usuarioLogueado", usuarioRepository.findByCorreo(username).orElse(null));
        model.addAttribute("archivosSubidos", subidos);
        return "transferencias";
    }

    @PostMapping("/subir-archivo-real")
    public String subir(@RequestParam("archivo") MultipartFile archivo, RedirectAttributes ra, Authentication auth) {
        String username = auth.getName();
        if (!archivo.isEmpty()) {
            try {
                String nombre = RutaSegura.nombreArchivo(archivo.getOriginalFilename());
                Path userDir = rootLocation.resolve(username);
                Files.createDirectories(userDir);
                Files.copy(archivo.getInputStream(), RutaSegura.resolver(userDir, nombre), StandardCopyOption.REPLACE_EXISTING);
                log("Transferencias", "SUBIR", "Subió: " + nombre, username);
                ra.addFlashAttribute("mensajeExito", "¡Archivo " + nombre + " subido exitosamente!");
            } catch (IllegalArgumentException e) {
                ra.addFlashAttribute("mensajeError", e.getMessage());
            } catch (IOException e) {
                ra.addFlashAttribute("mensajeError", "No se pudo subir el archivo.");
            }
        }
        return "redirect:/transferencias";
    }

    @PostMapping("/transferir-archivo")
    public String transferir(@RequestParam("archivo") String archivo, @RequestParam("destino") String destino, RedirectAttributes ra, Authentication auth) {
        String username = auth.getName();
        try {
            String nombreReal = archivo.replaceAll("^🏢 \\[[^\\]]+\\] ", "").trim();
            Path origen = buscarArchivo(username, nombreReal);
            if (origen == null) {
                ra.addFlashAttribute("mensajeError", "El archivo no existe o no tienes acceso.");
                return "redirect:/explorador";
            }
            Path destinoDir;
            if (destino.startsWith("GRUPO_")) {
                Long grupoId = Long.valueOf(destino.substring("GRUPO_".length()));
                grupoAutorizado(grupoId, auth);
                destinoDir = rootLocation.resolve("grupo_" + grupoId);
            } else if (usuarioRepository.findByCorreo(destino).isPresent()) {
                destinoDir = RutaSegura.resolver(rootLocation, destino);
            } else {
                ra.addFlashAttribute("mensajeError", "Destino no válido.");
                return "redirect:/explorador";
            }
            Files.createDirectories(destinoDir);
            Files.copy(origen, RutaSegura.resolver(destinoDir, nombreReal), StandardCopyOption.REPLACE_EXISTING);
            log("Explorador", "TRANSFERIR", "Transfirió " + nombreReal + " a " + destino, username);
            ra.addFlashAttribute("mensajeExito", "¡Archivo compartido exitosamente!");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("mensajeError", "Nombre o destino no válido.");
        } catch (IOException e) {
            ra.addFlashAttribute("mensajeError", "No se pudo transferir el archivo.");
        }
        return "redirect:/explorador";
    }

    @PostMapping("/eliminar-archivo")
    public String eliminar(@RequestParam("archivo") String archivo, RedirectAttributes ra, Authentication auth) {
        String username = auth.getName();
        try {
            String nombreReal = archivo.replaceAll("^🏢 \\[[^\\]]+\\] ", "").trim();
            Path file = buscarArchivo(username, nombreReal);
            if (file == null) {
                ra.addFlashAttribute("mensajeError", "El archivo no existe o no tienes acceso.");
                return "redirect:/explorador";
            }
            Files.deleteIfExists(file);
            log("Explorador", "ELIMINAR", "Eliminó: " + nombreReal, username);
            ra.addFlashAttribute("mensajeExito", "¡Archivo eliminado!");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("mensajeError", "Nombre de archivo no válido.");
        } catch (IOException e) {
            ra.addFlashAttribute("mensajeError", "No se pudo eliminar el archivo.");
        }
        return "redirect:/explorador";
    }

    @PostMapping("/crear-carpeta")
    public String crearCarpeta(@RequestParam("nombreCarpeta") String nombreCarpeta, RedirectAttributes ra, Authentication auth) {
        String username = auth.getName();
        try {
            String nombre = RutaSegura.nombreCarpeta(nombreCarpeta);
            Path carpeta = RutaSegura.resolver(rootLocation.resolve(username), nombre);
            Files.createDirectories(carpeta);
            log("Explorador", "CREAR_CARPETA", "Creó carpeta: " + nombre, username);
            ra.addFlashAttribute("mensajeExito", "¡Carpeta " + nombre + " creada!");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("mensajeError", e.getMessage());
        } catch (IOException e) {
            ra.addFlashAttribute("mensajeError", "No se pudo crear la carpeta.");
        }
        return "redirect:/explorador";
    }

    @GetMapping("/descargar-archivo")
    public void descargar(@RequestParam("nombre") String nombre, @RequestParam(value = "preview", required = false, defaultValue = "false") boolean preview, HttpServletResponse response, Authentication auth) {
        String username = auth.getName();
        try {
            String nombreReal = nombre.replaceAll("^🏢 \\[[^\\]]+\\] ", "").trim();
            Path file = buscarArchivo(username, nombreReal);
            // Antes se CREABA un archivo si no existía: ahora responde 404
            if (file == null || !Files.isRegularFile(file)) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
                return;
            }
            enviarArchivo(file, nombreReal, preview, response);
            log("Explorador", preview ? "VISTA_PREVIA" : "DESCARGAR", (preview?"Vio: ":"Descargó: ") + nombreReal, username);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nombre de archivo no válido");
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    @GetMapping("/auditoria")
    public String auditoria(Model model) {
        model.addAttribute("logs", auditoriaRepository.findAllByOrderByFechaDesc());
        return "auditoria";
    }
}