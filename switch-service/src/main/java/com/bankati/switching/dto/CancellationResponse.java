package com.bankati.switching.dto;

import java.util.UUID;

import com.bankati.switching.domain.RefusalCode;
import com.bankati.switching.domain.SwitchTransaction;
import com.bankati.switching.domain.TransactionStatus;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** EN_ATTENTE vers A : l'annulation est enregistrée, mais la banque ne l'a pas encore confirmée. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CancellationResponse(UUID transactionId, TransactionStatus status, RefusalCode refusalCode,
                                   boolean transactionKnown) {

    public static CancellationResponse of(SwitchTransaction t) {
        TransactionStatus status = t.isFinal() ? t.getStatus() : TransactionStatus.EN_ATTENTE;
        return new CancellationResponse(t.getId(), status, t.getRefusalCode(), !t.isCancelledBeforeRequest());
    }
}
