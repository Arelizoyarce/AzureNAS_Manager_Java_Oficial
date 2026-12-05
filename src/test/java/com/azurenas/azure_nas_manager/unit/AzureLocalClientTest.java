package com.azurenas.azure_nas_manager.unit;

import com.azurenas.azure_nas_manager.AlmacenamientoClient;
import com.azurenas.azure_nas_manager.AzureLocalClient;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Unitaria - AzureLocalClient (cliente de almacenamiento simulado)")
class AzureLocalClientTest {

    @Test
    @DisplayName("Lista los archivos de ejemplo de la carpeta")
    void listaArchivosDeEjemplo() {
        AlmacenamientoClient client = new AzureLocalClient();

        assertThat(client.listarArchivos("fs-seguridad-info"))
                .hasSize(3)
                .contains("Matriz-riesgos-Q3.xlsx");
    }
}
