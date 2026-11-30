package com.fabrica.scheduling.repository;

import com.fabrica.scheduling.domain.AgendamentoCalibracao;
import com.fabrica.scheduling.domain.StatusAgendamento;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.UUID;

@Repository
public interface AgendamentoCalibracaoRepository extends JpaRepository<AgendamentoCalibracao, UUID>, JpaSpecificationExecutor<AgendamentoCalibracao> {
    boolean existsByInstrumentoIdAndStatusNotIn(UUID instrumentoId, Collection<StatusAgendamento> terminalStatuses);
}
