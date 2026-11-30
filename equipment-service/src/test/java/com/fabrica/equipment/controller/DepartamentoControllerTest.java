package com.fabrica.equipment.controller;

import com.fabrica.equipment.domain.ClassificacaoInstrumento;
import com.fabrica.equipment.domain.Filial;
import com.fabrica.equipment.domain.FrequenciaCalibracao;
import com.fabrica.equipment.domain.Instrumento;
import com.fabrica.equipment.repository.FilialRepository;
import com.fabrica.equipment.repository.InstrumentoRepository;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DepartamentoControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private FilialRepository filialRepository;

    @Autowired
    private InstrumentoRepository instrumentoRepository;

    private Filial saveFilial(String nome, String cnpj) {
        Filial f = new Filial();
        f.setNome(nome);
        f.setCnpj(cnpj);
        return filialRepository.saveAndFlush(f);
    }

    @Test
    void shouldManageDepartamentosScopedByFilialAndBlockDeactivationWithActiveInstruments() throws Exception {
        Filial f1 = saveFilial("Nerópolis", "22222222000101");
        Filial f2 = saveFilial("Goiânia", "33333333000102");
        String adminF1 = TestJwtFactory.localAdmin(f1.getId());
        String globalAdmin = TestJwtFactory.globalAdmin();

        MvcResult created = mockMvc.perform(post("/api/v1/departamentos")
                .header("Authorization", "Bearer " + adminF1)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "filialId", f1.getId().toString(),
                    "nome", "Laboratório",
                    "codigo", "LAB"
                ))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.nome").value("LABORATÓRIO"))
            .andReturn();

        UUID depId = UUID.fromString(objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asText());

        // Duplicado na mesma filial (case-insensitive) -> 409
        mockMvc.perform(post("/api/v1/departamentos")
                .header("Authorization", "Bearer " + adminF1)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "filialId", f1.getId().toString(),
                    "nome", "laboratório"
                ))))
            .andExpect(status().isConflict())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Mesmo nome em outra filial -> 201
        mockMvc.perform(post("/api/v1/departamentos")
                .header("Authorization", "Bearer " + globalAdmin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "filialId", f2.getId().toString(),
                    "nome", "Laboratório"
                ))))
            .andExpect(status().isCreated());

        // Admin local f1 não pode listar f2 -> 403
        mockMvc.perform(get("/api/v1/departamentos")
                .header("Authorization", "Bearer " + adminF1)
                .param("filialId", f2.getId().toString()))
            .andExpect(status().isForbidden());

        // Instrumento ativo bloqueia inativação do departamento -> 409
        Instrumento inst = new Instrumento();
        inst.setFilialId(f1.getId());
        inst.setDepartamentoId(depId);
        inst.setTag("PH-0001");
        inst.setNome("pHmetro Digital");
        inst.setLocalizacao("Bancada 1");
        inst.setUnidadeMedida("pH");
        inst.setClassificacao(ClassificacaoInstrumento.PCC);
        inst.setEquipamentoCritico(true);
        inst.setFrequencia(FrequenciaCalibracao.SEMESTRAL);
        inst.setPeriodicidadeDias(180);
        inst.setAgendamentoAutomatico(true);
        inst = instrumentoRepository.saveAndFlush(inst);

        mockMvc.perform(delete("/api/v1/departamentos/" + depId)
                .header("Authorization", "Bearer " + adminF1))
            .andExpect(status().isConflict());

        inst.setAtivo(false);
        instrumentoRepository.saveAndFlush(inst);

        mockMvc.perform(delete("/api/v1/departamentos/" + depId)
                .header("Authorization", "Bearer " + adminF1))
            .andExpect(status().isNoContent());
    }
}
