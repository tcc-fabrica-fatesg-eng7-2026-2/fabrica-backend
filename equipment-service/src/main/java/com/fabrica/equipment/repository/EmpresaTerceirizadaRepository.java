package com.fabrica.equipment.repository;

import com.fabrica.equipment.domain.EmpresaTerceirizada;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface EmpresaTerceirizadaRepository extends JpaRepository<EmpresaTerceirizada, UUID>, JpaSpecificationExecutor<EmpresaTerceirizada> {
    Optional<EmpresaTerceirizada> findByNomeIgnoreCase(String nome);
    boolean existsByCnpj(String cnpj);
    boolean existsByCnpjAndIdNot(String cnpj, UUID id);
}
