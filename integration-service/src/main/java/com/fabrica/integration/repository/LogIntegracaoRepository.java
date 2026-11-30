package com.fabrica.integration.repository;

import com.fabrica.integration.domain.LogIntegracao;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.UUID;

public interface LogIntegracaoRepository
    extends JpaRepository<LogIntegracao, UUID>, JpaSpecificationExecutor<LogIntegracao> {
}
