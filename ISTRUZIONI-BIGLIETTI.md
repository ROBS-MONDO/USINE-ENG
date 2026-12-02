# Biglietti con QR: installazione su Aruba

Dopo il pagamento di un biglietto (30 euro, 1+1 40 euro, adulto + ragazzo 30 euro) Stripe avvisa il sito, che crea un biglietto con QR per ogni biglietto acquistato, lo salva nel database e lo invia per email. All'ingresso lo staff scansiona il QR con il telefono dalla pagina `/scan/`.

## File da caricare nella cartella principale del sito
- `stripe-webhook.php`
- cartella `ticket/` (tutta, compresi `lib`, `vendor`, `fonts`, `.htaccess`)
- cartella `scan/` (tutta, compreso `.htaccess`)
- `.htaccess` (da `htaccess.txt`), `privacy.html`, `index.html`

## 1. Database
1. Pannello Aruba > Database > **Vai a phpMyAdmin**, scegli il database (per esempio `Sql..._1`).
2. Scheda **Importa** > scegli `ticket/schema.sql` > Esegui.

## 2. Configurazione
1. In `ticket/` copia `config.sample.php` in `config.php` (stesso nome senza `.sample`).
2. Compila:
   - `db`: hostname, nome, utente e password del database (dal pannello Aruba);
   - `smtp.pass`: password della casella `info@luxembourgfestival.com`;
   - `scan.password_hash`: hash della password dello staff. Per crearlo apri sul tuo computer `strumenti/crea-hash-password.html` (non va caricato sul sito), scrivi la password, copia il risultato e incollalo tra gli apici;
   - `stripe.webhook_secret` e `stripe.payment_links`: vedi il punto 3. In `payment_links` metti i tre ID `plink_...` dei biglietti (individuale 30 €, formato 1+1 40 €, adulto + ragazzo 30 €), con quanti biglietti vale ogni acquisto (1, 2 e 2) e il prezzo in centesimi.
3. Dopo la configurazione cancella `ticket/make-hash.php`.

## 3. Stripe
1. **Payment Link dei biglietti (tre: individuale 30 €, 1+1 40 €, adulto + ragazzo 30 €)**: apri **Payment links**, clicca il link, attiva **Consenti ai clienti di modificare la quantità** (massimo 10) e **Raccogli il nome del cliente**. L'ID del link (`plink_...`) compare nell'indirizzo del browser o nei dettagli.
2. **Webhook**: Sviluppatori > **Webhook** > Aggiungi endpoint.
   - URL: `https://www.luxembourgfestival.com/stripe-webhook.php`
   - Eventi: `checkout.session.completed`, `checkout.session.async_payment_succeeded`, `charge.refunded`
   - Copia la **Signing secret** (`whsec_...`) in `config.php`.
3. Non usare codici sconto su questo link, oppure compila `stripe.api_key` con una chiave "restricted" in sola lettura su Checkout Sessions, per contare i biglietti con precisione.

## 4. Prova
1. Dal Payment Link fai un pagamento di prova (modalità test di Stripe) o in Stripe invia un evento di prova al webhook.
2. Controlla che arrivi l'email con il biglietto e che compaia una riga nella tabella `tickets`.
3. Apri `https://www.luxembourgfestival.com/scan/`, accedi con la password dello staff e scansiona il QR.

## All'ingresso
- **Verde**: valido, ingresso registrato. **Arancione**: già usato (con ora). **Rosso**: non valido o annullato.
- **Cerca**: ricerca per nome, email o codice, ingresso manuale e reinvio del biglietto. **Scarica elenco CSV**: elenco completo, da portare anche stampato come riserva.
- Serve la rete mobile o il wifi. Controlla la copertura nel luogo dell'evento.

## Rimborsi
Se rimborsi un pagamento in Stripe, i suoi biglietti vengono annullati da soli (rosso alla scansione).

## Log
Gli eventi del webhook sono in `ticket/logs/webhook.log` (la cartella non è accessibile dal browser).

## Emettere biglietti a mano (acquisti già fatti, omaggi, correzioni)

1. Apri `https://luxembourgfestival.com/scan/` ed entra con la password staff.
2. Premi **Emetti** (in alto).
3. Inserisci nome e email dell'acquirente e il numero di biglietti (per il formato 1+1: **2**). Facoltativo: i nomi dei due partecipanti, uno per riga.
4. Lascia spuntato «Invia subito l'email» e premi **Crea biglietti**: arriva un'unica email con i PNG dei biglietti (con QR), identica a quella automatica.
5. Se l'email non parte, ogni biglietto ha il pulsante **Scarica** (PNG da inoltrare a mano). Da **Cerca** puoi sempre usare **Reinvia**.

I biglietti creati a mano funzionano allo scanner come gli altri e compaiono nell'elenco CSV.
Per questa funzione servono solo database, SMTP e password staff in `ticket/config.php` (non serve il webhook Stripe).

## Invio automatico dopo l'acquisto

Dopo ogni pagamento Stripe chiama `stripe-webhook.php`, che crea i biglietti e invia l'email. Per attivarlo: compila `config.php` (webhook_secret e i tre `plink_…`), poi in Stripe > Sviluppatori > Webhook aggiungi l'endpoint `https://luxembourgfestival.com/stripe-webhook.php` con gli eventi `checkout.session.completed` e `charge.refunded`.

## Referral (percentuale ai promotori, es. Svetlana)

1. **Una sola volta** in phpMyAdmin, scheda SQL: esegui il contenuto di `ticket/migrazione-referral.sql` (aggiunge le colonne `referrer` e `amount_cents`). Prima di eseguirlo il sistema funziona comunque, senza referral.
2. Link da dare al promotore: il link di pagamento Stripe + `?client_reference_id=nome`, per esempio `https://buy.stripe.com/cNiaEZ9iu3Lkb4M1KK7Re06?client_reference_id=svetlana` (solo lettere, numeri, - e _).
3. Il webhook salva per ogni biglietto il nome del promotore e l'importo pagato. I rimborsi annullano i biglietti e non vengono contati.
4. In `/scan/` → Cerca: **Riepilogo referral** scarica un CSV con, per ogni promotore, biglietti validi e incasso in euro; **Scarica elenco CSV** ha in più le colonne referral e importo. La percentuale la calcoli sull'incasso (es. 10 % di 120,00 €).
5. Vendite fatte a mano da **Emetti**: compila promotore e importo totale pagato, per includerle nel riepilogo.

## Eliminare biglietti

In `/scan/` → Cerca: spunta uno o più biglietti nella prima colonna e premi **Elimina selezionati**. Compare sempre una finestra di conferma con l'elenco; l'eliminazione è definitiva (per biglietti già entrati la finestra lo segnala). Per un rimborso Stripe non serve eliminare: il biglietto si annulla da solo.

## Avviso nuove vendite in /scan/

Finché la pagina `/scan/` è aperta (anche in un'altra scheda), ogni 45 secondi controlla se ci sono nuovi biglietti venduti in automatico da Stripe. Se ci sono compare in alto una barra verde con i nomi e suona un beep; **OK** la chiude. Non avvisa per i biglietti emessi a mano. Il primo accesso da un nuovo dispositivo non mostra avvisi per il passato.

## Avviso problemi in /scan/ (barra rossa)

Con la pagina aperta, ogni 45 secondi `/scan/` controlla due cose e, se serve, mostra una barra **rossa** con beep (OK la chiude):
- errori del webhook: firma Stripe non valida (webhook_secret sbagliato), pagamento senza biglietti (link di pagamento non in `config.php` o email mancante), errore del server;
- biglietti validi creati da più di 5 minuti ma **non ancora inviati per email** (per esempio password SMTP errata): usa Cerca → Reinvia.

Limite: se Stripe non riesce nemmeno a raggiungere `stripe-webhook.php` (indirizzo sbagliato, reindirizzamento, sito fermo) il server non vede nulla e non può avvisare: in quel caso guarda in Stripe → Webhook → Event deliveries.
