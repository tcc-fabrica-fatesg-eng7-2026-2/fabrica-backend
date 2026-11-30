package com.fabrica.iam.config;

import com.fabrica.iam.domain.Instrumentador;
import com.fabrica.iam.domain.Role;
import com.fabrica.iam.repository.InstrumentadorRepository;
import com.fabrica.iam.security.AuthenticatedActor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class DataSeeder implements CommandLineRunner {

    private final InstrumentadorRepository repository;
    private final PasswordEncoder passwordEncoder;

    @Value("${iam.seed.admin-login:admin}")
    private String adminLogin;

    @Value("${iam.seed.admin-password:admin123}")
    private String adminPassword;

    @Value("${iam.seed.admin-name:Administrador do Sistema}")
    private String adminName;

    @Value("${iam.seed.admin-matricula:ADM-0001}")
    private String adminMatricula;

    @Value("${iam.seed.admin-email:admin@fabrica.local}")
    private String adminEmail;

    public DataSeeder(InstrumentadorRepository repository, PasswordEncoder passwordEncoder) {
        this.repository = repository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(String... args) {
        if (!repository.existsByRole(Role.ADMINISTRADOR)) {
            Instrumentador admin = new Instrumentador();
            admin.setNome(adminName);
            admin.setMatricula(adminMatricula);
            admin.setEmail(adminEmail);
            admin.setLogin(adminLogin);
            admin.setSenhaHash(passwordEncoder.encode(adminPassword));
            admin.setRole(Role.ADMINISTRADOR);
            admin.setFilialId(AuthenticatedActor.GLOBAL_FILIAL_ID);
            admin.setAtivo(true);
            repository.save(admin);
        }
    }
}
