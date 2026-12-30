-- Routage : le début du numéro de carte (BIN) désigne la banque émettrice.
CREATE TABLE bin_routes (
    bin         varchar(6)   PRIMARY KEY,
    issuer_code varchar(30)  NOT NULL,
    label       varchar(100) NOT NULL
);
INSERT INTO bin_routes (bin, issuer_code, label) VALUES
    ('999901', 'BANQUE_C', 'Carte classique'),
    ('999902', 'BANQUE_C', 'Carte prépayée'),
    ('999903', 'BANQUE_C', 'Carte virtuelle');

-- Dernier état connu de chaque transaction. Jamais de numéro complet : masque et empreinte seulement.
CREATE TABLE transactions (
    id                         uuid PRIMARY KEY,
    request_hash               varchar(64)    NOT NULL,
    amount                     numeric(15, 2) NOT NULL CHECK (amount > 0),
    currency                   varchar(3)     NOT NULL,
    channel                    varchar(20)    NOT NULL CHECK (channel IN ('EN_LIGNE', 'TERMINAL')),
    merchant_id                uuid           NOT NULL,
    merchant_name              varchar(100)   NOT NULL,
    merchant_country           varchar(2)     NOT NULL,
    bin                        varchar(6)     NOT NULL,
    masked_pan                 varchar(16)    NOT NULL,
    pan_fingerprint            varchar(64)    NOT NULL,
    status                     varchar(20)    NOT NULL
        CHECK (status IN ('EN_ATTENTE', 'AUTORISEE', 'REFUSEE', 'ANNULEE', 'CAPTUREE', 'REMBOURSEE')),
    refusal_code               varchar(30),
    authorization_code         varchar(6),
    authentication_id          uuid,
    authentication_expires_at  timestamptz,
    authorization_requested_at timestamptz,
    decided_at                 timestamptz,
    created_at                 timestamptz    NOT NULL,
    updated_at                 timestamptz    NOT NULL,
    version                    bigint         NOT NULL,
    CONSTRAINT transactions_refusal_check CHECK ((status = 'REFUSEE') = (refusal_code IS NOT NULL))
);
CREATE INDEX transactions_fingerprint_idx ON transactions (pan_fingerprint, created_at);

-- Journal : chaque étape est une nouvelle ligne, jamais modifiée.
CREATE TABLE transaction_events (
    id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    transaction_id uuid         NOT NULL REFERENCES transactions (id),
    type           varchar(40)  NOT NULL,
    detail         varchar(200),
    created_at     timestamptz  NOT NULL
);
CREATE INDEX transaction_events_transaction_idx ON transaction_events (transaction_id, id);
