package com.fabrica.equipment.repository;

import com.fabrica.equipment.domain.ParametroValor;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface ParametroValorRepository extends JpaRepository<ParametroValor, UUID> {
    Optional<ParametroValor> findByParametro_ChaveAndFilialId(String chave, String filialId);
}
