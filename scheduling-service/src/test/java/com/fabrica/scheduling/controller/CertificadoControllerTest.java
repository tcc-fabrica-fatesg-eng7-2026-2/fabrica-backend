package com.fabrica.scheduling.controller;

import com.fabrica.scheduling.domain.AgendamentoCalibracao;
import com.fabrica.scheduling.domain.CertificadoCalibracao;
import com.fabrica.scheduling.domain.InstrumentadorSnapshot;
import com.fabrica.scheduling.domain.InstrumentoSnapshot;
import com.fabrica.scheduling.domain.StatusAgendamento;
import com.fabrica.scheduling.domain.StatusValidacaoCertificado;
import com.fabrica.scheduling.domain.TipoOrigemAgendamento;
import com.fabrica.scheduling.repository.AgendamentoCalibracaoRepository;
import com.fabrica.scheduling.repository.CertificadoCalibracaoRepository;
import com.fabrica.scheduling.repository.InstrumentadorSnapshotRepository;
import com.fabrica.scheduling.repository.InstrumentoSnapshotRepository;
import com.fabrica.scheduling.support.TestJwtFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CertificadoControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private InstrumentoSnapshotRepository instrumentoRepository;

    @Autowired
    private InstrumentadorSnapshotRepository instrumentadorRepository;

    @Autowired
    private AgendamentoCalibracaoRepository agendamentoRepository;

    @Autowired
    private CertificadoCalibracaoRepository certificadoRepository;

    @Test
    void shouldValidateCertificateImmutablyConcludeAgendamentoAndEnforceTenantIsolation() throws Exception {
        UUID filial1 = UUID.randomUUID();
        UUID filial2 = UUID.randomUUID();
        UUID validadorId = UUID.randomUUID();

        InstrumentadorSnapshot validador = new InstrumentadorSnapshot();
        validador.setId(validadorId);
        validador.setNome("Bruno Faria");
        validador.setLogin("bruno.faria");
        validador.setRole("INSTRUMENTADOR");
        validador.setFilialId(filial1.toString());
        validador.setAtivo(true);
        instrumentadorRepository.saveAndFlush(validador);

        InstrumentoSnapshot inst = new InstrumentoSnapshot();
        inst.setId(UUID.randomUUID());
        inst.setFilialId(filial1);
        inst.setDepartamentoId(UUID.randomUUID());
        inst.setTag("GAB-0016");
        inst.setNome("CALIBRE DE FURO");
        inst.setUnidadeMedida("mm");
        inst.setPeriodicidadeDias(180);
        inst.setAtivo(true);
        inst = instrumentoRepository.saveAndFlush(inst);

        AgendamentoCalibracao ag = new AgendamentoCalibracao();
        ag.setFilialId(filial1);
        ag.setInstrumentoId(inst.getId());
        ag.setTipoOrigem(TipoOrigemAgendamento.AUTOMATICO);
        ag.setStatus(StatusAgendamento.AGUARDANDO_VALIDACAO);
        ag.setDataPrevista(LocalDate.now());
        ag = agendamentoRepository.saveAndFlush(ag);

        CertificadoCalibracao cert = new CertificadoCalibracao();
        cert.setFilialId(filial1);
        cert.setAgendamentoId(ag.getId());
        cert.setInstrumentoId(inst.getId());
        cert.setNumeroCertificado("2026-03883");
        cert.setNumeroCertificadoAnterior("2025-10152");
        cert.setDataCalibracao(LocalDate.now());
        cert.setStatusValidacao(StatusValidacaoCertificado.AGUARDANDO_VALIDACAO);
        cert = certificadoRepository.saveAndFlush(cert);

        String tokenF1 = TestJwtFactory.instrumentador(validadorId, filial1);
        String tokenF2 = TestJwtFactory.localAdmin(filial2);

        // Outro tenant -> 403
        mockMvc.perform(get("/api/v1/certificados/" + cert.getId())
                .header("Authorization", "Bearer " + tokenF2))
            .andExpect(status().isForbidden());

        // Validar certificado -> APROVADO + agendamento CONCLUIDO
        mockMvc.perform(post("/api/v1/certificados/" + cert.getId() + "/validar")
                .header("Authorization", "Bearer " + tokenF1)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "statusValidacao", "APROVADO",
                    "erroMaximoEncontrado", 0.012,
                    "pontoMaiorErro", "1.50mm",
                    "erro", 0.012,
                    "erroMaximoAceitavel", 0.05,
                    "unidadeMedida", "mm",
                    "requerCorrecao", false,
                    "observacao", "Conforme tolerância FSQ"
                ))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.statusValidacao").value("APROVADO"))
            .andExpect(jsonPath("$.validadoPorNome").value("Bruno Faria"))
            .andExpect(jsonPath("$.numeroCertificadoAnterior").value("2025-10152"));

        AgendamentoCalibracao updatedAg = agendamentoRepository.findById(ag.getId()).orElseThrow();
        assertEquals(StatusAgendamento.CONCLUIDO, updatedAg.getStatus());

        // Revalidação bloqueada (imutabilidade) -> 409 RFC 7807
        mockMvc.perform(post("/api/v1/certificados/" + cert.getId() + "/validar")
                .header("Authorization", "Bearer " + tokenF1)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("statusValidacao", "REPROVADO"))))
            .andExpect(status().isConflict())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Consulta histórica filtrada
        mockMvc.perform(get("/api/v1/certificados")
                .header("Authorization", "Bearer " + tokenF1)
                .param("instrumentoId", inst.getId().toString())
                .param("q", "2026-03883"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data", hasSize(1)))
            .andExpect(jsonPath("$.data[0].statusValidacao").value("APROVADO"));
    }
}
