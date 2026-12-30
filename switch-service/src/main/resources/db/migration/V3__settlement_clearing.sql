-- Captures et remboursements acceptés par le switch. Écrits AVANT l'envoi à la banque, puis renvoyés jusqu'à
-- confirmation. id = identifiant de la transaction pour une capture, du remboursement sinon : il est unique,
-- donc la même demande reçue deux fois ne crée qu'une opération.
CREATE TABLE settlement_operations (
    id              uuid PRIMARY KEY,
    transaction_id  uuid           NOT NULL REFERENCES transactions (id),
    type            varchar(15)    NOT NULL CHECK (type IN ('CAPTURE', 'REMBOURSEMENT')),
    amount          numeric(15, 2) NOT NULL CHECK (amount > 0),
    clearing_date   date           NOT NULL,
    status          varchar(15)    NOT NULL CHECK (status IN ('EN_ATTENTE', 'EFFECTUE', 'REFUSE')),
    attempts        integer        NOT NULL DEFAULT 0,
    next_attempt_at timestamptz    NOT NULL,
    created_at      timestamptz    NOT NULL,
    CONSTRAINT settlement_operations_capture_check CHECK ((type = 'CAPTURE') = (id = transaction_id))
);
CREATE INDEX settlement_operations_transaction_idx ON settlement_operations (transaction_id);
CREATE INDEX settlement_operations_clearing_idx ON settlement_operations (clearing_date);
CREATE INDEX settlement_operations_due_idx ON settlement_operations (next_attempt_at) WHERE status = 'EN_ATTENTE';

-- Une seule ligne : la journée de compensation ouverte. La clôture la verrouille, donc aucune opération
-- ne peut entrer dans une journée pendant qu'on écrit son fichier.
CREATE TABLE clearing_calendar (
    id        smallint PRIMARY KEY CHECK (id = 1),
    open_date date NOT NULL
);
INSERT INTO clearing_calendar (id, open_date) VALUES (1, (now() AT TIME ZONE 'UTC')::date);

-- Un fichier par banque et par journée. Il ne change jamais une fois publié.
CREATE TABLE clearing_files (
    id            uuid PRIMARY KEY,
    clearing_date date        NOT NULL,
    issuer_code   varchar(30) NOT NULL,
    line_count    integer     NOT NULL,
    sha256        varchar(64) NOT NULL,
    content       text        NOT NULL,
    created_at    timestamptz NOT NULL,
    UNIQUE (clearing_date, issuer_code)
);

-- Messages à publier (outbox). Écrits dans la même transaction que le fichier : si RabbitMQ est arrêté,
-- l'annonce attend ici et part dès son retour.
CREATE TABLE outbox_messages (
    id              uuid PRIMARY KEY,
    routing_key     varchar(100) NOT NULL,
    payload         text         NOT NULL,
    attempts        integer      NOT NULL DEFAULT 0,
    next_attempt_at timestamptz  NOT NULL,
    created_at      timestamptz  NOT NULL,
    published_at    timestamptz
);
CREATE INDEX outbox_messages_due_idx ON outbox_messages (next_attempt_at) WHERE published_at IS NULL;
