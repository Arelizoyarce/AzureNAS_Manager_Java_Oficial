package com.azurenas.azure_nas_manager.integracion;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Integración del monitoreo: salud pública, métricas protegidas y logs estructurados.
 * Respalda lo que describe docs/PLAN_MONITOREO.md.
 */
@SpringBootTest
@AutoConfigureMockMvc
// Spring Boot desactiva el exportador de métricas en las pruebas; aquí se necesita /actuator/prometheus
@AutoConfigureObservability
@DisplayName("Integración - Monitoreo (Actuator, métricas y logs)")
class MonitoreoIT {

    @Autowired private MockMvc mvc;

    private ListAppender<ILoggingEvent> acceso;
    private ListAppender<ILoggingEvent> auth;

    @BeforeEach
    void capturarLogs() {
        acceso = capturar("http.access");
        auth = capturar("security.auth");
    }

    @AfterEach
    void liberarLogs() {
        ((Logger) LoggerFactory.getLogger("http.access")).detachAppender(acceso);
        ((Logger) LoggerFactory.getLogger("security.auth")).detachAppender(auth);
    }

    private static ListAppender<ILoggingEvent> capturar(String nombre) {
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        ((Logger) LoggerFactory.getLogger(nombre)).addAppender(appender);
        return appender;
    }

    // ---------- Salud y métricas ----------

    @Test
    @DisplayName("/actuator/health es público y responde UP (sin detalles internos)")
    void saludEsPublica() throws Exception {
        mvc.perform(get("/actuator/health"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.status").value("UP"))
           .andExpect(jsonPath("$.components").doesNotExist());
    }

    @Test
    @DisplayName("/actuator/prometheus sin credenciales devuelve 401")
    void metricasSinCredenciales() throws Exception {
        mvc.perform(get("/actuator/prometheus")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("/actuator/prometheus con clave incorrecta devuelve 401")
    void metricasClaveIncorrecta() throws Exception {
        mvc.perform(get("/actuator/prometheus").with(httpBasic("monitor", "incorrecta")))
           .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("/actuator/prometheus con el usuario técnico entrega las métricas")
    void metricasConUsuarioTecnico() throws Exception {
        mvc.perform(get("/actuator/prometheus").with(httpBasic("monitor", "Monitor#Prueba2026")))
           .andExpect(status().isOk())
           .andExpect(content().string(org.hamcrest.Matchers.containsString("jvm_memory_used_bytes")))
           .andExpect(content().string(org.hamcrest.Matchers.containsString("application=\"azurenas-manager\"")));
    }

    @Test
    @DisplayName("Endpoints sensibles de Actuator (env, heapdump) no están expuestos")
    void endpointsSensiblesNoExpuestos() throws Exception {
        for (String ruta : new String[]{"/actuator/env", "/actuator/heapdump", "/actuator/beans"}) {
            mvc.perform(get(ruta).with(httpBasic("monitor", "Monitor#Prueba2026")))
               .andExpect(status().isNotFound());
        }
    }

    // ---------- Logs estructurados ----------

    @Test
    @DisplayName("Cada petición se registra con método, ruta, estado y X-Request-Id")
    void registraPeticiones() throws Exception {
        var res = mvc.perform(get("/login")).andExpect(status().isOk()).andReturn();

        assertThat(res.getResponse().getHeader("X-Request-Id")).hasSize(8);
        assertThat(acceso.list).anySatisfy(e -> {
            assertThat(e.getFormattedMessage()).contains("metodo=GET", "ruta=/login", "estado=200", "duracion_ms=");
            assertThat(e.getLevel().toString()).isEqualTo("INFO");
        });
    }

    @Test
    @DisplayName("Una petición rechazada por la seguridad (sin sesión) también queda registrada")
    void registraPeticionesRechazadasPorSeguridad() throws Exception {
        mvc.perform(get("/dashboard")).andExpect(status().is3xxRedirection());

        assertThat(acceso.list).anySatisfy(e ->
            assertThat(e.getFormattedMessage()).contains("ruta=/dashboard", "estado=302"));
    }

    @Test
    @DisplayName("Un 403 (POST sin token CSRF) se registra con nivel WARN")
    void cuatroXXSonWarn() throws Exception {
        mvc.perform(post("/login").param("username", "x@azurenas.test").param("password", "x"))
           .andExpect(status().isForbidden());

        assertThat(acceso.list).anySatisfy(e -> {
            assertThat(e.getFormattedMessage()).contains("metodo=POST", "ruta=/login", "estado=403");
            assertThat(e.getLevel().toString()).isEqualTo("WARN");
        });
    }

    @Test
    @DisplayName("Los sondeos de /actuator no llenan el log de acceso")
    void sondeosNoGeneranRuido() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());

        assertThat(acceso.list).noneSatisfy(e -> assertThat(e.getFormattedMessage()).contains("/actuator/"));
    }

    @Test
    @DisplayName("Un inicio de sesión fallido queda en security.auth como WARN y sin la contraseña")
    void registraLoginFallido() throws Exception {
        mvc.perform(formLogin("/login").user("username", "nadie@azurenas.test").password("password", "SecretaMala#1"))
           .andExpect(redirectedUrl("/login?error"));

        assertThat(auth.list).anySatisfy(e -> {
            assertThat(e.getLevel().toString()).isEqualTo("WARN");
            assertThat(e.getFormattedMessage()).contains("evento=LOGIN_FALLIDO", "usuario=nadie@azurenas.test", "ip=");
        });
        assertThat(auth.list).noneSatisfy(e -> assertThat(e.getFormattedMessage()).contains("SecretaMala#1"));
        assertThat(acceso.list).noneSatisfy(e -> assertThat(e.getFormattedMessage()).contains("SecretaMala#1"));
    }
}
