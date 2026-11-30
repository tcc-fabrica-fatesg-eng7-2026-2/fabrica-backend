package com.fabrica.notification.repository;

import com.fabrica.notification.domain.DestinatarioSnapshot;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface DestinatarioSnapshotRepository extends JpaRepository<DestinatarioSnapshot, UUID> {
    List<DestinatarioSnapshot> findByAtivoTrueAndFilialIdIn(List<String> filialIds);
}
