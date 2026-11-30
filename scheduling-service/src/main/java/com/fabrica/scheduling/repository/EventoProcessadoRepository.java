package com.fabrica.scheduling.repository;

import com.fabrica.scheduling.domain.EventoProcessado;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface EventoProcessadoRepository extends JpaRepository<EventoProcessado, UUID> {
}
