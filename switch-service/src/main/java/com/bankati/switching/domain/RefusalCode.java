package com.bankati.switching.domain;

/** Codes de refus communs. Ici, B décide SUSPICION_FRAUDE, BANQUE_INDISPONIBLE et CARTE_INVALIDE (BIN inconnu). */
public enum RefusalCode {
    SOLDE_INSUFFISANT,
    CARTE_BLOQUEE,
    CARTE_EXPIREE,
    PLAFOND_DEPASSE,
    OTP_INVALIDE,
    SUSPICION_FRAUDE,
    BANQUE_INDISPONIBLE,
    CARTE_INVALIDE
}
