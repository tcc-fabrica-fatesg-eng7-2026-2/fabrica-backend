package com.fabrica.scheduling.service;

import com.fabrica.scheduling.domain.ParametroSnapshot;
import com.fabrica.scheduling.repository.ParametroSnapshotRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
public class ParametroSnapshotResolver {

    public static final String KEY_DIAS_ANTECEDENCIA = "DIAS_ANTECEDENCIA_AVISO";

    private final ParametroSnapshotRepository repository;
    private final int defaultDiasAntecedencia;

    public ParametroSnapshotResolver(
        ParametroSnapshotRepository repository,
        @Value("${scheduling.monitor.dias-antecedencia:30}") int defaultDiasAntecedencia
    ) {
        this.repository = repository;
        this.defaultDiasAntecedencia = defaultDiasAntecedencia > 0 ? defaultDiasAntecedencia : 30;
    }

    public DiasAntecedenciaWindow loadDiasAntecedenciaWindow() {
        List<ParametroSnapshot> snapshots = repository.findByChave(KEY_DIAS_ANTECEDENCIA);
        int globalDays = defaultDiasAntecedencia;
        Map<UUID, Integer> overrides = new HashMap<>();

        for (ParametroSnapshot snap : snapshots) {
            Integer parsed = parsePositiveInt(snap.getValor());
            if (parsed == null) {
                continue;
            }
            if (ParametroSnapshot.GLOBAL_FILIAL.equalsIgnoreCase(snap.getFilialId()) || "-1".equals(snap.getFilialId())) {
                globalDays = parsed;
            } else {
                try {
                    overrides.put(UUID.fromString(snap.getFilialId()), parsed);
                } catch (IllegalArgumentException ignored) {
                    // ignore non-UUID filial keys
                }
            }
        }
        return new DiasAntecedenciaWindow(globalDays, overrides);
    }

    public int resolveDiasAntecedencia(UUID filialId) {
        return loadDiasAntecedenciaWindow().forFilial(filialId);
    }

    private Integer parsePositiveInt(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            int val = Integer.parseInt(raw.trim());
            return val > 0 ? val : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    public record DiasAntecedenciaWindow(int globalDays, Map<UUID, Integer> filialOverrides) {
        public int forFilial(UUID filialId) {
            if (filialId != null && filialOverrides.containsKey(filialId)) {
                return filialOverrides.get(filialId);
            }
            return globalDays;
        }

        public int maxDays() {
            int max = globalDays;
            for (int v : filialOverrides.values()) {
                if (v > max) {
                    max = v;
                }
            }
            return max;
        }
    }
}
