package com.fabrica.integration.repository;

import com.fabrica.integration.domain.MapeamentoEquipamentoExterno;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface MapeamentoEquipamentoExternoRepository extends JpaRepository<MapeamentoEquipamentoExterno, UUID> {
}
