package com.fabrica.equipment.controller;

import com.fabrica.equipment.domain.Departamento;
import com.fabrica.equipment.domain.EmpresaTerceirizada;
import com.fabrica.equipment.domain.Filial;
import com.fabrica.equipment.repository.DepartamentoRepository;
import com.fabrica.equipment.repository.EmpresaTerceirizadaRepository;
import com.fabrica.equipment.repository.FilialRepository;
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

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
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
class InstrumentoControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private FilialRepository filialRepository;

    @Autowired
    private DepartamentoRepository departamentoRepository;

    @Autowired
    private EmpresaTerceirizadaRepository terceirizadaRepository;

    private Filial createFilial(String nome, String cnpj) {
        Filial f = new Filial();
        f.setNome(nome);
        f.setCnpj(cnpj);
        return filialRepository.saveAndFlush(f);
    }

    private Departamento createDepto(UUID filialId, String nome) {
        Departamento d = new Departamento();
        d.setFilialId(filialId);
        d.setNome(nome);
        return departamentoRepository.saveAndFlush(d);
    }

    private EmpresaTerceirizada createVendor(String nome, String cnpj) {
        EmpresaTerceirizada v = new EmpresaTerceirizada();
        v.setNome(nome);
        v.setCnpj(cnpj);
        return terceirizadaRepository.saveAndFlush(v);
    }

    @Test
    void shouldCreateFilterUpdateDeactivateAndValidateInstrumentosFromSpreadsheetDomain() throws Exception {
        Filial f1 = createFilial("Nerópolis", "71111111000101");
        Filial f2 = createFilial("Anápolis", "72222222000102");
        Departamento labF1 = createDepto(f1.getId(), "LABORATÓRIO");
        Departamento labF2 = createDepto(f2.getId(), "LABORATÓRIO");
        EmpresaTerceirizada suporty = createVendor("SUPORTY", "73333333000103");

        String instTokenF1 = TestJwtFactory.instrumentador(f1.getId());
        String adminGlobal = TestJwtFactory.globalAdmin();

        Map<String, Object> body = new HashMap<>();
        body.put("filialId", f1.getId().toString());
        body.put("departamentoId", labF1.getId().toString());
        body.put("terceirizadaPadraoId", suporty.getId().toString());
        body.put("tag", "GAB-0016");
        body.put("corEtiqueta", "VERMELHA");
        body.put("nome", "CALIBRE DE FURO");
        body.put("localizacao", "RECEBIMENTO MATERIAIS");
        body.put("equipamentoAssociado", "CALIBRE DE FURO");
        body.put("rangeInicial", 0.45);
        body.put("rangeFinal", 1.50);
        body.put("faixaUsoInicial", 0.45);
        body.put("faixaUsoFinal", 1.50);
        body.put("unidadeMedida", "mm");
        body.put("classificacao", "PCC");
        body.put("equipamentoCritico", true);
        body.put("frequencia", "SEMESTRAL");
        body.put("numeroSap", "11599516");
        body.put("numeroPlano", "IRI-GAB0016");
        body.put("agendamentoAutomatico", false);

        // Instrumentador PODE cadastrar na própria filial; periodicidadeDias derivada = 180
        MvcResult created = mockMvc.perform(post("/api/v1/instrumentos")
                .header("Authorization", "Bearer " + instTokenF1)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.tag").value("GAB-0016"))
            .andExpect(jsonPath("$.periodicidadeDias").value(180))
            .andExpect(jsonPath("$.departamentoNome").value("LABORATÓRIO"))
            .andExpect(jsonPath("$.terceirizadaPadraoNome").value("SUPORTY"))
            .andReturn();

        UUID instId = UUID.fromString(objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asText());

        // TAG duplicada na mesma filial -> 409
        mockMvc.perform(post("/api/v1/instrumentos")
                .header("Authorization", "Bearer " + instTokenF1)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
            .andExpect(status().isConflict())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Mesma TAG em outra filial -> 201 (com ANUAL derivando 365)
        Map<String, Object> bodyF2 = new HashMap<>(body);
        bodyF2.put("filialId", f2.getId().toString());
        bodyF2.put("departamentoId", labF2.getId().toString());
        bodyF2.put("frequencia", "ANUAL");
        mockMvc.perform(post("/api/v1/instrumentos")
                .header("Authorization", "Bearer " + adminGlobal)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(bodyF2)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.periodicidadeDias").value(365));

        // Range invertido -> 422
        Map<String, Object> badRange = new HashMap<>(body);
        badRange.put("tag", "GAB-9999");
        badRange.put("rangeInicial", 100.0);
        badRange.put("rangeFinal", 10.0);
        mockMvc.perform(post("/api/v1/instrumentos")
                .header("Authorization", "Bearer " + instTokenF1)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(badRange)))
            .andExpect(status().isUnprocessableEntity());

        // Departamento de outra filial -> 422
        Map<String, Object> wrongDepto = new HashMap<>(body);
        wrongDepto.put("tag", "GAB-8888");
        wrongDepto.put("departamentoId", labF2.getId().toString());
        mockMvc.perform(post("/api/v1/instrumentos")
                .header("Authorization", "Bearer " + instTokenF1)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(wrongDepto)))
            .andExpect(status().isUnprocessableEntity());

        // Filtros combinados
        mockMvc.perform(get("/api/v1/instrumentos")
                .header("Authorization", "Bearer " + instTokenF1)
                .param("departamentoId", labF1.getId().toString())
                .param("classificacao", "PCC")
                .param("frequencia", "SEMESTRAL")
                .param("q", "11599516"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data", hasSize(1)))
            .andExpect(jsonPath("$.data[0].tag").value("GAB-0016"));

        // Patch pelo instrumentador na própria filial
        mockMvc.perform(patch("/api/v1/instrumentos/" + instId)
                .header("Authorization", "Bearer " + instTokenF1)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "agendamentoAutomatico", true,
                    "frequencia", "PERSONALIZADA",
                    "periodicidadeDias", 90
                ))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.agendamentoAutomatico").value(true))
            .andExpect(jsonPath("$.periodicidadeDias").value(90));

        // Instrumentador NÃO pode inativar -> 403
        mockMvc.perform(delete("/api/v1/instrumentos/" + instId)
                .header("Authorization", "Bearer " + instTokenF1))
            .andExpect(status().isForbidden());

        // Admin inativa logicamente -> 204
        mockMvc.perform(delete("/api/v1/instrumentos/" + instId)
                .header("Authorization", "Bearer " + adminGlobal))
            .andExpect(status().isNoContent());
    }
}
