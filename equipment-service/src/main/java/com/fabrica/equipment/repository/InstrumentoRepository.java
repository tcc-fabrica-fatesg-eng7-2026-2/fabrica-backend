package com.fabrica.equipment.repository;

import com.fabrica.equipment.domain.Instrumento;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface InstrumentoRepository extends JpaRepository<Instrumento, UUID>, JpaSpecificationExecutor<Instrumento> {
    Optional<Instrumento> findByFilialIdAndTagIgnoreCase(UUID filialId, String tag);
    boolean existsByFilialIdAndTagIgnoreCase(UUID filialId, String tag);
    boolean existsByFilialIdAndTagIgnoreCaseAndIdNot(UUID filialId, String tag, UUID id);
    long countByFilialIdAndAtivoTrue(UUID filialId);
    long countByDepartamentoIdAndAtivoTrue(UUID departamentoId);
    long countByTerceirizadaPadraoIdAndAtivoTrue(UUID terceirizadaPadraoId);
}
