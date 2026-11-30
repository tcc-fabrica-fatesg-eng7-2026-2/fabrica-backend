package com.fabrica.equipment.controller;

import com.fabrica.equipment.domain.Departamento;
import com.fabrica.equipment.repository.DepartamentoRepository;
import com.fabrica.equipment.support.TestJwtFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class FilialControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private DepartamentoRepository departamentoRepository;

    @Test
    void shouldManageFiliaisEnforceCnpjUniquenessRbacAndSafeDeactivation() throws Exception {
        String globalAdmin = TestJwtFactory.globalAdmin();

        MvcResult res = mockMvc.perform(post("/api/v1/filiais")
                .header("Authorization", "Bearer " + globalAdmin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "nome", "Fábrica Nerópolis",
                    "cnpj", "11.222.333/0001-81",
                    "endereco", "Rodovia GO-080, Nerópolis - GO"
                ))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.cnpj").value("11222333000181"))
            .andExpect(jsonPath("$.ativo").value(true))
            .andReturn();

        UUID filialId = UUID.fromString(objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText());

        // CNPJ duplicado -> 409 RFC 7807
        mockMvc.perform(post("/api/v1/filiais")
                .header("Authorization", "Bearer " + globalAdmin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "nome", "Outra Filial",
                    "cnpj", "11222333000181"
                ))))
            .andExpect(status().isConflict())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Admin local não pode criar filial -> 403
        mockMvc.perform(post("/api/v1/filiais")
                .header("Authorization", "Bearer " + TestJwtFactory.localAdmin(filialId))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "nome", "Filial Proibida",
                    "cnpj", "99888777000166"
                ))))
            .andExpect(status().isForbidden());

        // Atualizar nome
        mockMvc.perform(patch("/api/v1/filiais/" + filialId)
                .header("Authorization", "Bearer " + globalAdmin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("nome", "Planta Nerópolis"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.nome").value("Planta Nerópolis"));

        // Departamento ativo bloqueia inativação da filial -> 409
        Departamento d = new Departamento();
        d.setFilialId(filialId);
        d.setNome("LABORATÓRIO");
        d = departamentoRepository.saveAndFlush(d);

        mockMvc.perform(delete("/api/v1/filiais/" + filialId)
                .header("Authorization", "Bearer " + globalAdmin))
            .andExpect(status().isConflict())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Após inativar departamento, filial pode ser inativada
        d.setAtivo(false);
        departamentoRepository.saveAndFlush(d);

        mockMvc.perform(delete("/api/v1/filiais/" + filialId)
                .header("Authorization", "Bearer " + globalAdmin))
            .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/filiais/" + filialId)
                .header("Authorization", "Bearer " + globalAdmin))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.ativo").value(false));
    }
}
