-- Une annulation peut concerner une demande que B n'a jamais reçue : on garde une ligne presque vide,
-- au statut ANNULEE. Si la demande arrive en retard, elle trouve cette ligne et s'arrête là.
ALTER TABLE transactions
    ALTER COLUMN request_hash DROP NOT NULL,
    ALTER COLUMN amount DROP NOT NULL,
    ALTER COLUMN currency DROP NOT NULL,
    ALTER COLUMN channel DROP NOT NULL,
    ALTER COLUMN merchant_id DROP NOT NULL,
    ALTER COLUMN merchant_name DROP NOT NULL,
    ALTER COLUMN merchant_country DROP NOT NULL,
    ALTER COLUMN bin DROP NOT NULL,
    ALTER COLUMN masked_pan DROP NOT NULL,
    ALTER COLUMN pan_fingerprint DROP NOT NULL,
    ADD CONSTRAINT transactions_content_check CHECK (
        num_nulls(request_hash, amount, currency, channel, merchant_id, merchant_name, merchant_country,
                  bin, masked_pan, pan_fingerprint) = 0
        OR (status = 'ANNULEE' AND request_hash IS NULL AND amount IS NULL));

-- Annulations à envoyer à la banque. Écrites AVANT l'envoi : un arrêt du service n'en perd aucune.
CREATE TABLE reversals (
    transaction_id  uuid PRIMARY KEY REFERENCES transactions (id),
    reason          varchar(20) NOT NULL CHECK (reason IN ('TIMEOUT', 'COMMERCANT', 'ABANDON_CLIENT')),
    attempts        integer     NOT NULL DEFAULT 0,
    next_attempt_at timestamptz NOT NULL,
    created_at      timestamptz NOT NULL,
    confirmed_at    timestamptz
);
CREATE INDEX reversals_due_idx ON reversals (next_attempt_at) WHERE confirmed_at IS NULL;
CREATE INDEX transactions_in_flight_idx ON transactions (authorization_requested_at) WHERE status = 'EN_ATTENTE';
