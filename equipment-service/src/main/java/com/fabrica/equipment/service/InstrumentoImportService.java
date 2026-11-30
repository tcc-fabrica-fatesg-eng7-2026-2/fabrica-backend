package com.fabrica.equipment.service;

import com.fabrica.equipment.domain.ClassificacaoInstrumento;
import com.fabrica.equipment.domain.Departamento;
import com.fabrica.equipment.domain.EmpresaTerceirizada;
import com.fabrica.equipment.domain.Filial;
import com.fabrica.equipment.domain.FrequenciaCalibracao;
import com.fabrica.equipment.domain.Instrumento;
import com.fabrica.equipment.dto.InstrumentoImportResponse;
import com.fabrica.equipment.exception.AccessScopeDeniedException;
import com.fabrica.equipment.exception.BusinessRuleViolationException;
import com.fabrica.equipment.messaging.EquipmentDomainEvent;
import com.fabrica.equipment.messaging.EquipmentEventMessage;
import com.fabrica.equipment.messaging.EquipmentEventType;
import com.fabrica.equipment.messaging.EquipmentTopic;
import com.fabrica.equipment.repository.DepartamentoRepository;
import com.fabrica.equipment.repository.EmpresaTerceirizadaRepository;
import com.fabrica.equipment.repository.FilialRepository;
import com.fabrica.equipment.repository.InstrumentoRepository;
import com.fabrica.equipment.security.AuthenticatedActor;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class InstrumentoImportService {

    private static final DateTimeFormatter BR_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final InstrumentoRepository instrumentoRepository;
    private final FilialRepository filialRepository;
    private final DepartamentoRepository departamentoRepository;
    private final EmpresaTerceirizadaRepository terceirizadaRepository;
    private final ApplicationEventPublisher eventPublisher;

    public InstrumentoImportService(
        InstrumentoRepository instrumentoRepository,
        FilialRepository filialRepository,
        DepartamentoRepository departamentoRepository,
        EmpresaTerceirizadaRepository terceirizadaRepository,
        ApplicationEventPublisher eventPublisher
    ) {
        this.instrumentoRepository = instrumentoRepository;
        this.filialRepository = filialRepository;
        this.departamentoRepository = departamentoRepository;
        this.terceirizadaRepository = terceirizadaRepository;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public InstrumentoImportResponse importFile(MultipartFile file, UUID requestedFilialId, AuthenticatedActor actor) {
        if (!actor.isAdmin()) {
            throw new AccessScopeDeniedException("Apenas administradores podem importar planilhas de instrumentos.");
        }
        if (file == null || file.isEmpty()) {
            throw new BusinessRuleViolationException("file", "Arquivo de importação obrigatório (.xlsx ou .csv).");
        }
        UUID targetFilialId = resolveTargetFilial(requestedFilialId, actor);
        Filial filial = filialRepository.findById(targetFilialId)
            .orElseThrow(() -> new BusinessRuleViolationException("filialId", "Filial informada não existe."));
        if (!filial.isAtivo()) {
            throw new BusinessRuleViolationException("filialId", "Filial informada está inativa.");
        }

        String filename = file.getOriginalFilename() != null ? file.getOriginalFilename().toLowerCase(Locale.ROOT) : "";
        ImportStats stats = new ImportStats();

        try {
            if (filename.endsWith(".xlsx")) {
                processXlsx(file, targetFilialId, stats);
            } else if (filename.endsWith(".csv") || filename.endsWith(".txt")) {
                processCsv(file, targetFilialId, stats);
            } else {
                throw new BusinessRuleViolationException("file", "Formato não suportado. Envie um arquivo .xlsx ou .csv.");
            }
        } catch (BusinessRuleViolationException | AccessScopeDeniedException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessRuleViolationException("file", "Falha ao ler o arquivo de importação: " + ex.getMessage());
        }

        return new InstrumentoImportResponse(
            stats.totalLidas, stats.criados, stats.atualizados, stats.ignorados, stats.erros
        );
    }

    private void processXlsx(MultipartFile file, UUID filialId, ImportStats stats) throws Exception {
        DataFormatter formatter = new DataFormatter();
        try (Workbook wb = new XSSFWorkbook(file.getInputStream())) {
            List<Sheet> sheets = new ArrayList<>();
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                Sheet s = wb.getSheetAt(i);
                String upper = s.getSheetName().trim().toUpperCase(Locale.ROOT);
                if (upper.contains("SEMESTRAL") || upper.contains("ANUAL")) {
                    sheets.add(s);
                }
            }
            if (sheets.isEmpty() && wb.getNumberOfSheets() > 0) {
                sheets.add(wb.getSheetAt(0));
            }

            for (Sheet sheet : sheets) {
                FrequenciaCalibracao defaultFreq = sheet.getSheetName().toUpperCase(Locale.ROOT).contains("SEMESTRAL")
                    ? FrequenciaCalibracao.SEMESTRAL : FrequenciaCalibracao.ANUAL;
                int headerRowIdx = findHeaderRowIndex(sheet, formatter);
                if (headerRowIdx < 0) {
                    continue;
                }
                Map<String, Integer> cols = mapHeaders(sheet.getRow(headerRowIdx), formatter);
                for (int r = headerRowIdx + 1; r <= sheet.getLastRowNum(); r++) {
                    Row row = sheet.getRow(r);
                    if (row == null) continue;
                    Map<String, String> values = extractRowValues(row, cols, formatter);
                    if (values.values().stream().allMatch(v -> v == null || v.isBlank())) {
                        continue;
                    }
                    importRow(sheet.getSheetName(), r + 1, values, filialId, defaultFreq, stats);
                }
            }
        }
    }

    private void processCsv(MultipartFile file, UUID filialId, ImportStats stats) throws Exception {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8))) {
            String headerLine = reader.readLine();
            if (headerLine == null || headerLine.isBlank()) {
                return;
            }
            if (headerLine.startsWith("\uFEFF")) {
                headerLine = headerLine.substring(1);
            }
            String delimiter = headerLine.contains(";") ? ";" : ",";
            String[] rawHeaders = headerLine.split(delimiter, -1);
            Map<String, Integer> cols = new HashMap<>();
            for (int i = 0; i < rawHeaders.length; i++) {
                cols.put(normalizeKey(rawHeaders[i]), i);
            }

            String line;
            int rowNum = 1;
            while ((line = reader.readLine()) != null) {
                rowNum++;
                if (line.isBlank()) continue;
                String[] parts = line.split(delimiter, -1);
                Map<String, String> values = new HashMap<>();
                for (Map.Entry<String, Integer> entry : cols.entrySet()) {
                    String val = entry.getValue() < parts.length ? parts[entry.getValue()].trim() : "";
                    values.put(entry.getKey(), val);
                }
                importRow("CSV", rowNum, values, filialId, FrequenciaCalibracao.ANUAL, stats);
            }
        }
    }

    private void importRow(
        String sheetName,
        int rowNumber,
        Map<String, String> row,
        UUID filialId,
        FrequenciaCalibracao defaultFreq,
        ImportStats stats
    ) {
        stats.totalLidas++;
        String rawTag = firstNonBlank(row, "tag", "etiqueta", "codigo");
        if (rawTag == null) {
            stats.ignorados++;
            stats.erros.add(new InstrumentoImportResponse.ImportRowError(sheetName, rowNumber, null, "TAG obrigatória ausente."));
            return;
        }
        String normalizedTag = rawTag.trim().toUpperCase(Locale.ROOT);
        String nome = firstNonBlank(row, "instrumento", "nome", "descricao");
        if (nome == null) {
            nome = "Instrumento " + normalizedTag;
        }

        String areaNome = firstNonBlank(row, "area", "setor", "departamento", "area/setor");
        if (areaNome == null) {
            areaNome = "GERAL";
        }
        String localizacao = firstNonBlank(row, "localizacao", "local");
        if (localizacao == null) {
            localizacao = areaNome;
        }
        String unidade = firstNonBlank(row, "unidade", "unidade de medida", "unidademedida");
        if (unidade == null) {
            unidade = "un";
        }

        LocalDate dataUltima;
        LocalDate dataProxima;
        try {
            dataUltima = parseDate(firstNonBlank(row, "data calibracao", "data ultima calibracao", "ultima calibracao", "dataultimacalibracao"));
            dataProxima = parseDate(firstNonBlank(row, "vencimento", "data proxima calibracao", "proxima calibracao", "dataproximacalibracao"));
        } catch (IllegalArgumentException ex) {
            stats.ignorados++;
            stats.erros.add(new InstrumentoImportResponse.ImportRowError(sheetName, rowNumber, normalizedTag, ex.getMessage()));
            return;
        }

        FrequenciaCalibracao freq = parseFrequencia(firstNonBlank(row, "frequencia", "periodicidade"), defaultFreq);
        int periodicidadeDias = freq.getDefaultDays() != null ? freq.getDefaultDays() : 365;
        String perStr = firstNonBlank(row, "periodicidadedias", "periodicidade dias");
        if (perStr != null) {
            try {
                int p = Integer.parseInt(perStr.replaceAll("\\D", ""));
                if (p > 0) periodicidadeDias = p;
            } catch (NumberFormatException ignored) {
                // keep default
            }
        }

        Departamento depto = findOrCreateDepartamento(filialId, areaNome);
        String vendorName = firstNonBlank(row, "empresa terceirizada", "terceirizada", "laboratorio");
        EmpresaTerceirizada vendor = vendorName != null ? findOrCreateVendor(vendorName) : null;

        Optional<Instrumento> existingOpt = instrumentoRepository.findByFilialIdAndTagIgnoreCase(filialId, normalizedTag);
        boolean isNew = existingOpt.isEmpty();
        Instrumento entity = existingOpt.orElseGet(Instrumento::new);
        entity.setFilialId(filialId);
        entity.setDepartamentoId(depto.getId());
        entity.setTerceirizadaPadraoId(vendor != null ? vendor.getId() : entity.getTerceirizadaPadraoId());
        entity.setTag(normalizedTag);
        entity.setTagAnterior(firstNonBlank(row, "etiqueta anterior", "tag anterior", "taganterior"));
        entity.setCorEtiqueta(firstNonBlank(row, "cor", "cor etiqueta", "coretiqueta"));
        entity.setNome(truncate(nome, 180));
        entity.setLocalizacao(truncate(localizacao, 180));
        entity.setEquipamentoAssociado(firstNonBlank(row, "equipamento", "equipamento associado"));
        entity.setDescricao(firstNonBlank(row, "descricao"));
        entity.setUnidadeMedida(truncate(unidade, 30));
        entity.setClassificacao(parseClassificacao(firstNonBlank(row, "classificacao", "criticidade")));
        entity.setEquipamentoCritico(entity.getClassificacao() == ClassificacaoInstrumento.PCC
            || "sim".equalsIgnoreCase(firstNonBlank(row, "critico", "equipamento critico"))
            || "true".equalsIgnoreCase(firstNonBlank(row, "critico", "equipamento critico")));
        entity.setFrequencia(freq);
        entity.setPeriodicidadeDias(periodicidadeDias);
        entity.setNumeroSap(firstNonBlank(row, "n sap", "numero sap", "numerosap", "sap"));
        entity.setNumeroPlano(firstNonBlank(row, "n plano", "numero plano", "numeroplano", "plano"));
        String autoRaw = firstNonBlank(row, "agendamento automatico", "agendamentoautomatico");
        entity.setAgendamentoAutomatico(autoRaw == null || "true".equalsIgnoreCase(autoRaw) || "sim".equalsIgnoreCase(autoRaw));
        entity.setAtivo(true);

        Instrumento saved = instrumentoRepository.saveAndFlush(entity);
        String ultimoCert = firstNonBlank(row, "n certificado", "numero certificado", "certificado", "ultimonumerocertificado");
        publishInstrumentEvent(
            isNew ? EquipmentEventType.InstrumentCreated : EquipmentEventType.InstrumentUpdated,
            saved,
            depto.getNome(),
            dataUltima,
            dataProxima,
            ultimoCert
        );

        if (isNew) {
            stats.criados++;
        } else {
            stats.atualizados++;
        }
    }

    private Departamento findOrCreateDepartamento(UUID filialId, String rawName) {
        String clean = truncate(rawName.trim().toUpperCase(Locale.ROOT), 120);
        return departamentoRepository.findByFilialIdAndNomeIgnoreCase(filialId, clean).orElseGet(() -> {
            Departamento d = new Departamento();
            d.setFilialId(filialId);
            d.setNome(clean);
            d.setAtivo(true);
            Departamento saved = departamentoRepository.saveAndFlush(d);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("id", saved.getId());
            payload.put("filialId", saved.getFilialId());
            payload.put("nome", saved.getNome());
            payload.put("ativo", saved.isAtivo());
            payload.put("updatedAt", saved.getUpdatedAt() != null ? saved.getUpdatedAt().toString() : Instant.now().toString());
            eventPublisher.publishEvent(new EquipmentEventMessage(
                EquipmentTopic.DEPARTMENTS,
                saved.getId().toString(),
                EquipmentDomainEvent.of(EquipmentEventType.DepartmentCreated, payload)
            ));
            return saved;
        });
    }

    private EmpresaTerceirizada findOrCreateVendor(String rawName) {
        String clean = truncate(rawName.trim().toUpperCase(Locale.ROOT), 180);
        return terceirizadaRepository.findByNomeIgnoreCase(clean).orElseGet(() -> {
            EmpresaTerceirizada v = new EmpresaTerceirizada();
            v.setNome(clean);
            v.setCnpj(generateSyntheticCnpj(clean));
            v.setAtivo(true);
            EmpresaTerceirizada saved = terceirizadaRepository.saveAndFlush(v);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("id", saved.getId());
            payload.put("nome", saved.getNome());
            payload.put("cnpj", saved.getCnpj());
            payload.put("codigoExterno", saved.getCodigoExterno());
            payload.put("ativo", saved.isAtivo());
            payload.put("updatedAt", saved.getUpdatedAt() != null ? saved.getUpdatedAt().toString() : Instant.now().toString());
            eventPublisher.publishEvent(new EquipmentEventMessage(
                EquipmentTopic.VENDORS,
                saved.getId().toString(),
                EquipmentDomainEvent.of(EquipmentEventType.VendorCreated, payload)
            ));
            return saved;
        });
    }

    private String generateSyntheticCnpj(String seed) {
        long base = Math.abs((long) seed.hashCode()) % 999_999_999_999L;
        for (int i = 0; i < 100; i++) {
            String candidate = String.format("%014d", 90_000_000_000_000L + base + i);
            if (!terceirizadaRepository.existsByCnpj(candidate)) {
                return candidate;
            }
        }
        return String.format("%014d", Math.abs(UUID.randomUUID().getMostSignificantBits()) % 99_999_999_999_999L);
    }

    private void publishInstrumentEvent(
        EquipmentEventType eventType,
        Instrumento inst,
        String departamentoNome,
        LocalDate dataUltima,
        LocalDate dataProxima,
        String ultimoCert
    ) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", inst.getId());
        payload.put("filialId", inst.getFilialId());
        payload.put("departamentoId", inst.getDepartamentoId());
        payload.put("departamentoNome", departamentoNome);
        payload.put("terceirizadaPadraoId", inst.getTerceirizadaPadraoId());
        payload.put("tag", inst.getTag());
        payload.put("nome", inst.getNome());
        payload.put("localizacao", inst.getLocalizacao());
        payload.put("unidadeMedida", inst.getUnidadeMedida());
        payload.put("classificacao", inst.getClassificacao().name());
        payload.put("equipamentoCritico", inst.isEquipamentoCritico());
        payload.put("frequencia", inst.getFrequencia().name());
        payload.put("periodicidadeDias", inst.getPeriodicidadeDias());
        payload.put("agendamentoAutomatico", inst.isAgendamentoAutomatico());
        payload.put("ativo", inst.isAtivo());
        if (dataUltima != null) payload.put("dataUltimaCalibracao", dataUltima.toString());
        if (dataProxima != null) payload.put("dataProximaCalibracao", dataProxima.toString());
        if (ultimoCert != null) payload.put("ultimoNumeroCertificado", ultimoCert);
        payload.put("updatedAt", inst.getUpdatedAt() != null ? inst.getUpdatedAt().toString() : Instant.now().toString());

        eventPublisher.publishEvent(new EquipmentEventMessage(
            EquipmentTopic.INSTRUMENTS,
            inst.getId().toString(),
            EquipmentDomainEvent.of(eventType, payload)
        ));
    }

    private int findHeaderRowIndex(Sheet sheet, DataFormatter formatter) {
        int maxScan = Math.min(sheet.getLastRowNum(), 10);
        for (int r = 0; r <= maxScan; r++) {
            Row row = sheet.getRow(r);
            if (row == null) continue;
            for (Cell cell : row) {
                String norm = normalizeKey(formatter.formatCellValue(cell));
                if ("tag".equals(norm) || "etiqueta".equals(norm)) {
                    return r;
                }
            }
        }
        return -1;
    }

    private Map<String, Integer> mapHeaders(Row headerRow, DataFormatter formatter) {
        Map<String, Integer> map = new HashMap<>();
        for (Cell cell : headerRow) {
            String key = normalizeKey(formatter.formatCellValue(cell));
            if (!key.isBlank()) {
                map.putIfAbsent(key, cell.getColumnIndex());
            }
        }
        return map;
    }

    private Map<String, String> extractRowValues(Row row, Map<String, Integer> cols, DataFormatter formatter) {
        Map<String, String> values = new HashMap<>();
        for (Map.Entry<String, Integer> entry : cols.entrySet()) {
            Cell cell = row.getCell(entry.getValue());
            if (cell == null) continue;
            String val;
            if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
                LocalDate ld = cell.getDateCellValue().toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
                val = ld.toString();
            } else {
                val = formatter.formatCellValue(cell).trim();
            }
            values.put(entry.getKey(), val);
        }
        return values;
    }

    private LocalDate parseDate(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String trimmed = raw.trim();
        try {
            if (trimmed.matches("\\d{4}-\\d{2}-\\d{2}.*")) {
                return LocalDate.parse(trimmed.substring(0, 10));
            }
            if (trimmed.matches("\\d{2}/\\d{2}/\\d{4}")) {
                return LocalDate.parse(trimmed, BR_DATE);
            }
        } catch (Exception ex) {
            throw new IllegalArgumentException("Data inválida: " + trimmed);
        }
        throw new IllegalArgumentException("Data inválida: " + trimmed);
    }

    private FrequenciaCalibracao parseFrequencia(String raw, FrequenciaCalibracao fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        String u = raw.trim().toUpperCase(Locale.ROOT);
        if (u.contains("SEMESTRAL") || u.equals("180")) return FrequenciaCalibracao.SEMESTRAL;
        if (u.contains("ANUAL") || u.equals("365")) return FrequenciaCalibracao.ANUAL;
        return fallback;
    }

    private ClassificacaoInstrumento parseClassificacao(String raw) {
        if (raw == null || raw.isBlank()) return ClassificacaoInstrumento.CONTROLE;
        String u = raw.trim().toUpperCase(Locale.ROOT);
        if (u.contains("PCC")) return ClassificacaoInstrumento.PCC;
        if (u.contains("PPRO")) return ClassificacaoInstrumento.PPRO;
        if (u.contains("NORMA")) return ClassificacaoInstrumento.NORMA;
        return ClassificacaoInstrumento.CONTROLE;
    }

    private String firstNonBlank(Map<String, String> row, String... keys) {
        for (String k : keys) {
            String val = row.get(normalizeKey(k));
            if (val != null && !val.isBlank()) {
                return val.trim();
            }
        }
        return null;
    }

    private String normalizeKey(String raw) {
        if (raw == null) return "";
        String noAccents = Normalizer.normalize(raw, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return noAccents.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9/ ]", " ").replaceAll("\\s+", " ").trim();
    }

    private String truncate(String value, int max) {
        return value.length() > max ? value.substring(0, max) : value;
    }

    private UUID resolveTargetFilial(UUID requestedFilialId, AuthenticatedActor actor) {
        if (actor.isGlobalAdmin()) {
            if (requestedFilialId == null) {
                throw new BusinessRuleViolationException("filialId", "Informe o parâmetro filialId para importação como administrador global.");
            }
            return requestedFilialId;
        }
        UUID actorFilial = UUID.fromString(actor.filialId());
        if (requestedFilialId != null && !actorFilial.equals(requestedFilialId)) {
            throw new AccessScopeDeniedException("Não é permitido importar instrumentos para outra filial.");
        }
        return actorFilial;
    }

    private static class ImportStats {
        int totalLidas = 0;
        int criados = 0;
        int atualizados = 0;
        int ignorados = 0;
        final List<InstrumentoImportResponse.ImportRowError> erros = new ArrayList<>();
    }
}
