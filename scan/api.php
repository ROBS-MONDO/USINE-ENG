<?php
// API della pagina di scansione (solo staff, con login)
require_once __DIR__ . '/../ticket/lib/tickets.php';

header('Content-Type: application/json; charset=utf-8');
header('Cache-Control: no-store');

$https = (!empty($_SERVER['HTTPS']) && $_SERVER['HTTPS'] !== 'off') || (($_SERVER['HTTP_X_FORWARDED_PROTO'] ?? '') === 'https');
session_name('lfscan');
session_set_cookie_params(['lifetime' => 0, 'path' => '/scan/', 'secure' => $https, 'httponly' => true, 'samesite' => 'Strict']);
session_start();

function reply($data, $code = 200) { http_response_code($code); echo json_encode($data, JSON_UNESCAPED_UNICODE); exit; }

$action = $_GET['action'] ?? $_POST['action'] ?? '';
$isPost = $_SERVER['REQUEST_METHOD'] === 'POST';

// Le richieste che modificano dati devono arrivare dal nostro JavaScript
if ($isPost && (($_SERVER['HTTP_X_REQUESTED_WITH'] ?? '') !== 'lf-scan')) { reply(['error' => 'forbidden'], 403); }

// Login con limite di tentativi per IP (8 ogni 15 minuti)
if ($action === 'login' && $isPost) {
    $ip = $_SERVER['REMOTE_ADDR'] ?? 'x';
    $file = sys_get_temp_dir() . '/lf_login_' . md5($ip);
    $hits = is_file($file) ? array_filter(array_map('intval', (array)@file($file, FILE_IGNORE_NEW_LINES)), function ($t) { return $t > time() - 900; }) : [];
    if (count($hits) >= 8) { reply(['error' => 'too_many'], 429); }
    $hash = cfg()['scan']['password_hash'] ?? '';
    $pw = (string)($_POST['password'] ?? '');
    if ($hash !== '' && password_verify($pw, $hash)) {
        session_regenerate_id(true);
        $_SESSION['staff'] = true;
        @unlink($file);
        reply(['ok' => true]);
    }
    $hits[] = time();
    @file_put_contents($file, implode("\n", $hits), LOCK_EX);
    usleep(600000);
    reply(['error' => 'bad_password'], 401);
}
if ($action === 'logout' && $isPost) { $_SESSION = []; session_destroy(); reply(['ok' => true]); }
if ($action === 'me') { reply(['staff' => !empty($_SESSION['staff'])]); }

if (empty($_SESSION['staff'])) { reply(['error' => 'login_required'], 401); }

function csv_cell($v) {
    $v = (string)$v;
    if ($v !== '' && strpos("=+-@\t\r", $v[0]) !== false) { $v = "'" . $v; } // protezione da formule nei fogli di calcolo
    return '"' . str_replace('"', '""', $v) . '"';
}

try {
    $pdo = db();

    if ($action === 'checkin' && $isPost) {
        $code = strtoupper(trim((string)($_POST['code'] ?? '')));
        if (!preg_match('/^[A-Z0-9]{2,8}-P\d{4,}-[0-9A-F]{6}$/', $code)) { reply(['result' => 'invalid']); }
        $who = 'staff';
        $st = $pdo->prepare("UPDATE tickets SET checked_in_at=?, checked_in_by=? WHERE code=? AND status='valid' AND checked_in_at IS NULL");
        $st->execute([now(), $who, $code]);
        $row = $pdo->prepare('SELECT code, holder_name, email, status, checked_in_at, seq, stripe_session_id FROM tickets WHERE code=?');
        $row->execute([$code]);
        $t = $row->fetch();
        if (!$t) { reply(['result' => 'invalid']); }
        $cnt = $pdo->prepare('SELECT COUNT(*) FROM tickets WHERE stripe_session_id=?');
        $cnt->execute([$t['stripe_session_id']]);
        $info = ['code' => $t['code'], 'name' => $t['holder_name'], 'seq' => (int)$t['seq'], 'of' => (int)$cnt->fetchColumn()];
        if ($st->rowCount() === 1) { reply(['result' => 'ok'] + $info); }
        if ($t['status'] !== 'valid') { reply(['result' => 'cancelled'] + $info); }
        reply(['result' => 'used', 'at' => $t['checked_in_at']] + $info);
    }

    if ($action === 'stats') {
        $r = $pdo->query("SELECT COUNT(*) AS total, SUM(checked_in_at IS NOT NULL) AS inside FROM tickets WHERE status='valid'")->fetch();
        reply(['total' => (int)$r['total'], 'inside' => (int)($r['inside'] ?? 0)]);
    }

    // Eliminazione definitiva di uno o piu' biglietti (la conferma e' chiesta nella pagina)
    if ($action === 'delete' && $isPost) {
        $codes = [];
        foreach (preg_split('/[\s,]+/', strtoupper((string)($_POST['codes'] ?? ''))) as $c) {
            if (preg_match('/^[A-Z0-9]{2,8}-P\d{4,}-[0-9A-F]{6}$/', $c)) { $codes[$c] = true; }
        }
        $codes = array_slice(array_keys($codes), 0, 100);
        if (!$codes) { reply(['error' => 'bad_input'], 400); }
        $in = implode(',', array_fill(0, count($codes), '?'));
        $st = $pdo->prepare("DELETE FROM tickets WHERE code IN ($in)");
        $st->execute($codes);
        log_line('scan: eliminati ' . $st->rowCount() . ' biglietti: ' . implode(' ', $codes));
        reply(['ok' => true, 'deleted' => $st->rowCount()]);
    }

    // Nuovi biglietti venduti (automatici, non quelli emessi a mano) dopo un certo id: per l'avviso nella pagina
    if ($action === 'recent') {
        $since = max(0, (int)($_GET['since'] ?? 0));
        $max = (int)$pdo->query('SELECT COALESCE(MAX(id),0) FROM tickets')->fetchColumn();
        $st = $pdo->prepare("SELECT id, holder_name, email, created_at FROM tickets WHERE id > ? AND code IS NOT NULL AND status='valid' AND stripe_session_id NOT LIKE 'manual\\_%' ORDER BY id LIMIT 50");
        $st->execute([$since]);
        reply(['max' => $max, 'items' => $st->fetchAll()]);
    }

    // Avvisi di problemi nel sistema biglietti: righe scritte dal webhook + biglietti non ancora inviati per email
    if ($action === 'alerts') {
        $since = trim((string)($_GET['since'] ?? ''));
        if (!preg_match('/^\d{4}-\d\d-\d\d \d\d:\d\d:\d\d$/', $since)) { $since = date('Y-m-d H:i:s', time() - 3 * 86400); }
        $items = [];
        $f = __DIR__ . '/../ticket/logs/alerts.log';
        if (is_file($f)) {
            foreach (array_slice(file($f, FILE_IGNORE_NEW_LINES | FILE_SKIP_EMPTY_LINES) ?: [], -100) as $line) {
                $kv = explode('|', $line, 2);
                if (count($kv) === 2 && $kv[0] > $since) { $items[] = ['ts' => $kv[0], 'msg' => $kv[1]]; }
            }
        }
        $st = $pdo->prepare("SELECT COUNT(*) FROM tickets WHERE status='valid' AND code IS NOT NULL AND emailed_at IS NULL AND created_at < ?");
        $st->execute([date('Y-m-d H:i:s', time() - 300)]);
        reply(['items' => array_slice($items, -5), 'unsent' => (int)$st->fetchColumn()]);
    }

    // Elenco completo dei biglietti (per la tabella nella pagina Cerca)
    if ($action === 'list') {
        $ref = tk_has_referral_cols();
        $rows = $pdo->query('SELECT code, holder_name, email, status, created_at, emailed_at, checked_in_at' . ($ref ? ', referrer, amount_cents' : '') . ' FROM tickets WHERE code IS NOT NULL ORDER BY id DESC LIMIT 5000')->fetchAll();
        reply(['items' => $rows, 'ref' => $ref]);
    }

    if ($action === 'search') {
        $q = trim((string)($_GET['q'] ?? ''));
        if (mb_strlen($q, 'UTF-8') < 2) { reply(['items' => []]); }
        $like = '%' . str_replace(['\\', '%', '_'], ['\\\\', '\\%', '\\_'], $q) . '%';
        $st = $pdo->prepare("SELECT code, holder_name, email, status, checked_in_at FROM tickets WHERE code IS NOT NULL AND (holder_name LIKE ? OR email LIKE ? OR code LIKE ?) ORDER BY holder_name LIMIT 25");
        $st->execute([$like, $like, $like]);
        reply(['items' => $st->fetchAll()]);
    }

    if ($action === 'resend' && $isPost) {
        $code = strtoupper(trim((string)($_POST['code'] ?? '')));
        $st = $pdo->prepare('SELECT stripe_session_id FROM tickets WHERE code=?');
        $st->execute([$code]);
        $sid = $st->fetchColumn();
        if (!$sid) { reply(['error' => 'not_found'], 404); }
        tk_send_for_session($sid, false);
        reply(['ok' => true]);
    }

    if ($action === 'issue' && $isPost) {
        $name = trim((string)($_POST['name'] ?? ''));
        $email = trim((string)($_POST['email'] ?? ''));
        $qty = (int)($_POST['qty'] ?? 1);
        $ref = tk_clean_ref($_POST['referrer'] ?? '');
        $amt = trim((string)($_POST['amount'] ?? ''));
        $perTicket = ($amt !== '' && is_numeric(str_replace(',', '.', $amt))) ? (int)round(((float)str_replace(',', '.', $amt)) * 100 / max(1, $qty)) : null;
        $names = array_slice(array_map(function ($x) { return mb_substr(trim($x), 0, 120, 'UTF-8'); }, preg_split('/\r?\n/', (string)($_POST['names'] ?? ''))), 0, 10);
        if ($name === '' || mb_strlen($name, 'UTF-8') > 120 || !filter_var($email, FILTER_VALIDATE_EMAIL) || $qty < 1 || $qty > 10) { reply(['error' => 'bad_input'], 400); }
        $sid = 'manual_' . bin2hex(random_bytes(6));
        $ids = tk_create_for_session($sid, null, $name, $email, $qty, $names, $ref, $perTicket);
        $sent = false;
        if (($_POST['send'] ?? '1') === '1') {
            try { tk_send_for_session($sid, true); $sent = true; } catch (Throwable $e) { log_line('issue send: ' . $e->getMessage()); }
        }
        $st = $pdo->prepare('SELECT code, holder_name FROM tickets WHERE stripe_session_id=? ORDER BY seq');
        $st->execute([$sid]);
        reply(['ok' => true, 'sent' => $sent, 'tickets' => $st->fetchAll()]);
    }

    if ($action === 'ticket') {
        $code = strtoupper(trim((string)($_GET['code'] ?? '')));
        $st = $pdo->prepare("SELECT holder_name, code FROM tickets WHERE code=? AND status='valid'");
        $st->execute([$code]);
        $r = $st->fetch();
        if (!$r) { reply(['error' => 'not_found'], 404); }
        require_once __DIR__ . '/../ticket/lib/ticket_image.php';
        header('Content-Type: image/png');
        header('Content-Disposition: attachment; filename="' . $r['code'] . '.png"');
        echo ticket_png($r['holder_name'], $r['code'], cfg()['event']);
        exit;
    }

    if ($action === 'export') {
        header('Content-Type: text/csv; charset=utf-8');
        header('Content-Disposition: attachment; filename="biglietti-' . date('Ymd-His') . '.csv"');
        echo "\xEF\xBB\xBF";
        $ref = tk_has_referral_cols();
        echo "codice,nome,email,stato,creato,email_inviata,ingresso" . ($ref ? ",referral,importo_eur" : "") . "\n";
        foreach ($pdo->query('SELECT * FROM tickets ORDER BY id') as $r) {
            $cells = [$r['code'], $r['holder_name'], $r['email'], $r['status'], $r['created_at'], $r['emailed_at'], $r['checked_in_at']];
            if ($ref) { $cells[] = $r['referrer']; $cells[] = $r['amount_cents'] !== null ? number_format($r['amount_cents'] / 100, 2, '.', '') : ''; }
            echo implode(',', array_map('csv_cell', $cells)) . "\n";
        }
        exit;
    }

    // Riepilogo per promotore (solo biglietti validi, cioe' non rimborsati): quantita' e incasso
    if ($action === 'referrals') {
        if (!tk_has_referral_cols()) { reply(['error' => 'server_error'], 500); }
        header('Content-Type: text/csv; charset=utf-8');
        header('Content-Disposition: attachment; filename="referral-' . date('Ymd-His') . '.csv"');
        echo "\xEF\xBB\xBF";
        echo "referral,biglietti,incasso_eur\n";
        foreach ($pdo->query("SELECT referrer, COUNT(*) AS n, COALESCE(SUM(amount_cents),0) AS tot FROM tickets WHERE status='valid' AND referrer IS NOT NULL GROUP BY referrer ORDER BY tot DESC") as $r) {
            echo implode(',', array_map('csv_cell', [$r['referrer'], $r['n'], number_format($r['tot'] / 100, 2, '.', '')])) . "\n";
        }
        exit;
    }

    reply(['error' => 'bad_action'], 400);
} catch (Throwable $e) {
    log_line('scan: ' . get_class($e) . ' ' . $e->getMessage());
    reply(['error' => 'server_error'], 500);
}
