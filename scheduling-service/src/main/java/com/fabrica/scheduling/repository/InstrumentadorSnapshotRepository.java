package com.fabrica.scheduling.repository;

import com.fabrica.scheduling.domain.InstrumentadorSnapshot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface InstrumentadorSnapshotRepository extends JpaRepository<InstrumentadorSnapshot, UUID> {
}
