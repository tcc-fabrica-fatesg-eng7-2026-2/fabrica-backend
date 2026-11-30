package com.fabrica.scheduling.repository;

import com.fabrica.scheduling.domain.AgendamentoCalibracao;
import com.fabrica.scheduling.domain.StatusAgendamento;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;

@Repository
public interface AgendamentoCalibracaoRepository extends JpaRepository<AgendamentoCalibracao, UUID>, JpaSpecificationExecutor<AgendamentoCalibracao> {
    boolean existsByInstrumentoIdAndStatusNotIn(UUID instrumentoId, Collection<StatusAgendamento> terminalStatuses);

    @Query("SELECT DISTINCT a.instrumentoId FROM AgendamentoCalibracao a WHERE a.instrumentoId IN :instrumentoIds AND a.status NOT IN :terminalStatuses")
    Set<UUID> findInstrumentoIdsWithOpenBooking(
        @Param("instrumentoIds") Collection<UUID> instrumentoIds,
        @Param("terminalStatuses") Collection<StatusAgendamento> terminalStatuses
    );
}
