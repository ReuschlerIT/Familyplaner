-- Eigener Schalter je Elternteil: Standort auf Infoscreens zeigen (unabhängig von „Kinder dürfen sehen“).
ALTER TABLE location_settings ADD COLUMN visible_on_infoscreen BOOLEAN DEFAULT TRUE NOT NULL;
