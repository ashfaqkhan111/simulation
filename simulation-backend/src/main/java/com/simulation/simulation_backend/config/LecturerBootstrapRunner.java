package com.simulation.simulation_backend.config;

import com.simulation.simulation_backend.entity.User;
import com.simulation.simulation_backend.entity.UserRole;
import com.simulation.simulation_backend.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class LecturerBootstrapRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(LecturerBootstrapRunner.class);

    private final LecturerBootstrapProperties properties;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public LecturerBootstrapRunner(
            LecturerBootstrapProperties properties,
            UserRepository userRepository,
            PasswordEncoder passwordEncoder) {
        this.properties = properties;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!properties.isEnabled()) {
            return;
        }

        if (userRepository.existsByRole(UserRole.LECTURER)) {
            return;
        }

        String username = properties.getUsername() != null ? properties.getUsername().trim() : "";
        String email = properties.getEmail() != null ? properties.getEmail().trim() : "";
        String password = properties.getPassword() != null ? properties.getPassword() : "";

        if (username.isBlank() || email.isBlank() || password.length() < 12) {
            log.warn("Skipping initial lecturer bootstrap: username, email, and a password of at least 12 characters are required.");
            return;
        }

        if (userRepository.existsByUsername(username) || userRepository.existsByEmail(email)) {
            log.warn("Skipping initial lecturer bootstrap: username '{}' or email '{}' already exists.", username, email);
            return;
        }

        User lecturer = new User();
        lecturer.setUsername(username);
        lecturer.setEmail(email);
        lecturer.setFullName(properties.getFullName() != null ? properties.getFullName().trim() : "Lab Instructor");
        lecturer.setRole(UserRole.LECTURER);
        lecturer.setPasswordHash(passwordEncoder.encode(password));

        userRepository.save(lecturer);
        log.info("Bootstrapped initial lecturer account '{}' ({})", username, email);
    }
}
