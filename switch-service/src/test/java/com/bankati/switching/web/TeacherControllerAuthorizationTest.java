package com.bankati.switching.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import com.bankati.switching.dto.FailureModeRequest;
import com.bankati.switching.failure.FailureMode;
import com.bankati.switching.failure.FailureSwitch;
import com.bankati.switching.repository.ReversalRepository;
import com.bankati.switching.service.JournalReader;

import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;

@SpringJUnitConfig(TeacherControllerAuthorizationTest.SecurityUnderTest.class)
class TeacherControllerAuthorizationTest {

    @Autowired
    private TeacherController controller;

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void teacherCanSelectEachModeAndRestoreNormalOperation() {
        Jwt teacher = authenticate("ENSEIGNANT");
        try {
            for (FailureMode mode : FailureMode.values()) {
                assertThat(controller.change(teacher, new FailureModeRequest(mode, 1)).mode()).isEqualTo(mode);
                assertThat(controller.current().mode()).isEqualTo(mode);
            }
        } finally {
            assertThat(controller.change(teacher, new FailureModeRequest(FailureMode.AUCUNE, null)).mode())
                    .isEqualTo(FailureMode.AUCUNE);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"CLIENT", "COMMERCANT", "AGENT", "ADMIN"})
    void otherRolesCannotReadOrChangeFailureMode(String role) {
        Jwt caller = authenticate(role);
        var request = new FailureModeRequest(FailureMode.BANQUE_LENTE, 1);

        assertThatThrownBy(() -> controller.change(caller, request)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(controller::current).isInstanceOf(AccessDeniedException.class);
    }

    private static Jwt authenticate(String role) {
        Jwt jwt = Jwt.withTokenValue("test-token").header("alg", "RS256").subject("test-user").claim("role", role)
                .build();
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
        SecurityContextHolder.setContext(context);
        return jwt;
    }

    @Configuration(proxyBeanMethods = false)
    @EnableMethodSecurity
    @Import({TeacherController.class, FailureSwitch.class})
    static class SecurityUnderTest {
        @Bean
        CircuitBreakerRegistry breakers() {
            return CircuitBreakerRegistry.ofDefaults();
        }

        @Bean
        ReversalRepository reversals() {
            return mock(ReversalRepository.class);
        }

        @Bean
        JournalReader journal() {
            return mock(JournalReader.class);
        }
    }
}
