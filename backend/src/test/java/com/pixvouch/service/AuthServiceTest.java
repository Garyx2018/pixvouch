package com.pixvouch.service;

import com.pixvouch.dto.AuthResponse;
import com.pixvouch.dto.LoginRequest;
import com.pixvouch.dto.RegisterRequest;
import com.pixvouch.entity.Role;
import com.pixvouch.entity.User;
import com.pixvouch.exception.DuplicateEmailException;
import com.pixvouch.exception.InvalidCredentialsException;
import com.pixvouch.repository.UserRepository;
import com.pixvouch.security.JwtService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtService jwtService;

    @InjectMocks
    private AuthService authService;

    @Test
    void register_validRequest_hashesPasswordNormalizesEmailAndReturnsJwt() {
        RegisterRequest request = new RegisterRequest(
                "  Aarav Mehta  ",
                "  Aarav.Mehta@Example.COM ",
                "StrongPass123!",
                Role.DEVELOPER
        );

        when(userRepository.existsByEmailIgnoreCase("aarav.mehta@example.com")).thenReturn(false);
        when(passwordEncoder.encode("StrongPass123!")).thenReturn("$2a$10$hashedPassword");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            saved.setId(42L);
            return saved;
        });
        when(jwtService.generateToken(any(User.class))).thenReturn("jwt-token-value");
        when(jwtService.getExpirationMs()).thenReturn(86400000L);

        AuthResponse response = authService.register(request);

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCaptor.capture());
        User persisted = userCaptor.getValue();
        assertThat(persisted.getFullName()).isEqualTo("Aarav Mehta");
        assertThat(persisted.getEmail()).isEqualTo("aarav.mehta@example.com");
        assertThat(persisted.getPasswordHash()).isEqualTo("$2a$10$hashedPassword");
        assertThat(persisted.getRole()).isEqualTo(Role.DEVELOPER);

        assertThat(response.token()).isEqualTo("jwt-token-value");
        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.expiresInMs()).isEqualTo(86400000L);
        assertThat(response.userId()).isEqualTo(42L);
        assertThat(response.fullName()).isEqualTo("Aarav Mehta");
        assertThat(response.email()).isEqualTo("aarav.mehta@example.com");
        assertThat(response.role()).isEqualTo(Role.DEVELOPER);
    }

    @Test
    void register_duplicateEmail_throwsDuplicateEmailException() {
        RegisterRequest request = new RegisterRequest(
                "Duplicate User",
                "Existing@Example.com",
                "StrongPass123!",
                Role.CLIENT
        );

        when(userRepository.existsByEmailIgnoreCase("existing@example.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(DuplicateEmailException.class)
                .hasMessageContaining("existing@example.com");

        verify(passwordEncoder, never()).encode(any());
        verify(userRepository, never()).save(any());
        verify(jwtService, never()).generateToken(any());
    }

    @Test
    void login_validCredentials_returnsJwtAndUserRole() {
        User existingUser = new User("Priya Nair", "priya@example.com", "$2a$10$storedHash", Role.MANAGER);
        existingUser.setId(7L);

        LoginRequest request = new LoginRequest("  PRIYA@example.com ", "SecretPass99");

        when(userRepository.findByEmailIgnoreCase("priya@example.com")).thenReturn(Optional.of(existingUser));
        when(passwordEncoder.matches("SecretPass99", "$2a$10$storedHash")).thenReturn(true);
        when(jwtService.generateToken(existingUser)).thenReturn("signed-manager-jwt");
        when(jwtService.getExpirationMs()).thenReturn(86400000L);

        AuthResponse response = authService.login(request);

        assertThat(response.token()).isEqualTo("signed-manager-jwt");
        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.userId()).isEqualTo(7L);
        assertThat(response.fullName()).isEqualTo("Priya Nair");
        assertThat(response.email()).isEqualTo("priya@example.com");
        assertThat(response.role()).isEqualTo(Role.MANAGER);
    }

    @Test
    void login_unknownEmail_throwsInvalidCredentialsException() {
        LoginRequest request = new LoginRequest("nobody@example.com", "SecretPass99");

        when(userRepository.findByEmailIgnoreCase("nobody@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(request))
                .isInstanceOf(InvalidCredentialsException.class)
                .hasMessage("Invalid email or password");

        verify(passwordEncoder, never()).matches(any(), any());
        verify(jwtService, never()).generateToken(any());
    }

    @Test
    void login_wrongPassword_throwsInvalidCredentialsException() {
        User existingUser = new User("Priya Nair", "priya@example.com", "$2a$10$storedHash", Role.MANAGER);
        existingUser.setId(7L);

        LoginRequest request = new LoginRequest("priya@example.com", "WrongPassword");

        when(userRepository.findByEmailIgnoreCase("priya@example.com")).thenReturn(Optional.of(existingUser));
        when(passwordEncoder.matches("WrongPassword", "$2a$10$storedHash")).thenReturn(false);

        assertThatThrownBy(() -> authService.login(request))
                .isInstanceOf(InvalidCredentialsException.class)
                .hasMessage("Invalid email or password");

        verify(jwtService, never()).generateToken(any());
    }
}
