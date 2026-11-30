package com.fabrica.integration.repository;

import com.fabrica.integration.domain.IntegracaoCalibracao;
import com.fabrica.integration.domain.StatusIntegracao;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface IntegracaoCalibracaoRepository
    extends JpaRepository<IntegracaoCalibracao, UUID>, JpaSpecificationExecutor<IntegracaoCalibracao> {

    Optional<IntegracaoCalibracao> findByAgendamentoId(UUID agendamentoId);

    List<IntegracaoCalibracao> findByStatusOrderByCreatedAtAsc(StatusIntegracao status);
}
