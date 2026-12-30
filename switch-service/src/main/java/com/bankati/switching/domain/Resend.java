package com.bankati.switching.domain;

import java.time.Duration;
import java.time.Instant;

/** Rythme commun de tous les renvois enregistrés en base (contracts/REGLES-COMMUNES.md). */
public final class Resend {

    /** Plus long que le délai maximum d'un envoi : le même message n'est jamais envoyé deux fois en même temps. */
    private static final Duration SENDING = Duration.ofSeconds(12);

    private Resend() {
    }

    public static Instant whileSending() {
        return Instant.now().plus(SENDING);
    }

    /** Renvois après 1, 2, 4 puis 8 secondes, ensuite toutes les 60 secondes, sans jamais abandonner. */
    public static Instant after(int attempts) {
        return Instant.now().plusSeconds(attempts <= 4 ? 1L << (attempts - 1) : 60);
    }
}
