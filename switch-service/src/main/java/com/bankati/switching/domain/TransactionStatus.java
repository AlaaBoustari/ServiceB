package com.bankati.switching.domain;

import java.util.Set;

/** Statuts communs aux trois équipes, avec les seules transitions permises (voir REGLES-COMMUNES.md). */
public enum TransactionStatus {
    EN_ATTENTE,
    AUTORISEE,
    REFUSEE,
    ANNULEE,
    CAPTUREE,
    REMBOURSEE;

    public boolean canBecome(TransactionStatus next) {
        return switch (this) {
            case EN_ATTENTE -> Set.of(AUTORISEE, REFUSEE, ANNULEE).contains(next);
            case AUTORISEE -> Set.of(ANNULEE, CAPTUREE).contains(next);
            case CAPTUREE -> next == REMBOURSEE;
            case REFUSEE, ANNULEE, REMBOURSEE -> false;
        };
    }
}
