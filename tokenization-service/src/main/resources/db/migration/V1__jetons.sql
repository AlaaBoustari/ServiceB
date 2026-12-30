-- Coffre des jetons. Un voleur de cette base ne peut rien payer : le numéro et la clé du téléphone sont chiffrés.
CREATE TABLE card_tokens (
    token                varchar(28) PRIMARY KEY,
    pan_encrypted        varchar(200),
    expiry               varchar(7)  NOT NULL,
    device_key_encrypted varchar(200),
    created_at           timestamptz NOT NULL,
    deleted_at           timestamptz,
    -- Un jeton supprimé ne garde ni numéro ni clé.
    CONSTRAINT card_tokens_erased_check CHECK (
        num_nulls(pan_encrypted, device_key_encrypted) = CASE WHEN deleted_at IS NULL THEN 0 ELSE 2 END)
);

-- Une ligne par demande du switch. Le même transaction_id reçoit toujours la même réponse.
CREATE TABLE resolutions (
    transaction_id uuid PRIMARY KEY,
    request_hash   varchar(64) NOT NULL,
    token          varchar(28) NOT NULL,
    counter        bigint      NOT NULL CHECK (counter >= 1),
    -- Vide si le cryptogramme est bon.
    reason         varchar(30) CHECK (reason IN
        ('JETON_INCONNU', 'CRYPTOGRAMME_INVALIDE', 'CRYPTOGRAMME_EXPIRE', 'CRYPTOGRAMME_REJOUE')),
    created_at     timestamptz NOT NULL
);
-- Anti-rejeu : un cryptogramme sert une seule fois, même si deux copies arrivent au même instant.
-- Un faux cryptogramme ne consomme rien : sinon, un inconnu pourrait bloquer les paiements d'un client.
CREATE UNIQUE INDEX resolutions_used_once_idx ON resolutions (token, counter) WHERE reason IS NULL;
