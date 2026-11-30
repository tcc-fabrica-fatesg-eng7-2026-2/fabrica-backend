package com.fabrica.equipment.repository;

import com.fabrica.equipment.domain.ClassificacaoInstrumento;
import com.fabrica.equipment.domain.Departamento;
import com.fabrica.equipment.domain.Filial;
import com.fabrica.equipment.domain.FrequenciaCalibracao;
import com.fabrica.equipment.domain.Instrumento;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class EquipmentRepositoryTest {

    @Autowired
    private FilialRepository filialRepository;

    @Autowired
    private DepartamentoRepository departamentoRepository;

    @Autowired
    private InstrumentoRepository instrumentoRepository;

    @Test
    void shouldNormalizeCnpjDepartmentNameAndInstrumentTag() {
        Filial f = new Filial();
        f.setNome("Fábrica Nerópolis");
        f.setCnpj("12.345.678/0001-99");
        f = filialRepository.saveAndFlush(f);
        assertEquals("12345678000199", f.getCnpj());
        assertTrue(filialRepository.existsByCnpj("12345678000199"));

        Departamento d = new Departamento();
        d.setFilialId(f.getId());
        d.setNome("Laboratório");
        d = departamentoRepository.saveAndFlush(d);
        assertEquals("LABORATÓRIO", d.getNome());
        assertTrue(departamentoRepository.existsByFilialIdAndNomeIgnoreCase(f.getId(), "laboratório"));

        Instrumento i = new Instrumento();
        i.setFilialId(f.getId());
        i.setDepartamentoId(d.getId());
        i.setTag("gab-0016");
        i.setNome("Calibre de Furo");
        i.setLocalizacao("Recebimento Materiais");
        i.setUnidadeMedida("mm");
        i.setClassificacao(ClassificacaoInstrumento.PCC);
        i.setEquipamentoCritico(true);
        i.setFrequencia(FrequenciaCalibracao.SEMESTRAL);
        i.setPeriodicidadeDias(180);
        i.setAgendamentoAutomatico(false);
        i = instrumentoRepository.saveAndFlush(i);

        assertEquals("GAB-0016", i.getTag());
        assertTrue(instrumentoRepository.existsByFilialIdAndTagIgnoreCase(f.getId(), "gab-0016"));
    }
}
