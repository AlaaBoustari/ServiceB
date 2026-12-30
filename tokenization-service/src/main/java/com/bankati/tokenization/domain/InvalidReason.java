package com.bankati.tokenization.domain;

/** Raison précise, gardée entre services. Le commerçant et le client ne voient que SUSPICION_FRAUDE. */
public enum InvalidReason {
    JETON_INCONNU,
    CRYPTOGRAMME_INVALIDE,
    CRYPTOGRAMME_EXPIRE,
    CRYPTOGRAMME_REJOUE
}
