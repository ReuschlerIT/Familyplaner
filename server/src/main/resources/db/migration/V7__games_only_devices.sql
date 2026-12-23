-- 0.19.7: Spiele-Tablet – ein Gerät, das mit dem Konto eines Mitglieds verknüpft ist, aber nur die Familienspiele darf.
ALTER TABLE devices ADD COLUMN games_only BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE invites ADD COLUMN games_only BOOLEAN DEFAULT FALSE NOT NULL;
