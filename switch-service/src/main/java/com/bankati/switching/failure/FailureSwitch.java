package com.bankati.switching.failure;

import java.time.Duration;
import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Panne active. Gardée en mémoire et limitée dans le temps : une panne oubliée s'arrête seule,
 * et un redémarrage revient toujours à la normale.
 */
@Component
public class FailureSwitch {

    private static final Logger log = LoggerFactory.getLogger(FailureSwitch.class);
    private static final State NONE = new State(FailureMode.AUCUNE, null);

    private volatile State state = NONE;

    public State current() {
        State now = state;
        return now.until() != null && Instant.now().isAfter(now.until()) ? NONE : now;
    }

    public State change(FailureMode mode, Duration duration, String teacherId) {
        state = mode == FailureMode.AUCUNE ? NONE : new State(mode, Instant.now().plus(duration));
        log.warn("Mode panne : {} jusqu'à {} par={}", mode, state.until(), teacherId);
        return state;
    }

    /** until est null quand aucune panne n'est active. */
    public record State(FailureMode mode, Instant until) {
    }
}
