-- 0.23.0: Regeln, wann ein Elternteil für Kinder auf der Karte verborgen ist (Zone des Kindes oder fester Rhythmus), als JSON.
ALTER TABLE location_settings ADD COLUMN hide_rules TEXT;
