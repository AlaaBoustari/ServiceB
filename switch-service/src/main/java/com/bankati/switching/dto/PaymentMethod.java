package com.bankati.switching.dto;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/** Le champ type du message indique la forme reçue de A. */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(value = CardPayment.class, name = "CARTE"),
        @JsonSubTypes.Type(value = AuthenticatedPayment.class, name = "AUTHENTIFICATION"),
        @JsonSubTypes.Type(value = WalletPayment.class, name = "JETON")
})
public sealed interface PaymentMethod permits CardPayment, AuthenticatedPayment, WalletPayment,
        ResolvedWalletPayment {
}
