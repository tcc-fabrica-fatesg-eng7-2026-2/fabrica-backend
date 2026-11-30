package com.fabrica.scheduling.hardening;

import com.fabrica.scheduling.domain.InstrumentoSnapshot;
import com.fabrica.scheduling.domain.SituacaoPrazo;
import com.fabrica.scheduling.domain.TerceirizadaSnapshot;
import com.fabrica.scheduling.dto.PainelVencimentoItemResponse;
import com.fabrica.scheduling.repository.InstrumentoSnapshotRepository;
import com.fabrica.scheduling.repository.TerceirizadaSnapshotRepository;
import com.fabrica.scheduling.security.AuthenticatedActor;
import com.fabrica.scheduling.service.PainelVencimentoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
class HardeningPersistenceAndQueryTest {

    @Autowired
    private PainelVencimentoService painelService;

    @Autowired
    private InstrumentoSnapshotRepository instrumentoRepository;

    @Autowired
    private TerceirizadaSnapshotRepository terceirizadaRepository;

    @BeforeEach
    void setUp() {
        instrumentoRepository.deleteAll();
        terceirizadaRepository.deleteAll();
    }

    @Test
    void painelVencimentosFiltersAllFourSituacaoPrazoValuesWithSqlPagination() {
        UUID filial = UUID.randomUUID();
        UUID depto = UUID.randomUUID();
        TerceirizadaSnapshot vendor = new TerceirizadaSnapshot();
        vendor.setId(UUID.randomUUID());
        vendor.setNome("SUPORTY");
        vendor.setAtivo(true);
        vendor.setUpdatedAt(Instant.now());
        terceirizadaRepository.saveAndFlush(vendor);

        saveSnap(filial, depto, vendor.getId(), "SQL-01", LocalDate.now().plusDays(90));
        saveSnap(filial, depto, vendor.getId(), "SQL-02", LocalDate.now().plusDays(10));
        saveSnap(filial, depto, vendor.getId(), "SQL-03", LocalDate.now().minusDays(2));
        saveSnap(filial, depto, vendor.getId(), "SQL-04", null);

        AuthenticatedActor admin = new AuthenticatedActor(UUID.randomUUID().toString(), "admin", "ADMINISTRADOR", "-1");

        var noPrazo = painelService.list(filial, null, SituacaoPrazo.NO_PRAZO, null, null, 0, 10, admin);
        var calibrar = painelService.list(filial, null, SituacaoPrazo.CALIBRAR, null, null, 0, 10, admin);
        var atrasado = painelService.list(filial, null, SituacaoPrazo.ATRASADO, null, null, 0, 10, admin);
        var semCron = painelService.list(filial, null, SituacaoPrazo.SEM_CRONOGRAMA, null, null, 0, 10, admin);

        assertThat(noPrazo.data()).extracting(PainelVencimentoItemResponse::tag).containsExactly("SQL-01");
        assertThat(calibrar.data()).extracting(PainelVencimentoItemResponse::tag).containsExactly("SQL-02");
        assertThat(atrasado.data()).extracting(PainelVencimentoItemResponse::tag).containsExactly("SQL-03");
        assertThat(semCron.data()).extracting(PainelVencimentoItemResponse::tag).containsExactly("SQL-04");
        assertThat(noPrazo.data().get(0).terceirizadaPadraoNome()).isEqualTo("SUPORTY");
    }

    @Test
    void allFourServicesProvideFlywayV1InitSqlWithOutboxShedlockAndPartialUniqueIndex() throws Exception {
        Path root = Path.of("..").toAbsolutePath().normalize();
        for (String svc : List.of("iam-service", "equipment-service", "scheduling-service", "integration-service")) {
            Path mig = root.resolve(svc).resolve("src/main/resources/db/migration/V1__init.sql");
            assertThat(mig).as("Flyway V1__init.sql ausente em " + svc).exists();
            assertThat(Files.readString(mig)).containsIgnoringCase("CREATE TABLE");
        }

        String schedSql = Files.readString(root.resolve("scheduling-service/src/main/resources/db/migration/V1__init.sql"));
        assertThat(schedSql)
            .contains("uq_agendamento_aberto_instrumento")
            .contains("outbox_events")
            .contains("shedlock");

        String integSql = Files.readString(root.resolve("integration-service/src/main/resources/db/migration/V1__init.sql"));
        assertThat(integSql)
            .contains("outbox_events")
            .contains("shedlock");
    }

    private void saveSnap(UUID filial, UUID depto, UUID vendor, String tag, LocalDate proxima) {
        InstrumentoSnapshot s = new InstrumentoSnapshot();
        s.setId(UUID.randomUUID());
        s.setFilialId(filial);
        s.setDepartamentoId(depto);
        s.setDepartamentoNome("UTILIDADES");
        s.setTerceirizadaPadraoId(vendor);
        s.setTag(tag);
        s.setNome("Inst " + tag);
        s.setPeriodicidadeDias(180);
        s.setAgendamentoAutomatico(true);
        s.setAtivo(true);
        s.setDataProximaCalibracao(proxima);
        s.setUpdatedAt(Instant.now());
        instrumentoRepository.saveAndFlush(s);
    }
}
