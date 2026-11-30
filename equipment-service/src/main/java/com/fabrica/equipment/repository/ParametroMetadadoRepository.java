package com.fabrica.equipment.repository;

import com.fabrica.equipment.domain.ParametroMetadado;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ParametroMetadadoRepository extends JpaRepository<ParametroMetadado, String> {
}
