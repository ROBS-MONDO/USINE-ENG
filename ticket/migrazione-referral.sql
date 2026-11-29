-- Solo per chi ha GIA' la tabella tickets: aggiunge le colonne per i referral.
-- Da phpMyAdmin: scheda "SQL", incolla ed esegui UNA volta sola.
ALTER TABLE tickets
  ADD COLUMN referrer VARCHAR(64) NULL,
  ADD COLUMN amount_cents INT UNSIGNED NULL,
  ADD KEY idx_ref (referrer);
