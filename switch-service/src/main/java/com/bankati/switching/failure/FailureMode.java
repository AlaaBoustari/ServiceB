package com.bankati.switching.failure;

/** Pannes demandées par le cahier des charges. Elles touchent les échanges entre B et C. */
public enum FailureMode {
    AUCUNE,
    /** La demande d'autorisation arrive à la banque après la fin de notre attente. */
    BANQUE_LENTE,
    /** Connexion impossible : rien ne part. */
    BANQUE_INDISPONIBLE,
    /** La banque traite la demande, mais sa réponse n'arrive jamais. */
    REPONSE_PERDUE,
    /** La même demande d'autorisation part deux fois en même temps. */
    MESSAGE_DUPLIQUE
}
