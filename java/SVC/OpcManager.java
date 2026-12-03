/*
 * Class: OpcManager
 * VERSION: V2.02
 * DATE: 2026-12-03
 * Modifications:
 * - V2.01: chiude il client OPC creato se connect() fallisce (connessioni orfane verso KEPServerEX).
 * - V2.01: backoff di 10 secondi tra tentativi di riconnessione falliti.
 * - V2.02: discovery eseguita una sola volta (endpoint in cache) e annullata se va in timeout.
 * - Aggiunto writeValueFast() per i comandi operatore critici.
 * - La scrittura FAST usa il client OPC gia connesso e parte immediatamente.
 * - Timeout conferma scrittura FAST limitato a 1 secondo.
 * - Nessun retry/reconnect sincrono sul percorso FAST: evita blocchi da 5-20 secondi.
 * - Il normale meccanismo read/reconnect resta invariato per compatibilita con le altre HMI.
 */
package SVC;

import org.eclipse.milo.opcua.sdk.client.OpcUaClient;
import org.eclipse.milo.opcua.sdk.client.api.config.OpcUaClientConfig;
import org.eclipse.milo.opcua.sdk.client.api.config.OpcUaClientConfigBuilder;
import org.eclipse.milo.opcua.sdk.client.api.identity.UsernameProvider;
import org.eclipse.milo.opcua.stack.client.DiscoveryClient;
import org.eclipse.milo.opcua.stack.core.AttributeId;
import org.eclipse.milo.opcua.stack.core.security.SecurityPolicy;
import org.eclipse.milo.opcua.stack.core.types.builtin.DataValue;
import org.eclipse.milo.opcua.stack.core.types.builtin.LocalizedText;
import org.eclipse.milo.opcua.stack.core.types.builtin.NodeId;
import org.eclipse.milo.opcua.stack.core.types.builtin.StatusCode;
import org.eclipse.milo.opcua.stack.core.types.enumerated.TimestampsToReturn;
import org.eclipse.milo.opcua.stack.core.types.structured.EndpointDescription;
import org.eclipse.milo.opcua.stack.core.types.structured.ReadRequest;
import org.eclipse.milo.opcua.stack.core.types.structured.ReadResponse;
import org.eclipse.milo.opcua.stack.core.types.structured.ReadValueId;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class OpcManager {

    // Versione file: OPCMANAGER_READVALUE_FIX_V2026_06_03_01

    private static final String KEP_URL = "opc.tcp://10.0.0.28:49320";
    private static final String USER = "opcua";
    private static final String PASS = "opcuaopcuaopcua";

    private static final Object LOCK = new Object();

    private static final long DISCOVERY_TIMEOUT_SECONDS = 5;
    private static final long CONNECT_TIMEOUT_SECONDS = 8;
    private static final long IO_TIMEOUT_SECONDS = 5;
    private static final long FAST_WRITE_TIMEOUT_MILLISECONDS = 1000;
    private static final int MAX_IO_ATTEMPTS = 2;
    private static final long RECONNECT_BACKOFF_SECONDS = 10;

    // Accesso solo sotto LOCK. 0 = nessun fallimento recente.
    private static long lastReconnectFailureNanos = 0;

    // Accesso solo sotto LOCK. Endpoint scoperto al primo collegamento riuscito alla discovery.
    private static EndpointDescription cachedEndpoint = null;

    private static volatile OpcUaClient client;
    private static volatile boolean connected = false;

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(OpcManager::disconnect, "opc-shutdown-hook"));
    }

    private OpcManager() {
    }

    public static OpcUaClient getClient(String requestedAppName, String requestedAppUri) throws Exception {
        synchronized (LOCK) {
            ensureConnectedLocked(requestedAppName, requestedAppUri);
            return client;
        }
    }

    public static List<DataValue> readValues(
            String requestedAppName,
            String requestedAppUri,
            List<NodeId> nodes
    ) throws Exception {
        return executeWithReconnect(requestedAppName, requestedAppUri,
                c -> c.readValues(0, TimestampsToReturn.Both, nodes).get(IO_TIMEOUT_SECONDS, TimeUnit.SECONDS));
    }

    public static DataValue readValue(
            String requestedAppName,
            String requestedAppUri,
            NodeId nodeId
    ) throws Exception {
        if (nodeId == null) {
            throw new IllegalArgumentException("nodeId non puo essere null");
        }

        List<DataValue> values = readValues(
                requestedAppName,
                requestedAppUri,
                Arrays.asList(nodeId)
        );

        if (values == null || values.isEmpty()) {
            throw new IllegalStateException("Nessun valore letto da " + nodeId.toParseableString());
        }

        return values.get(0);
    }


    public static List<DataValue> readAttributes(
            String requestedAppName,
            String requestedAppUri,
            List<NodeId> nodes,
            List<AttributeId> attrs
    ) throws Exception {
        if (nodes == null || attrs == null || nodes.size() != attrs.size()) {
            throw new IllegalArgumentException("nodes e attrs devono essere non null e della stessa dimensione");
        }

        return executeWithReconnect(requestedAppName, requestedAppUri, c -> {
            ReadValueId[] readValueIds = new ReadValueId[nodes.size()];
            for (int i = 0; i < nodes.size(); i++) {
                readValueIds[i] = new ReadValueId(
                        nodes.get(i),
                        attrs.get(i).uid(),
                        null,
                        null
                );
            }

            ReadRequest request = new ReadRequest(
                    null,
                    0.0,
                    TimestampsToReturn.Both,
                    readValueIds
            );

            ReadResponse response = (ReadResponse) c.getStackClient()
                    .sendRequest(request)
                    .get(IO_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            return Arrays.asList(response.getResults());
        });
    }

    public static StatusCode writeValue(
            String requestedAppName,
            String requestedAppUri,
            NodeId nodeId,
            DataValue value
    ) throws Exception {
        return executeWithReconnect(requestedAppName, requestedAppUri,
                c -> c.writeValue(nodeId, value).get(IO_TIMEOUT_SECONDS, TimeUnit.SECONDS));
    }

    /**
     * Percorso di scrittura a bassa latenza per i comandi operatore.
     * Usa la sessione OPC gia attiva e NON esegue retry/reconnect sincroni,
     * che sul percorso normale possono introdurre diversi secondi di attesa.
     *
     * Se la sessione non e disponibile la scrittura fallisce subito, senza attendere reconnect.
     * Con sessione attiva, la conferma della singola write non puo bloccare oltre 1 secondo.
     */
    public static StatusCode writeValueFast(
            String requestedAppName,
            String requestedAppUri,
            NodeId nodeId,
            DataValue value
    ) throws Exception {
        if (nodeId == null) {
            throw new IllegalArgumentException("nodeId non puo essere null");
        }
        if (value == null) {
            throw new IllegalArgumentException("value non puo essere null");
        }

        final OpcUaClient current;
        synchronized (LOCK) {
            if (client == null || !connected) {
                throw new IllegalStateException("Client OPC non connesso: scrittura FAST annullata");
            }
            current = client;
        }

        try {
            StatusCode status = current.writeValue(nodeId, value)
                    .get(FAST_WRITE_TIMEOUT_MILLISECONDS, TimeUnit.MILLISECONDS);
            if (status != null && status.isGood()) {
                synchronized (LOCK) {
                    if (current == client) {
                        connected = true;
                    }
                }
            }
            return status;
        } catch (TimeoutException ex) {
            // Non forziamo una riconnessione bloccante qui: il comando e gia stato inviato.
            // Il normale ciclo di lettura gestira l'eventuale recovery della connessione.
            throw new RuntimeException("Timeout conferma scrittura OPC FAST (1 secondo)", ex);
        } catch (ExecutionException ex) {
            Exception cause = unwrapException(ex);
            markDisconnectedIfCurrent(current);
            throw cause;
        }
    }

    public static boolean isConnected() {
        return client != null && connected;
    }

    public static void disconnect() {
        OpcUaClient toDisconnect;
        synchronized (LOCK) {
            toDisconnect = client;
            client = null;
            connected = false;
        }

        if (toDisconnect != null) {
            try {
                toDisconnect.disconnect().get(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    private interface OpcCall<T> {
        T call(OpcUaClient client) throws Exception;
    }

    private static <T> T executeWithReconnect(
            String requestedAppName,
            String requestedAppUri,
            OpcCall<T> action
    ) throws Exception {
        Exception last = null;

        for (int attempt = 1; attempt <= MAX_IO_ATTEMPTS; attempt++) {
            OpcUaClient current = getClient(requestedAppName, requestedAppUri);

            try {
                T result = action.call(current);
                synchronized (LOCK) {
                    if (current == client) {
                        connected = true;
                    }
                }
                return result;
            } catch (Exception ex) {
                last = unwrapException(ex);
                markDisconnectedIfCurrent(current);
                forceReconnect(requestedAppName, requestedAppUri, current);
            }
        }

        throw last != null ? last : new RuntimeException("Errore OPC sconosciuto");
    }

    private static Exception unwrapException(Exception ex) {
        if (ex instanceof ExecutionException && ex.getCause() instanceof Exception) {
            return (Exception) ex.getCause();
        }
        if (ex instanceof TimeoutException) {
            return new RuntimeException("Timeout operazione OPC", ex);
        }
        return ex;
    }

    private static void markDisconnectedIfCurrent(OpcUaClient current) {
        synchronized (LOCK) {
            if (current == client) {
                connected = false;
            }
        }
    }

    private static void ensureConnectedLocked(String requestedAppName, String requestedAppUri) throws Exception {
        if (client != null && connected) {
            return;
        }
        reconnectLocked(requestedAppName, requestedAppUri);
    }

    private static void forceReconnect(String requestedAppName, String requestedAppUri, OpcUaClient expectedCurrent) throws Exception {
        synchronized (LOCK) {
            if (client != expectedCurrent && client != null && connected) {
                return;
            }
            reconnectLocked(requestedAppName, requestedAppUri);
        }
    }

    private static void reconnectLocked(String requestedAppName, String requestedAppUri) throws Exception {
        OpcUaClient oldClient = client;
        client = null;
        connected = false;

        closeQuietly(oldClient);

        // Backoff: se l'ultimo tentativo e fallito da poco non martelliamo il server
        // e non teniamo il LOCK per 5-13 secondi a ogni ciclo.
        long sinceFailure = System.nanoTime() - lastReconnectFailureNanos;
        if (lastReconnectFailureNanos != 0 && sinceFailure < TimeUnit.SECONDS.toNanos(RECONNECT_BACKOFF_SECONDS)) {
            throw new IllegalStateException("Riconnessione OPC in pausa dopo errore recente (backoff "
                    + RECONNECT_BACKOFF_SECONDS + "s)");
        }

        try {
            connectNewClientLocked(requestedAppName, requestedAppUri);
            lastReconnectFailureNanos = 0;
        } catch (Exception ex) {
            lastReconnectFailureNanos = System.nanoTime();
            throw ex;
        }
    }

    private static void connectNewClientLocked(String requestedAppName, String requestedAppUri) throws Exception {
        String effectiveAppName = (requestedAppName != null && !requestedAppName.isBlank())
                ? requestedAppName
                : "MONDO GUI";
        String effectiveAppUri = (requestedAppUri != null && !requestedAppUri.isBlank())
                ? requestedAppUri
                : "urn:mondo:gui";

        // La discovery si fa una sola volta: l'endpoint (SecurityPolicy None) e statico.
        // Cosi un server lento non riceve una nuova connessione di discovery a ogni retry.
        EndpointDescription endpoint = cachedEndpoint;
        if (endpoint == null) {
            endpoint = selectNoneEndpoint(KEP_URL);
            cachedEndpoint = endpoint;
        }

        OpcUaClientConfigBuilder cfg = new OpcUaClientConfigBuilder();
        cfg.setApplicationName(LocalizedText.english(effectiveAppName));
        cfg.setApplicationUri(effectiveAppUri);
        cfg.setEndpoint(endpoint);
        cfg.setIdentityProvider(new UsernameProvider(USER, PASS));

        OpcUaClientConfig config = cfg.build();
        OpcUaClient newClient = OpcUaClient.create(config);
        try {
            newClient.connect().get(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (Exception ex) {
            // Il client creato ma non connesso va chiuso, altrimenti restano aperti
            // socket e thread Netty (connessioni orfane verso KEPServerEX).
            closeQuietly(newClient);
            throw ex;
        }

        client = newClient;
        connected = true;
    }

    private static void closeQuietly(OpcUaClient toClose) {
        if (toClose == null) {
            return;
        }
        try {
            toClose.disconnect().get(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (Exception ignored) {
        }
    }

    private static EndpointDescription selectNoneEndpoint(String endpointUrl) throws Exception {
        CompletableFuture<List<EndpointDescription>> discovery = DiscoveryClient.getEndpoints(endpointUrl);
        List<EndpointDescription> endpoints;
        try {
            endpoints = discovery.get(DISCOVERY_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (Exception ex) {
            // Annulla la richiesta in corso: senza cancel() la connessione di discovery
            // resterebbe aperta verso KEPServerEX anche dopo il timeout.
            discovery.cancel(true);
            throw ex;
        }

        for (EndpointDescription endpoint : endpoints) {
            if (SecurityPolicy.None.getUri().equals(endpoint.getSecurityPolicyUri())) {
                return endpoint;
            }
        }

        throw new RuntimeException("Endpoint SecurityPolicy None non trovato");
    }
}
