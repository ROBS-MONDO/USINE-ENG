<?php
// Riceve gli eventi di Stripe: dopo il pagamento del biglietto crea i biglietti con QR e li invia per email.
require_once __DIR__ . '/ticket/lib/tickets.php';

header('Content-Type: text/plain; charset=utf-8');

function out($code, $msg = '') { http_response_code($code); echo $msg; exit; }

if ($_SERVER['REQUEST_METHOD'] !== 'POST') { out(405); }

$payload = file_get_contents('php://input');
$sigHeader = $_SERVER['HTTP_STRIPE_SIGNATURE'] ?? '';

try {
    $cfg = cfg();
} catch (Throwable $e) {
    log_line('Webhook: configurazione non leggibile (' . $e->getMessage() . ')', true);
    out(500);
}
$secret = $cfg['stripe']['webhook_secret'] ?? '';
if ($secret === '') { log_line('Webhook: webhook_secret non impostato in config.php', true); out(500); }

// Verifica della firma Stripe (HMAC-SHA256 su "timestamp.payload", tolleranza 5 minuti)
$ts = null; $sigs = [];
foreach (explode(',', $sigHeader) as $part) {
    $kv = explode('=', trim($part), 2);
    if (count($kv) !== 2) { continue; }
    if ($kv[0] === 't') { $ts = $kv[1]; }
    if ($kv[0] === 'v1') { $sigs[] = $kv[1]; }
}
if ($ts === null || !$sigs || abs(time() - (int)$ts) > 300) { log_line('firma assente o scaduta', $sigHeader !== ''); out(400, 'bad signature'); }
$expected = hash_hmac('sha256', $ts . '.' . $payload, $secret);
$ok = false;
foreach ($sigs as $s) { if (hash_equals($expected, $s)) { $ok = true; } }
if (!$ok) { log_line('Webhook: firma Stripe non valida, controlla webhook_secret in config.php', true); out(400, 'bad signature'); }

$event = json_decode($payload, true);
if (!is_array($event) || empty($event['type'])) { out(400); }
$type = $event['type'];
$obj = $event['data']['object'] ?? [];

try {
    if ($type === 'checkout.session.completed' || $type === 'checkout.session.async_payment_succeeded') {
        if (($obj['payment_status'] ?? '') !== 'paid') { out(200, 'not paid yet'); }
        // Payment Link dei biglietti: ognuno indica quanti biglietti vale un acquisto (es. formato 1+1 = 2) e il suo prezzo
        $links = $cfg['stripe']['payment_links'] ?? [];
        if (!$links && !empty($cfg['stripe']['payment_link_id'])) {     // vecchia configurazione: un solo link, un biglietto
            $links = [$cfg['stripe']['payment_link_id'] => ['tickets' => 1, 'price_cents' => (int)($cfg['stripe']['ticket_price_cents'] ?? 3000)]];
        }
        $linkId = (string)($obj['payment_link'] ?? '');
        if ($linkId === '' || !isset($links[$linkId])) { log_line('Pagamento senza biglietti: link non in config.php (' . ($linkId !== '' ? $linkId : 'vuoto') . '), sessione ' . ($obj['id'] ?? '?'), true); out(200, 'other product'); }
        $perUnit = max(1, (int)($links[$linkId]['tickets'] ?? 1));

        $sessionId = (string)$obj['id'];
        $email = trim((string)($obj['customer_details']['email'] ?? $obj['customer_email'] ?? ''));
        if (!filter_var($email, FILTER_VALIDATE_EMAIL)) { log_line("Pagamento senza biglietti: email del cliente mancante, sessione $sessionId", true); out(200, 'no email'); }
        $name = tk_clean_name($obj['customer_details']['name'] ?? '');

        // Quantita': dall'API Stripe se c'e' la chiave, altrimenti dall'importo pagato
        $price = max(1, (int)($links[$linkId]['price_cents'] ?? 3000));
        $qty = 0;
        $apiKey = $cfg['stripe']['api_key'] ?? '';
        if ($apiKey !== '') {
            $ctx = stream_context_create(['http' => ['method' => 'GET', 'header' => "Authorization: Bearer $apiKey\r\n", 'timeout' => 10, 'ignore_errors' => true]]);
            $res = @file_get_contents('https://api.stripe.com/v1/checkout/sessions/' . rawurlencode($sessionId) . '/line_items?limit=10', false, $ctx);
            $j = $res ? json_decode($res, true) : null;
            foreach (($j['data'] ?? []) as $li) { $qty += (int)($li['quantity'] ?? 0); }
        }
        if ($qty < 1) { $qty = intdiv((int)($obj['amount_total'] ?? 0), $price); }
        $qty = max(1, min(20, max(1, $qty) * $perUnit));   // acquisti x biglietti per acquisto

        $lock = db()->query("SELECT GET_LOCK(" . db()->quote('lf_' . substr(md5($sessionId), 0, 20)) . ", 20)")->fetchColumn();
        $ref = tk_clean_ref($obj['client_reference_id'] ?? '');
        $perTicket = ((int)($obj['amount_total'] ?? 0)) > 0 ? intdiv((int)$obj['amount_total'], $qty) : null;
        tk_create_for_session($sessionId, (string)($obj['payment_intent'] ?? ''), $name, $email, $qty, [], $ref, $perTicket);
        tk_send_for_session($sessionId, true);
        log_line("session $sessionId: $qty biglietti");
        out(200, 'ok');
    }

    if ($type === 'charge.refunded') {
        // rimborso totale: annulla i biglietti collegati
        if (!empty($obj['refunded']) && !empty($obj['payment_intent'])) {
            $n = tk_cancel_by_payment_intent((string)$obj['payment_intent']);
            log_line('rimborso ' . $obj['payment_intent'] . ": $n biglietti annullati");
        }
        out(200, 'ok');
    }

    out(200, 'ignored');
} catch (Throwable $e) {
    log_line('Webhook: errore del server (' . get_class($e) . ': ' . $e->getMessage() . ')', true);
    out(500, 'error'); // Stripe riprova piu' volte
}
