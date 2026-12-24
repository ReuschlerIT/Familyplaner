-- 0.20.0: Infoscreens melden ihre Adresse im Heimnetz und ihre App-Version (Status in der Eltern-App).
ALTER TABLE devices ADD COLUMN local_ip VARCHAR(45);
ALTER TABLE devices ADD COLUMN app_version VARCHAR(20);
