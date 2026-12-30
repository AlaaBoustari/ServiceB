package com.bankati.switching.client;

/** Réponse de la banque à une capture ou à un remboursement. reason est présent si elle refuse. */
public record SettlementAnswer(boolean accepted, String reason) {
}
