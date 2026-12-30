package com.bankati.tokenization.exception;

import org.springframework.http.HttpStatus;

/**
 * Erreur attendue, avec un code stable (voir le schéma Problem de contracts/common.yaml).
 * Un cryptogramme refusé n'est PAS une erreur : c'est une réponse 200 avec valid = false.
 */
public class BusinessException extends RuntimeException {

    private final String code;
    private final HttpStatus status;

    public BusinessException(HttpStatus status, String code, String message) {
        super(message);
        this.code = code;
        this.status = status;
    }

    public static BusinessException conflict(String code, String message) {
        return new BusinessException(HttpStatus.CONFLICT, code, message);
    }

    public String getCode() {
        return code;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
