package com.bankati.tokenization.dto;

import java.time.YearMonth;
import java.util.UUID;

import com.bankati.tokenization.domain.InvalidReason;

/** pan et expiry sont remplis si valid est vrai, reason sinon. */
public record ResolutionResponse(UUID transactionId, boolean valid, InvalidReason reason, String pan,
                                 YearMonth expiry) {

    public static ResolutionResponse invalid(UUID transactionId, InvalidReason reason) {
        return new ResolutionResponse(transactionId, false, reason, null, null);
    }

    public static ResolutionResponse valid(UUID transactionId, String pan, YearMonth expiry) {
        return new ResolutionResponse(transactionId, true, null, pan, expiry);
    }

    @Override
    public String toString() {
        return "ResolutionResponse[valid=" + valid + ", reason=" + reason + "]";
    }
}
