package com.fabrica.equipment.repository;

import com.fabrica.equipment.domain.Departamento;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface DepartamentoRepository extends JpaRepository<Departamento, UUID>, JpaSpecificationExecutor<Departamento> {
    Optional<Departamento> findByFilialIdAndNomeIgnoreCase(UUID filialId, String nome);
    boolean existsByFilialIdAndNomeIgnoreCase(UUID filialId, String nome);
    boolean existsByFilialIdAndNomeIgnoreCaseAndIdNot(UUID filialId, String nome, UUID id);
    long countByFilialIdAndAtivoTrue(UUID filialId);
}
