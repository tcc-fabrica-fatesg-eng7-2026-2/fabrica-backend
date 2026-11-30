package com.fabrica.equipment.config;

import com.fabrica.equipment.domain.ParametroListaValores;
import com.fabrica.equipment.domain.ParametroMetadado;
import com.fabrica.equipment.domain.ParametroValor;
import com.fabrica.equipment.domain.TipoValor;
import com.fabrica.equipment.repository.ParametroListaValoresRepository;
import com.fabrica.equipment.repository.ParametroMetadadoRepository;
import com.fabrica.equipment.repository.ParametroValorRepository;
import com.fabrica.equipment.security.AuthenticatedActor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Component
public class ParametroSeeder implements CommandLineRunner {

    private final ParametroMetadadoRepository metadadoRepository;
    private final ParametroValorRepository valorRepository;
    private final ParametroListaValoresRepository listaValoresRepository;

    public ParametroSeeder(
        ParametroMetadadoRepository metadadoRepository,
        ParametroValorRepository valorRepository,
        ParametroListaValoresRepository listaValoresRepository
    ) {
        this.metadadoRepository = metadadoRepository;
        this.valorRepository = valorRepository;
        this.listaValoresRepository = listaValoresRepository;
    }

    @Override
    @Transactional
    public void run(String... args) {
        seedParametro(
            "DIAS_ANTECEDENCIA_AVISO",
            "Dias de antecedência para emissão de aviso de calibração próxima do vencimento",
            true,
            TipoValor.NUMERO,
            "30",
            List.of()
        );
        seedParametro(
            "TIPO_CERTIFICADO_PADRAO",
            "Tipo padrão de certificado exigido na solicitação de calibração",
            true,
            TipoValor.LISTA,
            "Rastreado",
            List.of("Rastreado", "RBC")
        );
    }

    private void seedParametro(
        String chave,
        String descricao,
        boolean porFilial,
        TipoValor tipoValor,
        String defaultGlobalValue,
        List<String> allowedValues
    ) {
        ParametroMetadado meta = metadadoRepository.findById(chave)
            .orElseGet(() -> metadadoRepository.save(new ParametroMetadado(chave, descricao, porFilial, tipoValor)));

        if (valorRepository.findByParametro_ChaveAndFilialId(chave, AuthenticatedActor.GLOBAL_FILIAL_ID).isEmpty()) {
            valorRepository.save(new ParametroValor(meta, AuthenticatedActor.GLOBAL_FILIAL_ID, defaultGlobalValue));
        }

        if (!allowedValues.isEmpty() && listaValoresRepository.findByParametro_Chave(chave).isEmpty()) {
            for (String allowed : allowedValues) {
                listaValoresRepository.save(new ParametroListaValores(meta, allowed));
            }
        }
    }
}
