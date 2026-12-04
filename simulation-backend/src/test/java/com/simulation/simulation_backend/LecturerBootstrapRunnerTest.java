package com.simulation.simulation_backend;

import com.simulation.simulation_backend.config.LecturerBootstrapProperties;
import com.simulation.simulation_backend.config.LecturerBootstrapRunner;
import com.simulation.simulation_backend.entity.User;
import com.simulation.simulation_backend.entity.UserRole;
import com.simulation.simulation_backend.repository.UserRepository;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LecturerBootstrapRunnerTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Test
    void createsInitialLecturerWhenNoneExists() {
        LecturerBootstrapProperties props = new LecturerBootstrapProperties();
        props.setEnabled(true);
        props.setUsername("lecturer");
        props.setEmail("lecturer@chemlab.edu");
        props.setFullName("Lab Instructor");
        props.setPassword("LecturerPass123!");

        when(userRepository.existsByRole(UserRole.LECTURER)).thenReturn(false);
        when(userRepository.existsByUsername("lecturer")).thenReturn(false);
        when(userRepository.existsByEmail("lecturer@chemlab.edu")).thenReturn(false);
        when(passwordEncoder.encode("LecturerPass123!")).thenReturn("encoded-pass");

        LecturerBootstrapRunner runner = new LecturerBootstrapRunner(props, userRepository, passwordEncoder);
        runner.run(new DefaultApplicationArguments());

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        assertEquals(UserRole.LECTURER, captor.getValue().getRole());
        assertEquals("lecturer", captor.getValue().getUsername());
        assertEquals("encoded-pass", captor.getValue().getPasswordHash());
    }

    @Test
    void skipsBootstrapWhenLecturerAlreadyExists() {
        LecturerBootstrapProperties props = new LecturerBootstrapProperties();
        props.setEnabled(true);
        props.setPassword("LecturerPass123!");

        when(userRepository.existsByRole(UserRole.LECTURER)).thenReturn(true);

        LecturerBootstrapRunner runner = new LecturerBootstrapRunner(props, userRepository, passwordEncoder);
        runner.run(new DefaultApplicationArguments());

        verify(userRepository, never()).save(any());
    }
}
