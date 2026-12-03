

import SVC.ActiveDirectorySetup;
import SVC.DBBamburyReader;
import SVC.DBMifuneReader;
import SVC.OpcManager;

import org.eclipse.milo.opcua.stack.core.types.builtin.DataValue;
import org.eclipse.milo.opcua.stack.core.types.builtin.NodeId;
import org.eclipse.milo.opcua.stack.core.types.builtin.unsigned.UShort;

import java.sql.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

public final class RecipePLCMonitorService {

    // v15.0 - fix compatibilita' legacy MIFUNE: non sincronizzare RecipeUID.
    private static final String SERVICE_VERSION = "v15.0";

    private static final String APP_NAME = "RecipeLoaderMifune";
    private static final String APP_URI  = "urn:mondolux:recipeloader:mifune";
    private static final int NS = 2;

    private static final String LIVE_PREFIX = "Banbury 2.PLC3.R";
    private static final int LIVE_BASE_REG = 4500;
    private static final int LIVE_STEP_STRIDE = 20;
    private static final int LIVE_PARAM_STRIDE = 2;

    private static final int PARAMS = 10;
    private static final int MAX_STEPS = 20;

    private static final String MIFUNE_DB_URL =
            "jdbc:sqlserver://MIFUNE;instanceName=SQLEXPRESS;databaseName=Mondo;encrypt=false";
    private static final String MIFUNE_DB_USER = "MondoUser";
    private static final String MIFUNE_DB_PASS = "mondo";

    private static final String BAMBURY_DB_URL =
            "jdbc:sqlserver://srv-bambury:1433;"
                    + "databaseName=Mondo;"
                    + "encrypt=true;"
                    + "trustServerCertificate=true;"
                    + "sslProtocol=TLSv1.2;"
                    + "loginTimeout=5";
    private static final String BAMBURY_DB_USER = "mondouser";
    private static final String BAMBURY_DB_PASS = "Mond0Acc3ss";

    private static final long POLL_SECONDS = 15;

    // ID della ricetta realmente richiesta dall'operatore. Viene usato solo come
    // criterio di spareggio quando piu ricette hanno lo stesso identico match PLC.
    // Percorso di rete condiviso (non locale): MondoLuxRecipesJava e questo servizio
    // possono girare su PC diversi, quindi un percorso C:\ locale non viene mai letto
    // dall'altro processo e lo spareggio fallisce silenziosamente.
    private static final Path REQUESTED_RECIPE_FILE = Paths.get(
            "\\\\neo\\x-service\\banbury\\recette",
            "requested_recipe_id.properties"
    );
    private static volatile Integer requestedRecipeId = null;

    // Sincronizza periodicamente i valori ricetta da SRV-BAMBURY verso MIFUNE.
    // SRV-BAMBURY e' la sorgente master; MIFUNE viene corretto se diverso.
    // MIFUNE resta allineato solo per gli altri programmi che lo leggono ancora,
    // in attesa della loro dismissione.
    private static final boolean SYNC_BAMBURY_TO_MIFUNE_ENABLED = true;


    private static final Path LOG_FILE = Paths.get(
            "C:\\_tools\\Banbury2",
            "RecipePLCMonitorService.log"
    );

    private static final DateTimeFormatter LOG_TS_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final RecipePLCMonitorService INSTANCE = new RecipePLCMonitorService();

    private final AtomicBoolean running = new AtomicBoolean(false);
    private ScheduledExecutorService scheduler;

    private final Map<Integer, RecipeSample> dbRecipes = new LinkedHashMap<>();

    private RecipePLCMonitorService() {
    }

    public static void startService() {
        INSTANCE.start();
    }

    public static void stopService() {
        INSTANCE.stop();
    }

    public static boolean isRunning() {
        return INSTANCE.running.get();
    }

    /**
     * Registra l'ID realmente scelto dall'operatore prima del DOWNLOAD.
     * Il file rende disponibile l'informazione anche se il monitor gira in un
     * processo Java differente dal programma che esegue il download.
     */
    public static void registerRequestedRecipe(int recipeId) {
        if (recipeId <= 0) {
            return;
        }

        requestedRecipeId = recipeId;

        try {
            Path parent = REQUESTED_RECIPE_FILE.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }

            Properties properties = new Properties();
            properties.setProperty("recipeId", String.valueOf(recipeId));
            properties.setProperty("requestedAt", LocalDateTime.now().toString());

            try (java.io.Writer writer = Files.newBufferedWriter(
                    REQUESTED_RECIPE_FILE,
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE)) {
                properties.store(writer, "Ricetta realmente richiesta dall'operatore");
            }

            log("Ricetta richiesta registrata: " + recipeId);
        } catch (Exception ex) {
            log("Impossibile registrare ricetta richiesta " + recipeId + ": " + ex.getMessage());
        }
    }

    private static Integer readRequestedRecipeId() {
        Integer memoryValue = requestedRecipeId;

        try {
            if (!Files.exists(REQUESTED_RECIPE_FILE)) {
                return memoryValue;
            }

            Properties properties = new Properties();
            try (java.io.Reader reader = Files.newBufferedReader(REQUESTED_RECIPE_FILE, StandardCharsets.UTF_8)) {
                properties.load(reader);
            }

            String value = properties.getProperty("recipeId", "").trim();
            if (!value.isEmpty()) {
                int parsed = Integer.parseInt(value);
                if (parsed > 0) {
                    requestedRecipeId = parsed;
                    return parsed;
                }
            }
        } catch (Exception ex) {
            log("Impossibile leggere la ricetta richiesta: " + ex.getMessage());
        }

        return memoryValue;
    }

    private void start() {
        log("startService() chiamato.");

        if (!running.compareAndSet(false, true)) {
            log("Servizio gia avviato.");
            return;
        }

        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "RecipePLCMonitorService");
            t.setDaemon(true);
            return t;
        });

        log("Scheduler creato. Primo ciclo immediato.");

        scheduler.scheduleWithFixedDelay(() -> {
            try {
                pollOnceWithSqlLock();
            } catch (Exception ex) {
                log("ERRORE CICLO: " + ex.getClass().getName() + " - " + ex.getMessage());
                ex.printStackTrace();
            }
        }, 0, POLL_SECONDS, TimeUnit.SECONDS);
    }

    private void stop() {
        running.set(false);

        if (scheduler != null) {
            scheduler.shutdownNow();
            scheduler = null;
        }

        log("Servizio fermato.");
    }

    /**
     * Questo metodo usa sp_getapplock su entrambi i database.
     * Ordine lock fisso: prima MIFUNE, poi SRV-BAMBURY.
     * Se SRV-BAMBURY e' gia bloccato da un altro programma, il ciclo non scrive
     * nemmeno su MIFUNE, cosi le due tabelle dbo.RecipePLC restano allineate.
     */
    private void pollOnceWithSqlLock() throws Exception {
        log("Ciclo iniziato.");

        Class.forName("com.microsoft.sqlserver.jdbc.SQLServerDriver");

        try (Connection mifuneConn = DriverManager.getConnection(MIFUNE_DB_URL, MIFUNE_DB_USER, MIFUNE_DB_PASS)) {

            if (!tryAcquireSqlLock(mifuneConn, "MIFUNE")) {
                log("Lock SQL MIFUNE non acquisito: altra istanza attiva. Salto ciclo.");
                return;
            }

            log("Lock SQL MIFUNE acquisito.");

            ensureTableExists(mifuneConn);
            log("Tabella RecipePLC verificata su MIFUNE.");

            loadRecipesFromDb(mifuneConn);
            log("Ricette DB caricate da MIFUNE.dbo.RecipesSteps: " + dbRecipes.size());

            if (dbRecipes.isEmpty()) {
                log("Nessuna ricetta caricata da dbo.RecipesSteps. Salto ciclo.");
                return;
            }

            RecipeMatch best = findClosestRecipeFromLive();

            if (best == null) {
                log("Nessuna ricetta trovata.");
                return;
            }

            log("Ricetta piu vicina: " + best.sample.code
                    + " - " + best.sample.description
                    + " | match=" + best.exactMatches
                    + "/" + (MAX_STEPS * PARAMS)
                    + " | diff=" + best.totalDifference);

            try (Connection bamburyConn = DriverManager.getConnection(BAMBURY_DB_URL, BAMBURY_DB_USER, BAMBURY_DB_PASS)) {

                if (!tryAcquireSqlLock(bamburyConn, "SRV-BAMBURY")) {
                    log("Lock SQL SRV-BAMBURY non acquisito: altra istanza/scrittura attiva. Nessuna scrittura eseguita.");
                    return;
                }

                log("Lock SQL SRV-BAMBURY acquisito.");

                if (SYNC_BAMBURY_TO_MIFUNE_ENABLED) {
                    SyncResult syncResult = syncRecipesStepsFromBamburyToMifune(bamburyConn, mifuneConn);
                    log("SYNC SRV-BAMBURY -> MIFUNE completato: letti="
                            + syncResult.rowsRead
                            + ", aggiornati="
                            + syncResult.rowsUpdated
                            + ", inseriti="
                            + syncResult.rowsInserted
                            + ", invariati="
                            + syncResult.rowsUnchanged
                            + ", descrizioni="
                            + syncResult.descriptionsUpdated
                            + ", errori="
                            + syncResult.rowsError);
                }

                ensureTableExists(bamburyConn);
                log("Tabella RecipePLC verificata su SRV-BAMBURY.");

                LastRecipeInfo lastMifuneRecipe = readLastRecipeInfoFromRecipePLC(mifuneConn);
                LastRecipeInfo lastBamburyRecipe = readLastRecipeInfoFromRecipePLC(bamburyConn);

                boolean writeMifune = shouldWriteRecipe(lastMifuneRecipe, best);
                boolean writeBambury = shouldWriteRecipe(lastBamburyRecipe, best);
                boolean updateMifuneDiagnostics = shouldUpdateRecipeDiagnostics(lastMifuneRecipe, best);
                boolean updateBamburyDiagnostics = shouldUpdateRecipeDiagnostics(lastBamburyRecipe, best);

                if (!writeMifune && !writeBambury && !updateMifuneDiagnostics && !updateBamburyDiagnostics) {
                    touchMonitorHeartbeat(bamburyConn);
                    log("Nessuna scrittura: MIFUNE e SRV-BAMBURY gia allineati su ricetta "
                            + best.sample.code
                            + " con descrizione e diagnostica aggiornate"
                            + " | version=" + SERVICE_VERSION);
                    return;
                }

                LocalDateTime writeTime = LocalDateTime.now();

                if (writeMifune) {
                    insertRecipePLC(mifuneConn, best, writeTime, "MIFUNE");
                    log("SCRITTURA RecipePLC OK su MIFUNE: ricetta=" + best.sample.code
                            + writeReason(lastMifuneRecipe, best));
                } else if (updateMifuneDiagnostics) {
                    updateCurrentRecipeDiagnostics(mifuneConn, best, "MIFUNE");
                } else {
                    log("MIFUNE gia aggiornato: nessuna scrittura necessaria.");
                }

                if (writeBambury) {
                    insertRecipePLC(bamburyConn, best, writeTime, "SRV-BAMBURY");
                    log("SCRITTURA RecipePLC OK su SRV-BAMBURY: ricetta=" + best.sample.code
                            + writeReason(lastBamburyRecipe, best));
                } else if (updateBamburyDiagnostics) {
                    updateCurrentRecipeDiagnostics(bamburyConn, best, "SRV-BAMBURY");
                } else {
                    log("SRV-BAMBURY gia aggiornato: nessuna scrittura necessaria.");
                }
                touchMonitorHeartbeat(bamburyConn);
            }
        }
        // chiudendo le Connection vengono rilasciati automaticamente i lock SQL Session
    }

    /** Heartbeat separato dalla timeline: non crea righe ricetta artificiali. */
    private void touchMonitorHeartbeat(Connection conn) throws SQLException {
        String sql = "IF OBJECT_ID('dbo.RecipePLCMonitorHeartbeat', 'U') IS NULL "
                + "CREATE TABLE dbo.RecipePLCMonitorHeartbeat (Id INT NOT NULL PRIMARY KEY, "
                + "LastSeen DATETIME2(0) NOT NULL); "
                + "UPDATE dbo.RecipePLCMonitorHeartbeat SET LastSeen=SYSDATETIME() WHERE Id=1; "
                + "IF @@ROWCOUNT=0 INSERT INTO dbo.RecipePLCMonitorHeartbeat(Id,LastSeen) "
                + "VALUES (1,SYSDATETIME());";
        try (Statement st = conn.createStatement()) {
            st.execute(sql);
        }
    }

    private boolean tryAcquireSqlLock(Connection conn, String serverName) throws SQLException {
        String sql =
                "DECLARE @result INT; " +
                "EXEC @result = sp_getapplock " +
                " @Resource = 'RecipePLCMonitorService', " +
                " @LockMode = 'Exclusive', " +
                " @LockOwner = 'Session', " +
                " @LockTimeout = 0; " +
                "SELECT @result AS LockResult;";

        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(sql)) {

            if (rs.next()) {
                int result = rs.getInt("LockResult");
                log("Risultato sp_getapplock " + serverName + "=" + result);
                return result >= 0;
            }
        }

        return false;
    }

    private boolean shouldWriteRecipe(LastRecipeInfo lastDbRecipe, RecipeMatch best) {
        if (lastDbRecipe == null) {
            return true;
        }

        // RecipePLC e' usata dal grafico come timeline storica.
        // Si inserisce una nuova riga SOLO quando cambia ricetta o descrizione.
        // MatchEsatti e DifferenzaTotale vengono aggiornati IN PLACE sulla riga corrente
        // con updateCurrentRecipeDiagnostics(...), per non creare spam nella timeline.
        if (lastDbRecipe.ricetta != best.sample.code) {
            return true;
        }

        return !Objects.equals(
                normalizeText(lastDbRecipe.descrizione),
                normalizeText(best.sample.description)
        );
    }

    private boolean shouldUpdateRecipeDiagnostics(LastRecipeInfo lastDbRecipe, RecipeMatch best) {
        if (lastDbRecipe == null) {
            return false;
        }

        if (lastDbRecipe.ricetta != best.sample.code) {
            return false;
        }

        if (!Objects.equals(normalizeText(lastDbRecipe.descrizione), normalizeText(best.sample.description))) {
            return false;
        }

        return lastDbRecipe.matchEsatti != best.exactMatches
                || lastDbRecipe.differenzaTotale != best.totalDifference;
    }

    private void updateCurrentRecipeDiagnostics(Connection conn, RecipeMatch best, String serverName) throws SQLException {
        String sql =
                "UPDATE dbo.RecipePLC " +
                "SET MatchEsatti=?, DifferenzaTotale=? " +
                "WHERE ID = (SELECT TOP 1 ID FROM dbo.RecipePLC ORDER BY DataOra DESC, ID DESC) " +
                "AND Ricetta=?";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, best.exactMatches);
            ps.setLong(2, best.totalDifference);
            ps.setInt(3, best.sample.code);

            int updated = ps.executeUpdate();
            log("UPDATE diagnostica RecipePLC su " + serverName
                    + ": righe=" + updated
                    + ", ricetta=" + best.sample.code
                    + ", match=" + best.exactMatches + "/" + (MAX_STEPS * PARAMS)
                    + ", diff=" + best.totalDifference
                    + ", version=" + SERVICE_VERSION);
        }
    }

    private String writeReason(LastRecipeInfo lastDbRecipe, RecipeMatch best) {
        if (lastDbRecipe == null) {
            return " | PRIMA LETTURA DB";
        }

        if (lastDbRecipe.ricetta != best.sample.code) {
            return " | CAMBIO RICETTA";
        }

        if (!Objects.equals(normalizeText(lastDbRecipe.descrizione), normalizeText(best.sample.description))) {
            return " | AGGIORNO DESCRIZIONE";
        }

        return "";
    }

    private void ensureTableExists(Connection conn) throws Exception {
        String sql =
                "IF OBJECT_ID('dbo.RecipePLC', 'U') IS NULL " +
                "BEGIN " +
                " CREATE TABLE dbo.RecipePLC ( " +
                "   ID INT IDENTITY(1,1) NOT NULL PRIMARY KEY, " +
                "   DataOra DATETIME2(0) NOT NULL CONSTRAINT DF_RecipePLC_DataOra DEFAULT SYSDATETIME(), " +
                "   Ricetta INT NOT NULL, " +
                "   Descrizione NVARCHAR(255) NULL, " +
                "   MatchEsatti INT NULL, " +
                "   DifferenzaTotale BIGINT NULL " +
                " ); " +
                " CREATE INDEX IX_RecipePLC_DataOra ON dbo.RecipePLC(DataOra DESC); " +
                "END";

        try (Statement st = conn.createStatement()) {
            st.execute(sql);
        }
    }

    private LastRecipeInfo readLastRecipeInfoFromRecipePLC(Connection conn) throws SQLException {
        String sql = "SELECT TOP 1 Ricetta, Descrizione, MatchEsatti, DifferenzaTotale "
                + "FROM dbo.RecipePLC ORDER BY DataOra DESC, ID DESC";

        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            if (rs.next()) {
                int value = rs.getInt("Ricetta");
                if (!rs.wasNull()) {
                    int matchEsatti = rs.getInt("MatchEsatti");
                    if (rs.wasNull()) {
                        matchEsatti = -1;
                    }

                    long differenzaTotale = rs.getLong("DifferenzaTotale");
                    if (rs.wasNull()) {
                        differenzaTotale = Long.MIN_VALUE;
                    }

                    return new LastRecipeInfo(
                            value,
                            rs.getString("Descrizione"),
                            matchEsatti,
                            differenzaTotale
                    );
                }
            }
        }

        return null;
    }

    private void insertRecipePLC(Connection conn, RecipeMatch match, LocalDateTime writeTime, String serverName) throws Exception {
        if (isIdentityColumn(conn, "dbo", "RecipePLC", "ID")) {
            String sql =
                    "INSERT INTO dbo.RecipePLC " +
                    "(DataOra, Ricetta, Descrizione, MatchEsatti, DifferenzaTotale) " +
                    "VALUES (?, ?, ?, ?, ?)";

            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setTimestamp(1, Timestamp.valueOf(writeTime));
                ps.setInt(2, match.sample.code);
                ps.setString(3, match.sample.description);
                ps.setInt(4, match.exactMatches);
                ps.setLong(5, match.totalDifference);
                ps.executeUpdate();
            }

            log("Insert RecipePLC su " + serverName + " senza ID esplicito: colonna ID identity.");
            return;
        }

        int nextId = readNextRecipePLCId(conn);

        String sql =
                "INSERT INTO dbo.RecipePLC " +
                "(ID, DataOra, Ricetta, Descrizione, MatchEsatti, DifferenzaTotale) " +
                "VALUES (?, ?, ?, ?, ?, ?)";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, nextId);
            ps.setTimestamp(2, Timestamp.valueOf(writeTime));
            ps.setInt(3, match.sample.code);
            ps.setString(4, match.sample.description);
            ps.setInt(5, match.exactMatches);
            ps.setLong(6, match.totalDifference);
            ps.executeUpdate();
        }

        log("Insert RecipePLC su " + serverName + " con ID esplicito=" + nextId + " per tabella senza identity.");
    }

    private boolean isIdentityColumn(Connection conn, String schemaName, String tableName, String columnName) throws SQLException {
        String sql =
                "SELECT COLUMNPROPERTY(OBJECT_ID(?), ?, 'IsIdentity') AS IsIdentity";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, schemaName + "." + tableName);
            ps.setString(2, columnName);

            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt("IsIdentity") == 1;
                }
            }
        }

        return false;
    }

    private int readNextRecipePLCId(Connection conn) throws SQLException {
        String sql = "SELECT ISNULL(MAX(ID), 0) + 1 AS NextID FROM dbo.RecipePLC WITH (UPDLOCK, HOLDLOCK)";

        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                return rs.getInt("NextID");
            }
        }

        return 1;
    }


    /**
     * Sincronizza dbo.RecipesSteps da SRV-BAMBURY verso MIFUNE.
     * Aggiorna solo le righe diverse; se una riga manca in MIFUNE prova a inserirla.
     */
    /**
     * v15 - Clone completo SRV-BAMBURY -> MIFUNE per dbo.Recipes e dbo.RecipesSteps.
     *
     * Direzione invertita rispetto alla v12: SRV-BAMBURY e' ora il DB principale
     * (e' quello che MondoLuxRecipesJava legge/scrive per editing e download).
     * MIFUNE e' il DB legacy in via di dismissione, mantenuto allineato solo per
     * gli altri programmi che lo leggono ancora.
     *
     * Logica:
     * - SRV-BAMBURY e' la sorgente master.
     * - Per ogni Id ricetta confronta dbo.Recipes + tutti i relativi dbo.RecipesSteps.
     * - Se sono identici, non tocca MIFUNE.
     * - Se manca o e' diverso, cancella da MIFUNE e reinserisce i dati SRV-BAMBURY.
     * - Se una ricetta esiste su MIFUNE ma non esiste piu su SRV-BAMBURY, la cancella.
     *
     * Nota: la classe resta RecipePLCMonitorService; solo il nome file puo essere versionato.
     */
    private SyncResult syncRecipesStepsFromBamburyToMifune(Connection bamburyConn, Connection mifuneConn) throws Exception {
        SyncResult result = new SyncResult();

        TableSchema recipesSchema = readTableSchema(bamburyConn, "dbo", "Recipes");
        TableSchema stepsSchema = readTableSchema(bamburyConn, "dbo", "RecipesSteps");

        Map<Integer, DbRow> bamburyRecipes = readRowsByIntKey(bamburyConn, recipesSchema, "Id", null);
        Map<Integer, DbRow> mifuneRecipes = readRowsByIntKey(mifuneConn, recipesSchema, "Id", null);

        Map<Integer, List<DbRow>> bamburyStepsByRecipe = readStepRowsByRecipeId(bamburyConn, stepsSchema);
        Map<Integer, List<DbRow>> mifuneStepsByRecipe = readStepRowsByRecipeId(mifuneConn, stepsSchema);

        result.rowsRead = bamburyRecipes.size();

        Set<Integer> allRecipeIds = new TreeSet<>();
        allRecipeIds.addAll(bamburyRecipes.keySet());
        allRecipeIds.addAll(mifuneRecipes.keySet());
        allRecipeIds.addAll(bamburyStepsByRecipe.keySet());
        allRecipeIds.addAll(mifuneStepsByRecipe.keySet());

        List<Integer> recipeIdsToDelete = new ArrayList<>();
        List<Integer> recipeIdsToInsert = new ArrayList<>();

        for (Integer id : allRecipeIds) {
            DbRow bamburyRecipe = bamburyRecipes.get(id);
            DbRow mifuneRecipe = mifuneRecipes.get(id);
            List<DbRow> bamburySteps = sortedRowsByKey(bamburyStepsByRecipe.get(id), "Passo");
            List<DbRow> mifuneSteps = sortedRowsByKey(mifuneStepsByRecipe.get(id), "Passo");

            boolean existsOnBambury = bamburyRecipe != null;
            boolean existsOnMifune = mifuneRecipe != null || !mifuneSteps.isEmpty();

            if (!existsOnBambury) {
                if (existsOnMifune) {
                    recipeIdsToDelete.add(id);
                    result.rowsUpdated++;
                    log("SYNC DELETE extra MIFUNE: Id=" + id + " non esiste su SRV-BAMBURY");
                }
                continue;
            }

            boolean sameRecipe = bamburyRecipe.equalsByValues(mifuneRecipe);
            boolean sameSteps = rowsEqualByValues(bamburySteps, mifuneSteps);

            if (sameRecipe && sameSteps) {
                result.rowsUnchanged++;
            } else {
                if (existsOnMifune) {
                    recipeIdsToDelete.add(id);
                    result.rowsUpdated++;
                } else {
                    result.rowsInserted++;
                }
                recipeIdsToInsert.add(id);
                log("SYNC REPLACE MIFUNE: Id=" + id
                        + ", recipeUguale=" + sameRecipe
                        + ", stepsUguali=" + sameSteps
                        + ", stepsBambury=" + bamburySteps.size()
                        + ", stepsMifune=" + mifuneSteps.size());
            }
        }

        boolean oldAutoCommit = mifuneConn.getAutoCommit();
        mifuneConn.setAutoCommit(false);

        try {
            deleteRecipeRows(mifuneConn, recipeIdsToDelete, "MIFUNE");

            for (Integer id : recipeIdsToInsert) {
                DbRow recipe = bamburyRecipes.get(id);
                if (recipe != null) {
                    insertRow(mifuneConn, recipesSchema, recipe);
                }
            }

            for (Integer id : recipeIdsToInsert) {
                List<DbRow> steps = sortedRowsByKey(bamburyStepsByRecipe.get(id), "Passo");
                for (DbRow step : steps) {
                    insertRow(mifuneConn, stepsSchema, step);
                    result.descriptionsUpdated++; // usato come contatore steps reinseriti
                }
            }

            mifuneConn.commit();

            log("SYNC CLONE COMPLETO v15 SRV-BAMBURY -> MIFUNE: ricetteBambury=" + bamburyRecipes.size()
                    + ", idsEliminati=" + recipeIdsToDelete.size()
                    + ", idsInseriti=" + recipeIdsToInsert.size()
                    + ", idsInvariati=" + result.rowsUnchanged
                    + ", stepsReinseriti=" + result.descriptionsUpdated);

            return result;
        } catch (Exception ex) {
            try {
                mifuneConn.rollback();
            } catch (Exception rollbackEx) {
                log("SYNC rollback fallito: " + rollbackEx.getMessage());
            }
            throw ex;
        } finally {
            try {
                mifuneConn.setAutoCommit(oldAutoCommit);
            } catch (Exception ignored) {
            }
        }
    }

    private void deleteRecipeRows(Connection conn, List<Integer> ids, String targetServerName) throws SQLException {
        if (ids == null || ids.isEmpty()) {
            return;
        }

        try (PreparedStatement deleteSteps = conn.prepareStatement("DELETE FROM dbo.RecipesSteps WHERE Id=?");
             PreparedStatement deleteRecipes = conn.prepareStatement("DELETE FROM dbo.Recipes WHERE Id=?")) {
            for (Integer id : ids) {
                deleteSteps.setInt(1, id);
                int stepsDeleted = deleteSteps.executeUpdate();

                deleteRecipes.setInt(1, id);
                int recipesDeleted = deleteRecipes.executeUpdate();

                log("SYNC DELETE " + targetServerName + ": Id=" + id
                        + ", RecipesSteps=" + stepsDeleted
                        + ", Recipes=" + recipesDeleted);
            }
        }
    }

    private TableSchema readTableSchema(Connection conn, String schemaName, String tableName) throws SQLException {
        String sql =
                "SELECT c.name AS ColumnName, " +
                "       COLUMNPROPERTY(c.object_id, c.name, 'IsIdentity') AS IsIdentity " +
                "FROM sys.columns c " +
                "JOIN sys.objects o ON o.object_id = c.object_id " +
                "JOIN sys.schemas s ON s.schema_id = o.schema_id " +
                "JOIN sys.types t ON t.user_type_id = c.user_type_id " +
                "WHERE s.name=? AND o.name=? " +
                "  AND c.is_computed=0 " +
                "  AND t.name NOT IN ('timestamp', 'rowversion') " +
                "ORDER BY c.column_id";

        List<String> columns = new ArrayList<>();
        boolean hasIdentity = false;

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, schemaName);
            ps.setString(2, tableName);

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String columnName = rs.getString("ColumnName");
                    // MIFUNE e' un clone legacy: RecipeUID e' esclusivo del master
                    // SRV-BAMBURY. NON leggerlo, confrontarlo o scriverlo nel clone.
                    // Il filtro vale solo per dbo.Recipes, non per le altre tabelle.
                    if ("Recipes".equalsIgnoreCase(tableName)
                            && "RecipeUID".equalsIgnoreCase(columnName)) {
                        continue;
                    }
                    columns.add(columnName);
                    if (rs.getInt("IsIdentity") == 1) {
                        hasIdentity = true;
                    }
                }
            }
        }

        if (columns.isEmpty()) {
            throw new SQLException("Schema tabella non trovato: " + schemaName + "." + tableName);
        }

        return new TableSchema(schemaName, tableName, columns, hasIdentity);
    }

    private Map<Integer, DbRow> readRowsByIntKey(Connection conn, TableSchema schema, String keyColumn, String whereSql) throws SQLException {
        Map<Integer, DbRow> rows = new LinkedHashMap<>();
        String sql = "SELECT " + schema.columnListSql() + " FROM " + schema.fullNameSql()
                + (whereSql == null || whereSql.trim().isEmpty() ? "" : " WHERE " + whereSql)
                + " ORDER BY " + bracket(keyColumn);

        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                DbRow row = readDbRow(rs, schema);
                rows.put(safeInt(row.values.get(normalizeColumnName(keyColumn))), row);
            }
        }

        return rows;
    }

    private Map<Integer, List<DbRow>> readStepRowsByRecipeId(Connection conn, TableSchema schema) throws SQLException {
        Map<Integer, List<DbRow>> rows = new LinkedHashMap<>();
        String sql = "SELECT " + schema.columnListSql() + " FROM " + schema.fullNameSql()
                + " ORDER BY [Id], [Passo]";

        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                DbRow row = readDbRow(rs, schema);
                int id = safeInt(row.values.get(normalizeColumnName("Id")));
                rows.computeIfAbsent(id, k -> new ArrayList<>()).add(row);
            }
        }

        return rows;
    }

    private DbRow readDbRow(ResultSet rs, TableSchema schema) throws SQLException {
        Map<String, Object> values = new LinkedHashMap<>();
        Map<String, Object> comparableValues = new LinkedHashMap<>();
        for (String column : schema.columns) {
            Object rawValue = rs.getObject(column);
            String normalizedColumn = normalizeColumnName(column);
            values.put(normalizedColumn, rawValue);
            comparableValues.put(normalizedColumn, canonicalDbValue(rawValue));
        }
        return new DbRow(values, comparableValues);
    }

    private Object canonicalDbValue(Object value) {
        if (value == null) return null;
        if (value instanceof java.math.BigDecimal) return ((java.math.BigDecimal) value).stripTrailingZeros();
        if (value instanceof java.sql.Timestamp) return ((java.sql.Timestamp) value).getTime();
        if (value instanceof java.sql.Date) return ((java.sql.Date) value).getTime();
        if (value instanceof java.sql.Time) return ((java.sql.Time) value).getTime();
        if (value instanceof byte[]) return Arrays.toString((byte[]) value);
        return value;
    }

    private List<DbRow> sortedRowsByKey(List<DbRow> input, String keyColumn) {
        List<DbRow> list = input == null ? new ArrayList<>() : new ArrayList<>(input);
        final String normalizedKey = normalizeColumnName(keyColumn);
        list.sort(Comparator.comparingInt(r -> safeInt(r.values.get(normalizedKey))));
        return list;
    }

    private boolean rowsEqualByValues(List<DbRow> a, List<DbRow> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            if (!a.get(i).equalsByValues(b.get(i))) {
                return false;
            }
        }
        return true;
    }

    private void insertRow(Connection conn, TableSchema schema, DbRow row) throws SQLException {
        String placeholders = String.join(", ", Collections.nCopies(schema.columns.size(), "?"));
        String sql = "INSERT INTO " + schema.fullNameSql()
                + " (" + schema.columnListSql() + ") VALUES (" + placeholders + ")";

        boolean identityInsertEnabled = false;
        try {
            if (schema.hasIdentity) {
                setIdentityInsert(conn, schema, true);
                identityInsertEnabled = true;
            }

            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                int idx = 1;
                for (String column : schema.columns) {
                    ps.setObject(idx++, row.values.get(normalizeColumnName(column)));
                }
                ps.executeUpdate();
            }
        } finally {
            if (identityInsertEnabled) {
                setIdentityInsert(conn, schema, false);
            }
        }
    }

    private void setIdentityInsert(Connection conn, TableSchema schema, boolean enabled) throws SQLException {
        try (Statement st = conn.createStatement()) {
            st.execute("SET IDENTITY_INSERT " + schema.fullNameSql() + " " + (enabled ? "ON" : "OFF"));
        }
    }

    private static String bracket(String name) {
        return "[" + name.replace("]", "]]") + "]";
    }

    private static String normalizeColumnName(String name) {
        return name == null ? "" : name.replace("_", "")
                .replace(" ", "")
                .replace("-", "")
                .toLowerCase(Locale.ROOT);
    }

    private void loadRecipesFromDb(Connection conn) throws Exception {
        Map<Integer, RecipeSample> loaded = new LinkedHashMap<>();

        String sql =
                "SELECT rs.*, r.Descrizione AS RecipeDescrizione " +
                "FROM dbo.RecipesSteps rs " +
                "LEFT JOIN dbo.Recipes r ON r.Id = rs.Id " +
                "ORDER BY rs.Id, rs.Passo";

        try (
                PreparedStatement ps = conn.prepareStatement(sql);
                ResultSet rs = ps.executeQuery()
        ) {
            ResultSetMetaData md = rs.getMetaData();
            ColumnMap cm = new ColumnMap(md);

            int recipeCol = cm.findRequired(CANDIDATE_RECIPE_CODE);
            int stepCol   = cm.findRequired(CANDIDATE_STEP);
            int descCol   = cm.findOptional(CANDIDATE_RECIPE_DESC);

            int[] paramCols = new int[PARAMS];
            paramCols[0] = cm.findRequired(CANDIDATE_P1);
            paramCols[1] = cm.findRequired(CANDIDATE_P2);
            paramCols[2] = cm.findRequired(CANDIDATE_P3);
            paramCols[3] = cm.findRequired(CANDIDATE_P4);
            paramCols[4] = cm.findRequired(CANDIDATE_P5);
            paramCols[5] = cm.findRequired(CANDIDATE_P6);
            paramCols[6] = cm.findRequired(CANDIDATE_P7);
            paramCols[7] = cm.findRequired(CANDIDATE_P8);
            paramCols[8] = cm.findRequired(CANDIDATE_P9);
            paramCols[9] = cm.findRequired(CANDIDATE_P10);

            while (rs.next()) {
                int recipeCode = safeInt(rs.getObject(recipeCol));
                int rawStep = safeInt(rs.getObject(stepCol));
                int stepIndex = normalizeStepIndex(rawStep);

                if (stepIndex < 0 || stepIndex >= MAX_STEPS) {
                    continue;
                }

                String rawDesc = descCol > 0 ? safeString(rs.getObject(descCol)) : null;
                String desc = rawDesc == null || rawDesc.trim().isEmpty()
                        ? "Ricetta " + recipeCode
                        : rawDesc;

                RecipeSample sample = loaded.computeIfAbsent(
                        recipeCode,
                        k -> new RecipeSample(recipeCode, desc)
                );

                for (int p = 0; p < PARAMS; p++) {
                    sample.steps[stepIndex][p] = safeInt(rs.getObject(paramCols[p]));
                }
            }
        }

        synchronized (dbRecipes) {
            dbRecipes.clear();
            dbRecipes.putAll(loaded);
        }
    }

    private RecipeMatch findClosestRecipeFromLive() throws Exception {
        int[][] liveData = readLiveMatrix();
        Integer preferredRecipeId = readRequestedRecipeId();

        RecipeMatch best = null;
        List<RecipeMatch> equivalentBestMatches = new ArrayList<>();

        synchronized (dbRecipes) {
            for (RecipeSample sample : dbRecipes.values()) {
                RecipeMatch current = compareRecipe(sample, liveData);

                if (current.isBetterThan(best)) {
                    best = current;
                    equivalentBestMatches.clear();
                    equivalentBestMatches.add(current);
                } else if (current.hasSameScore(best)) {
                    equivalentBestMatches.add(current);
                }
            }
        }

        if (best == null) {
            return null;
        }

        if (equivalentBestMatches.size() > 1) {
            StringBuilder ids = new StringBuilder();
            for (RecipeMatch match : equivalentBestMatches) {
                if (ids.length() > 0) ids.append(", ");
                ids.append(match.sample.code);
            }
            log("Ricette con match equivalente: [" + ids + "]"
                    + (preferredRecipeId == null ? "" : " | richiesta=" + preferredRecipeId));
        }

        if (preferredRecipeId != null) {
            for (RecipeMatch match : equivalentBestMatches) {
                if (match.sample.code == preferredRecipeId.intValue()) {
                    log("Spareggio match: selezionata la ricetta realmente richiesta "
                            + preferredRecipeId + " tra " + equivalentBestMatches.size() + " ricette equivalenti.");
                    return match;
                }
            }
        }

        return best;
    }

    private int[][] readLiveMatrix() throws Exception {
        List<NodeId> nodeIds = new ArrayList<>();
        List<int[]> meta = new ArrayList<>();

        for (int s = 0; s < MAX_STEPS; s++) {
            int liveBase = LIVE_BASE_REG + s * LIVE_STEP_STRIDE;

            for (int p = 0; p < PARAMS; p++) {
                int liveReg = liveBase + (p * LIVE_PARAM_STRIDE);

                nodeIds.add(new NodeId(NS, LIVE_PREFIX + liveReg));
                meta.add(new int[]{s, p});
            }
        }

        List<DataValue> results = OpcManager.readValues(APP_NAME, APP_URI, nodeIds);

        if (results == null || results.size() != nodeIds.size()) {
            throw new IllegalStateException("Lettura OPC non valida: richiesti "
                    + nodeIds.size()
                    + " tag, ricevuti "
                    + (results == null ? "null" : results.size()));
        }

        int[][] liveData = new int[MAX_STEPS][PARAMS];

        for (int i = 0; i < meta.size(); i++) {
            int[] m = meta.get(i);
            DataValue dv = results.get(i);
            Object raw = dv != null && dv.getValue() != null ? dv.getValue().getValue() : null;

            liveData[m[0]][m[1]] = toUInt16(raw);
        }

        return liveData;
    }

    private RecipeMatch compareRecipe(RecipeSample sample, int[][] liveData) {
        int exactMatches = 0;
        long totalDifference = 0;

        for (int s = 0; s < MAX_STEPS; s++) {
            for (int p = 0; p < PARAMS; p++) {
                int dbValue = sample.steps[s][p];
                int liveValue = liveData[s][p];

                if (dbValue == liveValue) {
                    exactMatches++;
                }

                totalDifference += Math.abs((long) dbValue - liveValue);
            }
        }

        return new RecipeMatch(sample, exactMatches, totalDifference);
    }

    private static int toUInt16(Object raw) {
        if (raw == null) return 0;
        if (raw instanceof UShort) return ((UShort) raw).intValue();
        if (raw instanceof Short) return ((Short) raw) & 0xFFFF;
        if (raw instanceof Integer) return ((Integer) raw) & 0xFFFF;
        if (raw instanceof Long) return (int) (((Long) raw) & 0xFFFFL);
        if (raw instanceof Boolean) return ((Boolean) raw) ? 1 : 0;
        if (raw instanceof Number) return ((Number) raw).intValue() & 0xFFFF;

        try {
            return Integer.parseInt(raw.toString().trim()) & 0xFFFF;
        } catch (Exception e) {
            return 0;
        }
    }

    private static int safeInt(Object o) {
        if (o == null) return 0;
        if (o instanceof Number) return ((Number) o).intValue();

        try {
            return Integer.parseInt(o.toString().trim());
        } catch (Exception e) {
            return 0;
        }
    }

    private static String safeString(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    private static int normalizeStepIndex(int rawStep) {
        if (rawStep >= 1 && rawStep <= 20) return rawStep - 1;
        if (rawStep >= 0 && rawStep < 20) return rawStep;
        return -1;
    }

    private static synchronized void log(String message) {
        String line = LocalDateTime.now().format(LOG_TS_FORMAT) + " | " + message;
        System.out.println(line);

        try {
            Files.createDirectories(LOG_FILE.getParent());
            Files.write(
                    LOG_FILE,
                    Collections.singletonList(line),
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND
            );
        } catch (Exception ignored) {
        }
    }

    private static String normalizeText(String value) {
        return value == null ? "" : value.trim();
    }


    private static class TableSchema {
        final String schemaName;
        final String tableName;
        final List<String> columns;
        final boolean hasIdentity;

        TableSchema(String schemaName, String tableName, List<String> columns, boolean hasIdentity) {
            this.schemaName = schemaName;
            this.tableName = tableName;
            this.columns = new ArrayList<>(columns);
            this.hasIdentity = hasIdentity;
        }

        String fullNameSql() {
            return bracket(schemaName) + "." + bracket(tableName);
        }

        String columnListSql() {
            List<String> escaped = new ArrayList<>();
            for (String column : columns) {
                escaped.add(bracket(column));
            }
            return String.join(", ", escaped);
        }
    }

    private static class DbRow {
        final Map<String, Object> values;
        final Map<String, Object> comparableValues;

        DbRow(Map<String, Object> values, Map<String, Object> comparableValues) {
            this.values = new LinkedHashMap<>(values);
            this.comparableValues = new LinkedHashMap<>(comparableValues);
        }

        boolean equalsByValues(DbRow other) {
            return other != null && Objects.equals(this.comparableValues, other.comparableValues);
        }
    }

    private static class SyncResult {
        int rowsRead;
        int rowsUpdated;
        int rowsInserted;
        int rowsUnchanged;
        int rowsError;
        int descriptionsUpdated;
    }

    private static class LastRecipeInfo {
        final int ricetta;
        final String descrizione;
        final int matchEsatti;
        final long differenzaTotale;

        LastRecipeInfo(int ricetta, String descrizione, int matchEsatti, long differenzaTotale) {
            this.ricetta = ricetta;
            this.descrizione = descrizione;
            this.matchEsatti = matchEsatti;
            this.differenzaTotale = differenzaTotale;
        }
    }

    private static class RecipeSample {
        final int code;
        final String description;
        final int[][] steps = new int[MAX_STEPS][PARAMS];

        RecipeSample(int code, String description) {
            this.code = code;
            this.description = description;
        }
    }

    private static class RecipeMatch {
        final RecipeSample sample;
        final int exactMatches;
        final long totalDifference;

        RecipeMatch(RecipeSample sample, int exactMatches, long totalDifference) {
            this.sample = sample;
            this.exactMatches = exactMatches;
            this.totalDifference = totalDifference;
        }

        boolean isBetterThan(RecipeMatch other) {
            if (other == null) return true;

            if (this.exactMatches != other.exactMatches) {
                return this.exactMatches > other.exactMatches;
            }

            return this.totalDifference < other.totalDifference;
        }

        boolean hasSameScore(RecipeMatch other) {
            return other != null
                    && this.exactMatches == other.exactMatches
                    && this.totalDifference == other.totalDifference;
        }
    }

    private static class ColumnMap {
        private final Map<String, Integer> columns = new LinkedHashMap<>();

        ColumnMap(ResultSetMetaData md) throws SQLException {
            for (int i = 1; i <= md.getColumnCount(); i++) {
                columns.putIfAbsent(normalize(md.getColumnLabel(i)), i);
                columns.putIfAbsent(normalize(md.getColumnName(i)), i);
            }
        }

        int findRequired(String[] candidates) {
            int idx = findOptional(candidates);

            if (idx <= 0) {
                throw new IllegalStateException(
                        "Colonna obbligatoria non trovata: " + Arrays.toString(candidates)
                );
            }

            return idx;
        }

        int findOptional(String[] candidates) {
            for (String c : candidates) {
                Integer idx = columns.get(normalize(c));
                if (idx != null) return idx;
            }

            return -1;
        }

        private static String normalize(String s) {
            if (s == null) return "";

            return s.replace("_", "")
                    .replace(" ", "")
                    .replace("-", "")
                    .toLowerCase(Locale.ROOT);
        }
    }

    private static final String[] CANDIDATE_RECIPE_CODE = {"ID"};

    private static final String[] CANDIDATE_RECIPE_DESC = {
            "RecipeDescrizione", "Descrizione", "Description", "RecipeDescription", "RecipeName", "NomeRicetta", "Nome"
    };

    private static final String[] CANDIDATE_STEP = {"Passo"};
    private static final String[] CANDIDATE_P1 = {"Fase"};
    private static final String[] CANDIDATE_P2 = {"Temperatura"};
    private static final String[] CANDIDATE_P3 = {"Tempo"};
    private static final String[] CANDIDATE_P4 = {"StatoPortella"};
    private static final String[] CANDIDATE_P5 = {"Pressore"};
    private static final String[] CANDIDATE_P6 = {"CodiceSolido"};
    private static final String[] CANDIDATE_P7 = {"VelMixer"};
    private static final String[] CANDIDATE_P8 = {"QtaLiquido"};
    private static final String[] CANDIDATE_P9 = {"CodiceLiquido"};
    private static final String[] CANDIDATE_P10 = {"RitardoLiquidi"};
    
    public static void main(String[] args) {
        javax.swing.SwingUtilities.invokeLater(() -> {
            javax.swing.JFrame frame = new javax.swing.JFrame("Recipe PLC Monitor Service - Console");
            javax.swing.JTextArea console = new javax.swing.JTextArea();
            console.setEditable(false);

            javax.swing.JScrollPane scroll = new javax.swing.JScrollPane(console);
            frame.add(scroll);

            java.io.PrintStream ps = new java.io.PrintStream(new java.io.OutputStream() {
                @Override
                public void write(int b) {
                    javax.swing.SwingUtilities.invokeLater(() -> {
                        console.append(String.valueOf((char) b));
                        console.setCaretPosition(console.getDocument().getLength());
                    });
                }
            }, true);

            System.setOut(ps);
            System.setErr(ps);

            frame.setSize(900, 500);
            frame.setLocationRelativeTo(null);
            frame.setDefaultCloseOperation(javax.swing.JFrame.DO_NOTHING_ON_CLOSE);

            frame.addWindowListener(new java.awt.event.WindowAdapter() {
                @Override
                public void windowClosing(java.awt.event.WindowEvent e) {
                    RecipePLCMonitorService.stopService();
                    frame.dispose();
                    System.exit(0);
                }
            });

            frame.setVisible(true);

            RecipePLCMonitorService.startService();
        });
    }
}
