package com.fabrica.notification.repository;

import com.fabrica.notification.domain.CanalNotificacao;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;
import java.util.UUID;

public interface CanalNotificacaoRepository extends JpaRepository<CanalNotificacao, UUID>, JpaSpecificationExecutor<CanalNotificacao> {
    List<CanalNotificacao> findByFilialIdAndAtivoTrue(UUID filialId);
}
