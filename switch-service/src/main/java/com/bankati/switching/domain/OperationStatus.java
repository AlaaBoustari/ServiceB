package com.bankati.switching.domain;

/** EN_ATTENTE : acceptée par le switch, pas encore confirmée par la banque. */
public enum OperationStatus {
    EN_ATTENTE,
    EFFECTUE,
    REFUSE
}
