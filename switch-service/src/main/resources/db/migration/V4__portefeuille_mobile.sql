-- Paiement par QR code : à la réception, B ne connaît pas encore la carte. Il la découvre en convertissant
-- le jeton. Si le jeton est refusé, la carte reste inconnue pour toujours.
ALTER TABLE transactions
    ADD COLUMN wallet boolean NOT NULL DEFAULT false,
    DROP CONSTRAINT transactions_content_check,
    ADD CONSTRAINT transactions_content_check CHECK (
        (num_nulls(request_hash, amount, currency, channel, merchant_id, merchant_name, merchant_country) = 0
            AND (num_nulls(bin, masked_pan, pan_fingerprint) = 0
                OR (wallet AND num_nulls(bin, masked_pan, pan_fingerprint) = 3
                    AND status IN ('EN_ATTENTE', 'REFUSEE', 'ANNULEE'))))
        OR (status = 'ANNULEE' AND request_hash IS NULL AND amount IS NULL));
