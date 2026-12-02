package SOCGUI;

import org.eclipse.milo.opcua.sdk.client.OpcUaClient;
import org.eclipse.milo.opcua.sdk.client.api.config.OpcUaClientConfig;
import org.eclipse.milo.opcua.sdk.client.api.identity.UsernameProvider;
import org.eclipse.milo.opcua.stack.client.DiscoveryClient;
import org.eclipse.milo.opcua.stack.core.security.SecurityPolicy;
import org.eclipse.milo.opcua.stack.core.types.builtin.DataValue;
import org.eclipse.milo.opcua.stack.core.types.builtin.LocalizedText;
import org.eclipse.milo.opcua.stack.core.types.builtin.NodeId;
import org.eclipse.milo.opcua.stack.core.types.enumerated.TimestampsToReturn;
import org.eclipse.milo.opcua.stack.core.types.structured.EndpointDescription;
import org.eclipse.milo.opcua.stack.core.util.SelfSignedCertificateBuilder;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Properties;

public class SecureClient {

    private static final String APP_URI = "urn:example:milo:secure-client";
    private static final char[] KS_PASSWORD = "changeit".toCharArray();
    private static final long RETRY_MS = 10_000;
    private static final long POLL_MS = 60_000;

    // Impostazioni lette da "config.properties" accanto al jar (non versionato: contiene le password).
    private static Properties cfg = new Properties();

    private static String cfg(String key, String def) {
        return cfg.getProperty(key, def);
    }

    /** Fermata richiesta dalla GUI. */
    private static volatile boolean running = true;

    public static void stop() {
        running = false;
    }

    public static void run() throws Exception {
        running = true;

        File cfgFile = new File("config.properties");
        if (cfgFile.exists()) {
            try (FileInputStream in = new FileInputStream(cfgFile)) {
                cfg.load(in);
            }
            System.out.println("Configurazione letta da " + cfgFile.getAbsolutePath());
        }

        if (!cfgFile.exists()) {
            throw new Exception("Manca config.properties accanto al jar (vedi config.properties.example): "
                + "servono opc.user, opc.password, db.user, db.password.");
        }

        String endpointUrl = cfg("opc.url", "opc.tcp://192.168.10.60:4840");
        String opcUser = cfg("opc.user", "");
        String opcPass = cfg("opc.password", "");
        String dbUrl = cfg("db.url", "jdbc:mysql://localhost:3306/opc");
        String dbUser = cfg("db.user", "");
        String dbPass = cfg("db.password", "");

        KeyPair keyPair;
        X509Certificate certificate;
        {
            Object[] kc = loadOrCreateCertificate();
            keyPair = (KeyPair) kc[0];
            certificate = (X509Certificate) kc[1];
        }

        NodeId[] nodeIds = new NodeId[5];
        for (int i = 0; i < 5; i++) {
            nodeIds[i] = new NodeId(6,
                "Arp.Plc.Eclr/HighToLow1.udtReceived.DatamuxTCP.arrValues[" + (i + 1) + "].Ea_demand");
        }

        OpcUaClient client = null;
        Connection dbConn = null;
        PreparedStatement insertStmt = null;

        try {
            while (running) {
                try {
                    // --- (ri)connessione OPC UA se necessario ---
                    if (client == null) {
                        client = connectOpc(endpointUrl, opcUser, opcPass, keyPair, certificate);
                    }
                    // --- (ri)connessione DB se necessario ---
                    if (dbConn == null || dbConn.isClosed() || !dbConn.isValid(3)) {
                        closeQuietly(insertStmt);
                        closeQuietly(dbConn);
                        dbConn = DriverManager.getConnection(dbUrl, dbUser, dbPass);
                        insertStmt = dbConn.prepareStatement(
                            "INSERT INTO letture (valore, valore2, valore3, valore4, valore5, data_ora) "
                                + "VALUES (?, ?, ?, ?, ?, ?)");
                        System.out.println("Connesso al database");
                    }

                    float[] valori = new float[5];
                    for (int i = 0; i < 5; i++) {
                        DataValue value = client.readValue(0, TimestampsToReturn.Both, nodeIds[i]).get();
                        Object raw = value.getValue().getValue();
                        if (raw instanceof Number) {
                            valori[i] = ((Number) raw).floatValue();
                        } else {
                            System.out.println("Nodo " + (i + 1) + ": tipo non numerico -> " + raw);
                            valori[i] = 0.0f;
                        }
                    }

                    LocalDateTime now = LocalDateTime.now().withSecond(0).withNano(0);
                    String dataOra = now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));

                    for (int i = 0; i < 5; i++) {
                        insertStmt.setFloat(i + 1, valori[i]);
                    }
                    insertStmt.setString(6, dataOra);
                    insertStmt.executeUpdate();

                    System.out.println("Inseriti: " + valori[0] + ", " + valori[1] + ", " + valori[2]
                        + ", " + valori[3] + ", " + valori[4] + " alle " + dataOra);

                    sleep(POLL_MS);

                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                } catch (Exception e) {
                    System.out.println("Errore: " + rootMessage(e) + " - nuovo tentativo tra "
                        + (RETRY_MS / 1000) + " s");
                    // Forza la riconnessione al prossimo giro
                    disconnectQuietly(client);
                    client = null;
                    closeQuietly(insertStmt);
                    closeQuietly(dbConn);
                    insertStmt = null;
                    dbConn = null;
                    try {
                        sleep(RETRY_MS);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        } finally {
            disconnectQuietly(client);
            closeQuietly(insertStmt);
            closeQuietly(dbConn);
            System.out.println("Client fermato");
        }
    }

    private static OpcUaClient connectOpc(String endpointUrl, String user, String pass,
                                          KeyPair keyPair, X509Certificate certificate) throws Exception {
        System.out.println("Ricerca endpoint su " + endpointUrl + " ...");
        List<EndpointDescription> endpoints = DiscoveryClient.getEndpoints(endpointUrl).get();

        EndpointDescription found = endpoints.stream()
            .filter(e -> e.getSecurityPolicyUri().equals(SecurityPolicy.Basic256Sha256.getUri())
                && e.getSecurityMode().name().equals("Sign")
                && e.getUserIdentityTokens() != null
                && e.getUserIdentityTokens().length > 0
                && e.getUserIdentityTokens()[0].getTokenType().name().equals("UserName"))
            .findFirst()
            .orElseThrow(() -> new Exception("Nessun endpoint compatibile trovato."));

        // Il server puo' annunciare un hostname/IP diverso da quello raggiungibile:
        // forziamo host e porta dell'URL originale.
        java.net.URI u = java.net.URI.create(endpointUrl);
        EndpointDescription endpoint = new EndpointDescription(
            endpointUrl,
            found.getServer(),
            found.getServerCertificate(),
            found.getSecurityMode(),
            found.getSecurityPolicyUri(),
            found.getUserIdentityTokens(),
            found.getTransportProfileUri(),
            found.getSecurityLevel());

        OpcUaClientConfig config = OpcUaClientConfig.builder()
            .setApplicationName(LocalizedText.english("Milo Secure Client"))
            .setApplicationUri(APP_URI)
            .setCertificate(certificate)
            .setKeyPair(keyPair)
            .setEndpoint(endpoint)
            .setIdentityProvider(new UsernameProvider(user, pass))
            .build();

        OpcUaClient client = OpcUaClient.create(config);
        client.connect().get();
        System.out.println("Connesso a: " + endpoint.getEndpointUrl() + " (" + u.getHost() + ")");
        return client;
    }

    /**
     * Carica chiave e certificato da security/client.pfx; se non esistono li crea.
     * Cosi' il certificato resta lo stesso ad ogni avvio e il PLC non deve
     * riapprovarlo ogni volta.
     * Restituisce {KeyPair, X509Certificate}.
     */
    private static Object[] loadOrCreateCertificate() throws Exception {
        File dir = new File("security");
        if (!dir.exists() && !dir.mkdirs()) {
            throw new Exception("Impossibile creare la directory security.");
        }
        File pfx = new File(dir, "client.pfx");
        KeyStore ks = KeyStore.getInstance("PKCS12");

        if (pfx.exists()) {
            try (FileInputStream in = new FileInputStream(pfx)) {
                ks.load(in, KS_PASSWORD);
            }
            PrivateKey key = (PrivateKey) ks.getKey("client", KS_PASSWORD);
            X509Certificate cert = (X509Certificate) ks.getCertificate("client");
            if (key != null && cert != null) {
                System.out.println("Certificato client caricato da " + pfx.getAbsolutePath());
                return new Object[]{new KeyPair(cert.getPublicKey(), key), cert};
            }
        }

        KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        KeyPair keyPair = gen.generateKeyPair();
        X509Certificate certificate = new SelfSignedCertificateBuilder(keyPair)
            .setCommonName("Milo Secure Client")
            .setOrganization("example")
            .setOrganizationalUnit("dev")
            .setLocalityName("Luxembourg")
            .setStateName("LU")
            .setCountryCode("LU")
            .setApplicationUri(APP_URI)
            .addDnsName("epcappempro")
            .addIpAddress("192.168.10.60")
            .build();

        ks.load(null, null);
        ks.setKeyEntry("client", keyPair.getPrivate(), KS_PASSWORD,
            new java.security.cert.Certificate[]{certificate});
        try (FileOutputStream out = new FileOutputStream(pfx)) {
            ks.store(out, KS_PASSWORD);
        }
        System.out.println("Nuovo certificato client creato in " + pfx.getAbsolutePath()
            + " - al primo collegamento va approvato (trusted) sul PLC.");
        return new Object[]{keyPair, certificate};
    }

    /** Sleep interrompibile: esce subito se stop() viene chiamato. */
    private static void sleep(long ms) throws InterruptedException {
        long end = System.currentTimeMillis() + ms;
        while (running && System.currentTimeMillis() < end) {
            Thread.sleep(500);
        }
    }

    private static String rootMessage(Throwable t) {
        while (t.getCause() != null) {
            t = t.getCause();
        }
        return t.getClass().getSimpleName() + ": " + t.getMessage();
    }

    private static void disconnectQuietly(OpcUaClient c) {
        if (c != null) {
            try {
                c.disconnect().get();
            } catch (Exception ignored) {
            }
        }
    }

    private static void closeQuietly(AutoCloseable c) {
        if (c != null) {
            try {
                c.close();
            } catch (Exception ignored) {
            }
        }
    }
}
