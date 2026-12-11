CREATE TABLE slack_varsel
(
    soknad_id         uuid        NOT NULL PRIMARY KEY REFERENCES soknad_metadata (soknad_id) ON DELETE CASCADE,
    message_timestamp varchar(50) NOT NULL,
    opprettet         timestamp   NOT NULL DEFAULT now()
);

ALTER TABLE soknad_metadata
    DROP COLUMN IF EXISTS slack_message_ts;
