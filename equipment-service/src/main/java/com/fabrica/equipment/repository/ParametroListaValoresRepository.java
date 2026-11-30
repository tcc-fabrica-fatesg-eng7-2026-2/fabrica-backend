package com.fabrica.equipment.repository;

import com.fabrica.equipment.domain.ParametroListaValores;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface ParametroListaValoresRepository extends JpaRepository<ParametroListaValores, UUID> {
    List<ParametroListaValores> findByParametro_Chave(String chave);
}
