package com.fabrica.scheduling.repository;

import com.fabrica.scheduling.domain.TerceirizadaSnapshot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface TerceirizadaSnapshotRepository extends JpaRepository<TerceirizadaSnapshot, UUID> {
}
