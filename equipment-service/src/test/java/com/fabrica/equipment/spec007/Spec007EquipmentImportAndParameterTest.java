package com.fabrica.equipment.spec007;

import com.fabrica.equipment.domain.Filial;
import com.fabrica.equipment.repository.DepartamentoRepository;
import com.fabrica.equipment.repository.EmpresaTerceirizadaRepository;
import com.fabrica.equipment.repository.FilialRepository;
import com.fabrica.equipment.repository.InstrumentoRepository;
import com.fabrica.equipment.support.TestJwtFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class Spec007EquipmentImportAndParameterTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private FilialRepository filialRepository;
    @Autowired private DepartamentoRepository departamentoRepository;
    @Autowired private EmpresaTerceirizadaRepository terceirizadaRepository;
    @Autowired private InstrumentoRepository instrumentoRepository;

    @Test
    void rejectsNonPositiveDiasAntecedenciaAvisoAndAcceptsValidOverride() throws Exception {
        Filial f = new Filial();
        f.setNome("Planta Import");
        f.setCnpj("11111111000191");
        f.setAtivo(true);
        f = filialRepository.saveAndFlush(f);

        String admin = TestJwtFactory.globalAdmin();

        mockMvc.perform(put("/api/v1/parametros/DIAS_ANTECEDENCIA_AVISO")
                .header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("filialId", f.getId().toString(), "valor", "0"))))
            .andExpect(status().isUnprocessableEntity());

        mockMvc.perform(put("/api/v1/parametros/DIAS_ANTECEDENCIA_AVISO")
                .header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("filialId", f.getId().toString(), "valor", "45"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.valor").value("45"));
    }

    @Test
    void importsXlsxAndCsvIdempotentlyCreatingDepartmentsVendorsAndReportingRowErrors() throws Exception {
        Filial f = new Filial();
        f.setNome("Planta Matriz");
        f.setCnpj("22222222000192");
        f.setAtivo(true);
        f = filialRepository.saveAndFlush(f);

        // 1) INSTRUMENTADOR deve receber 403
        MockMultipartFile csvFile = new MockMultipartFile(
            "file", "instrumentos.csv", "text/csv",
            ("TAG;INSTRUMENTO;AREA;LOCALIZACAO;UNIDADE;CLASSIFICACAO;EMPRESA TERCEIRIZADA;DATA CALIBRACAO;VENCIMENTO;N CERTIFICADO\n"
                + "CSV-001;MANOMETRO LINHA 1;UTILIDADES;CALDEIRA;bar;PCC;SUPORTY;2026-06-01;2026-12-01;2026-1001\n"
                + ";SEM TAG INVALIDO;UTILIDADES;CALDEIRA;bar;CONTROLE;SUPORTY;;;\n"
                + "CSV-BAD-DATE;TERMOMETRO;LABORATORIO;LAB;C;PPRO;TOLEDO;data-invalida;;\n")
                .getBytes(StandardCharsets.UTF_8)
        );

        mockMvc.perform(multipart("/api/v1/instrumentos/importacao")
                .file(csvFile)
                .param("filialId", f.getId().toString())
                .header("Authorization", "Bearer " + TestJwtFactory.instrumentador(f.getId())))
            .andExpect(status().isForbidden());

        // 2) Importação CSV por ADMINISTRADOR: 1 criado, 2 erros reportados
        mockMvc.perform(multipart("/api/v1/instrumentos/importacao")
                .file(csvFile)
                .param("filialId", f.getId().toString())
                .header("Authorization", "Bearer " + TestJwtFactory.globalAdmin()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalLidas").value(3))
            .andExpect(jsonPath("$.criados").value(1))
            .andExpect(jsonPath("$.atualizados").value(0))
            .andExpect(jsonPath("$.ignorados").value(2))
            .andExpect(jsonPath("$.erros.length()").value(2));

        assertThat(departamentoRepository.findByFilialIdAndNomeIgnoreCase(f.getId(), "UTILIDADES")).isPresent();
        assertThat(terceirizadaRepository.findByNomeIgnoreCase("SUPORTY")).isPresent();
        assertThat(instrumentoRepository.findByFilialIdAndTagIgnoreCase(f.getId(), "CSV-001")).isPresent();

        // 3) Importação XLSX (layout AN-NR-MAN-1001 com aba SEMESTRAL) + reimportação idempotente
        byte[] xlsxBytes = buildSampleAnNrManXlsx();
        MockMultipartFile xlsxFile = new MockMultipartFile(
            "file", "AN-NR-MAN-1001.xlsx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            xlsxBytes
        );

        mockMvc.perform(multipart("/api/v1/instrumentos/importacao")
                .file(xlsxFile)
                .param("filialId", f.getId().toString())
                .header("Authorization", "Bearer " + TestJwtFactory.globalAdmin()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.criados").value(2))
            .andExpect(jsonPath("$.atualizados").value(0))
            .andExpect(jsonPath("$.erros.length()").value(0));

        // Reimportação do mesmo XLSX -> atualizados=2, criados=0
        mockMvc.perform(multipart("/api/v1/instrumentos/importacao")
                .file(xlsxFile)
                .param("filialId", f.getId().toString())
                .header("Authorization", "Bearer " + TestJwtFactory.globalAdmin()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.criados").value(0))
            .andExpect(jsonPath("$.atualizados").value(2));
    }

    private byte[] buildSampleAnNrManXlsx() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sem = wb.createSheet("SEMESTRAL");
            Row header = sem.createRow(0);
            String[] cols = {"TAG", "INSTRUMENTO", "AREA", "LOCALIZACAO", "UNIDADE", "CLASSIFICACAO", "EMPRESA TERCEIRIZADA", "DATA CALIBRACAO", "VENCIMENTO", "N CERTIFICADO"};
            for (int i = 0; i < cols.length; i++) {
                header.createCell(i).setCellValue(cols[i]);
            }
            Row r1 = sem.createRow(1);
            String[] v1 = {"VISC-100", "VISCOSIMETRO", "LABORATORIO", "LAB QA", "s", "PCC", "SUPORTY", "01/06/2026", "01/12/2026", "2026-5001"};
            for (int i = 0; i < v1.length; i++) r1.createCell(i).setCellValue(v1[i]);

            Row r2 = sem.createRow(2);
            String[] v2 = {"BAL-200", "BALANCA ANALITICA", "MOAGEM", "LINHA 2", "g", "NORMA", "TOLEDO", "15/06/2026", "15/12/2026", "2026-5002"};
            for (int i = 0; i < v2.length; i++) r2.createCell(i).setCellValue(v2[i]);

            wb.write(out);
            return out.toByteArray();
        }
    }
}
