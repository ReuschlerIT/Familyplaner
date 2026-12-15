-- Vorheriges Erneuerungs-Token je Gerät: Geht die Antwort einer Erneuerung unterwegs verloren
-- (Funkloch, App im Hintergrund beendet), darf das Handy es mit dem alten Token noch einmal versuchen,
-- statt abgemeldet zu werden.
ALTER TABLE devices ADD COLUMN prev_refresh_hash VARCHAR(64);

-- Einladung „Weiteres Gerät“: meldet ein zusätzliches Gerät für ein bestehendes Mitglied an
-- (z. B. Tablet eines Elternteils), statt ein neues Mitglied anzulegen.
ALTER TABLE invites ADD COLUMN for_member VARCHAR(36);
