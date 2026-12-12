-- Etappe 3: Wohnort für das Wetter, Medien (Fotos, Sprachnachrichten, Dokumente)

ALTER TABLE families ADD COLUMN place_name VARCHAR(200);
ALTER TABLE families ADD COLUMN latitude DOUBLE PRECISION;
ALTER TABLE families ADD COLUMN longitude DOUBLE PRECISION;

CREATE TABLE media (
    id         VARCHAR(36)  PRIMARY KEY,
    family_id  VARCHAR(36)  NOT NULL REFERENCES families (id),
    owner_id   VARCHAR(36)  NOT NULL,
    mime       VARCHAR(100) NOT NULL,
    size_bytes BIGINT       NOT NULL,
    has_thumb  BOOLEAN      NOT NULL,
    created_at BIGINT       NOT NULL
);
CREATE INDEX media_family ON media (family_id);
