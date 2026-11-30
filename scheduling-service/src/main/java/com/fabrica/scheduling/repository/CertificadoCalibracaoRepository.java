package com.fabrica.scheduling.repository;

import com.fabrica.scheduling.domain.CertificadoCalibracao;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface CertificadoCalibracaoRepository extends JpaRepository<CertificadoCalibracao, UUID>, JpaSpecificationExecutor<CertificadoCalibracao> {
    boolean existsByAgendamentoId(UUID agendamentoId);
    Optional<CertificadoCalibracao> findFirstByInstrumentoIdOrderByCreatedAtDesc(UUID instrumentoId);
}
