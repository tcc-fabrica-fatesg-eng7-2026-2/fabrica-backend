package com.fabrica.equipment.controller;

import com.fabrica.equipment.domain.ClassificacaoInstrumento;
import com.fabrica.equipment.domain.Departamento;
import com.fabrica.equipment.domain.Filial;
import com.fabrica.equipment.domain.FrequenciaCalibracao;
import com.fabrica.equipment.domain.Instrumento;
import com.fabrica.equipment.repository.DepartamentoRepository;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class TerceirizadaControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private FilialRepository filialRepository;

    @Autowired
    private DepartamentoRepository departamentoRepository;

    @Autowired
    private InstrumentoRepository instrumentoRepository;

    @Test
    void shouldManageTerceirizadasEnforceUniqueCnpjAndProtectActiveLinks() throws Exception {
        String admin = TestJwtFactory.globalAdmin();

        MvcResult created = mockMvc.perform(post("/api/v1/terceirizadas")
                .header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "nome", "SUPORTY CALIBRAÇÕES",
                    "cnpj", "44.555.666/0001-77",
                    "emailContato", "contato@suporty.com.br",
                    "codigoExterno", "1213"
                ))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.cnpj").value("44555666000177"))
            .andReturn();

        UUID vendorId = UUID.fromString(objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asText());

        // CNPJ duplicado -> 409
        mockMvc.perform(post("/api/v1/terceirizadas")
                .header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "nome", "Outra Empresa",
                    "cnpj", "44555666000177"
                ))))
            .andExpect(status().isConflict());

        // Instrumentador pode listar mas não pode criar
        UUID fakeFilial = UUID.randomUUID();
        mockMvc.perform(get("/api/v1/terceirizadas")
                .header("Authorization", "Bearer " + TestJwtFactory.instrumentador(fakeFilial)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].nome").value("SUPORTY CALIBRAÇÕES"));

        mockMvc.perform(post("/api/v1/terceirizadas")
                .header("Authorization", "Bearer " + TestJwtFactory.instrumentador(fakeFilial))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "nome", "Proibida",
                    "cnpj", "55666777000188"
                ))))
            .andExpect(status().isForbidden());

        // Patch
        mockMvc.perform(patch("/api/v1/terceirizadas/" + vendorId)
                .header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("telefoneContato", "(62) 3333-4444"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.telefoneContato").value("(62) 3333-4444"));

        // Bloqueia inativação se instrumento ativo usa como padrão
        Filial f = new Filial();
        f.setNome("Planta 1");
        f.setCnpj("10101010000110");
        f = filialRepository.saveAndFlush(f);
        Departamento d = new Departamento();
        d.setFilialId(f.getId());
        d.setNome("UTILIDADES");
        d = departamentoRepository.saveAndFlush(d);
        Instrumento i = new Instrumento();
        i.setFilialId(f.getId());
        i.setDepartamentoId(d.getId());
        i.setTerceirizadaPadraoId(vendorId);
        i.setTag("TE-8530");
        i.setNome("Termorresistência PT-100");
        i.setLocalizacao("Linha 4");
        i.setUnidadeMedida("ºC");
        i.setClassificacao(ClassificacaoInstrumento.CONTROLE);
        i.setEquipamentoCritico(true);
        i.setFrequencia(FrequenciaCalibracao.SEMESTRAL);
        i.setPeriodicidadeDias(180);
        i = instrumentoRepository.saveAndFlush(i);

        mockMvc.perform(delete("/api/v1/terceirizadas/" + vendorId)
                .header("Authorization", "Bearer " + admin))
            .andExpect(status().isConflict());

        i.setAtivo(false);
        instrumentoRepository.saveAndFlush(i);

        mockMvc.perform(delete("/api/v1/terceirizadas/" + vendorId)
                .header("Authorization", "Bearer " + admin))
            .andExpect(status().isNoContent());
    }
}
