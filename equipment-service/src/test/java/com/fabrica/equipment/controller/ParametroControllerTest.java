package com.fabrica.equipment.controller;

import com.fabrica.equipment.domain.Filial;
import com.fabrica.equipment.repository.FilialRepository;
import com.fabrica.equipment.support.TestJwtFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ParametroControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private FilialRepository filialRepository;

    @Test
    void shouldResolveFilialPrecedenceOverGlobalAndValidateParameterTypes() throws Exception {
        Filial f1 = new Filial();
        f1.setNome("Nerópolis");
        f1.setCnpj("81111111000101");
        f1 = filialRepository.saveAndFlush(f1);

        Filial f2 = new Filial();
        f2.setNome("Goiânia");
        f2.setCnpj("82222222000102");
        f2 = filialRepository.saveAndFlush(f2);

        String adminGlobal = TestJwtFactory.globalAdmin();
        String adminF1 = TestJwtFactory.localAdmin(f1.getId());

        // Seed global padrão: DIAS_ANTECEDENCIA_AVISO = 30
        mockMvc.perform(get("/api/v1/parametros")
                .header("Authorization", "Bearer " + adminGlobal)
                .param("filialId", f1.getId().toString()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.chave=='DIAS_ANTECEDENCIA_AVISO')].valor", hasItem("30")));

        // Sobrescrever apenas para f1 -> 45
        mockMvc.perform(put("/api/v1/parametros/DIAS_ANTECEDENCIA_AVISO")
                .header("Authorization", "Bearer " + adminF1)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "filialId", f1.getId().toString(),
                    "valor", "45"
                ))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.valor").value("45"))
            .andExpect(jsonPath("$.filialIdEfetiva").value(f1.getId().toString()));

        // f1 resolve 45, f2 continua resolvendo global 30
        mockMvc.perform(get("/api/v1/parametros")
                .header("Authorization", "Bearer " + adminGlobal)
                .param("filialId", f1.getId().toString()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.chave=='DIAS_ANTECEDENCIA_AVISO')].valor", hasItem("45")));

        mockMvc.perform(get("/api/v1/parametros")
                .header("Authorization", "Bearer " + adminGlobal)
                .param("filialId", f2.getId().toString()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.chave=='DIAS_ANTECEDENCIA_AVISO')].valor", hasItem("30")));

        // Valor não numérico para NUMERO -> 422
        mockMvc.perform(put("/api/v1/parametros/DIAS_ANTECEDENCIA_AVISO")
                .header("Authorization", "Bearer " + adminGlobal)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "filialId", "-1",
                    "valor", "nao-e-numero"
                ))))
            .andExpect(status().isUnprocessableEntity());

        // Valor fora da lista permitida para TIPO_CERTIFICADO_PADRAO -> 422
        mockMvc.perform(put("/api/v1/parametros/TIPO_CERTIFICADO_PADRAO")
                .header("Authorization", "Bearer " + adminGlobal)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "filialId", "-1",
                    "valor", "INEXISTENTE"
                ))))
            .andExpect(status().isUnprocessableEntity());

        // Admin local não pode alterar parâmetro global "-1" -> 403
        mockMvc.perform(put("/api/v1/parametros/DIAS_ANTECEDENCIA_AVISO")
                .header("Authorization", "Bearer " + adminF1)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "filialId", "-1",
                    "valor", "60"
                ))))
            .andExpect(status().isForbidden());
    }
}
