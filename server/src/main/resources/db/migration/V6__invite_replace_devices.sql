-- 0.13.3: Erneute Einladung für ein bestehendes Mitglied kann beim Beitritt die anderen Geräte abmelden.
ALTER TABLE invites ADD COLUMN replace_devices BOOLEAN DEFAULT FALSE NOT NULL;
