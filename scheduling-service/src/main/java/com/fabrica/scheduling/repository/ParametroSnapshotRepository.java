package com.fabrica.scheduling.repository;

import com.fabrica.scheduling.domain.ParametroSnapshot;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ParametroSnapshotRepository extends JpaRepository<ParametroSnapshot, String> {
    List<ParametroSnapshot> findByChave(String chave);
}
