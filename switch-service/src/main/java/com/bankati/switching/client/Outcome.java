package com.bankati.switching.client;

/**
 * Résultat d'un appel à une banque. La différence entre NotSent et Unknown est essentielle :
 * <ul>
 *   <li>NotSent : la demande n'est jamais partie. Aucun argent n'a bougé, on peut refuser.</li>
 *   <li>Unknown : la demande est peut-être arrivée, et l'argent est peut-être réservé.
 *       On ne sait pas, donc on ne dit ni oui ni non.</li>
 * </ul>
 */
public sealed interface Outcome<T> {

    record Answered<T>(T response) implements Outcome<T> {
    }

    record NotSent<T>(String reason) implements Outcome<T> {
    }

    record Unknown<T>(String reason) implements Outcome<T> {
    }
}
