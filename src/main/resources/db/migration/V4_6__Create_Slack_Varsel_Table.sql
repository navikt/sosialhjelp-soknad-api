CREATE TABLE slack_varsel
(
    soknad_id  uuid        NOT NULL PRIMARY KEY REFERENCES soknad_metadata (soknad_id) ON DELETE CASCADE,
    message_id varchar(50) NOT NULL,
    opprettet  timestamp   NOT NULL DEFAULT now()
);
