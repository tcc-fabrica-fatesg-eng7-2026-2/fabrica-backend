package com.fabrica.scheduling.repository;

import com.fabrica.scheduling.domain.DepartamentoSnapshot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface DepartamentoSnapshotRepository extends JpaRepository<DepartamentoSnapshot, UUID> {
}
