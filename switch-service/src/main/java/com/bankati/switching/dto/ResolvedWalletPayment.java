package com.bankati.switching.dto;

import java.time.YearMonth;

import com.fasterxml.jackson.annotation.JsonTypeName;

/**
 * Envoyé à la banque une fois le cryptogramme vérifié. Il n'y a pas de CVV.
 * Absent de la liste de PaymentMethod : A ne peut pas envoyer cette forme et éviter ainsi la vérification.
 */
@JsonTypeName("PORTEFEUILLE")
public record ResolvedWalletPayment(String pan, YearMonth expiry) implements PaymentMethod {

    @Override
    public String toString() {
        return "ResolvedWalletPayment[masqué]";
    }
}
