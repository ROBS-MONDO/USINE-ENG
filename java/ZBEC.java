package Banbury;

import javax.swing.*;
import javax.swing.border.Border;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableRowSorter;
import javax.swing.table.TableColumn;
import javax.swing.text.AbstractDocument;
import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.DocumentFilter;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.print.PageFormat;
import java.awt.print.Paper;
import java.awt.print.Printable;
import java.awt.print.PrinterException;
import java.awt.print.PrinterJob;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import SVC.DbOracleManager;
import java.util.regex.Pattern;

/**
 * ZBEC
 * Pagina ZBEC con combo box uguale a TicketFormula.
 * I dati vengono letti e salvati nel file esterno:
 * C:\\_Tools\\Banbury\\ZBEC.csv
 */
public class ZBEC extends JFrame {

    private static final String APP_VERSION = "V02.02";

    private final int selectedBanbury;
    private final String dataDir;
    private final String dataFilePath;
    private final String formulesFilePath;

    private static final String[] DEFAULT_FORMULES = new String[] {
            "ADVANCE",
            "CK",
            "RFL5",
            "CO2011",
            "DEL115",
            "LSF",
            "FLI",
            "RFL8 INF",
            "RFL8 SUP",
            "RFL16",
            "RFL8V05",
            "RFL11MC",
            "RFL18",
            "RENFE",
            "RFL22",
            "ROMAN SOLID",
            "RAMFLEX",
            "SPORTIMPACT",
            "SPECIAL8",
            "S.T.IMPACT 2017",
            "STS",
            "S.T.HEAVY GRIS",
            "SOPA",
            "TN"
    };

    // Lista corrente (default + formule aggiunte dall'utente).
    private static String[] FORMULES = DEFAULT_FORMULES.clone();

    private static final String[] COLUMNS = new String[] {
            "ARTICLE", "PRODUIT", "PASS.", "ZBEC-INF", "ZBEC-SUP", "RETARD."
    };


    private static final String[][] RFL8V05_DEFAULT_ROWS = new String[][] {
            {"AL07055", "RFL8 V05 2'PASS MP P33", "3e PASS", "660 gr", "580 gr", ""},
            {"AL09307", "RFL8 V05 2'PASS GRANITO G478", "2e PASS", "630 gr", "580 gr", ""},
            {"AL08805", "RFL8 V05 2'PASS GRANITO 12207", "2'PASS", "580 gr", "560 gr", ""},
            {"AL09150", "RFL8 V05 2'PASS GMP P70", "3'PASS", "580 gr", "590 gr", ""},
            {"AL09374", "RFL8 V05 2'PASS ALBA 11653 CLAIR", "2e PASS", "", "700 gr", ""},
            {"AL09376", "RFL8 V05 2'PASS ALBA 11653 FONCE", "2e PASS", "700 gr", "700 gr", ""},
            {"AL09419", "RFL8 V05 2'PASS GRANITO 12610", "2e PASS", "700 gr", "680 gr", ""},
            {"AL09469", "RFL8 V05 2'PASS MP 10594", "2e PASS", "650 gr", "600 gr", ""},
            {"AL07365", "RFL8 V05 2'PASS MP 10256", "2e PASS", "660 gr", "660 gr", ""},
            {"AL09475", "RFL8 V05 2'PASS ALBA 12717 CLAIR", "2e PASS", "", "750 gr", ""},
            {"AL09477", "RFL8 V05 2'PASS ALBA 12717 FONCE", "2e PASS", "750 gr", "750 gr", ""},
            {"AL07327", "RFL8 V05 2'P FT 3432A", "2e PASS", "600 gr", "580 gr", ""},
            {"AL07818", "RFL8 V05 2'PASS LAVA L01", "2e PASS", "600 gr", "580 gr", ""},
            {"AL07354", "RFL8 V05 2'P FT 422", "2e PASS", "650 gr", "500 gr", ""},
            {"AL07563", "RFL8 V05 2'PASS MP P34", "2e PASS", "680 gr", "680 gr", ""},
            {"AL09519", "RFL8 V05 2'PASS FT 496G2 SUP", "2e PASS", "480 gr", "580 gr", ""},
            {"AL07371", "RFL8 V05 2'PASS MP P69", "2e PASS", "650 gr", "650 gr", ""},
            {"AL09531", "RFL8 V05 2'PASS GRANITO 12659", "2e PASS", "650 gr", "650 gr", ""},
            {"AL09211", "RFL8 V05 2'PASS GRANITO 12344", "2e PASS", "700 gr", "700 gr", ""},
            {"AL07325", "RFL8 V05 2'P MP P51", "2e PASS", "700 gr", "650 gr", ""},
            {"AL08975", "RFL8 V05 2'PASS LAVA L02", "2e PASS", "650 gr", "650 gr", ""},
            {"AL07658", "RFL8 V05 2'PASS GRANITO G474", "2e PASS", "700 gr", "680 gr", ""},
            {"AL07656", "RFL8 V05 2'PASS MP 11812", "2e PASS", "680 gr", "660 gr", ""},
            {"AL09610", "RFL8 V05 2'PASS GRANITO G370", "2e PASS", "650 gr", "650 gr", ""},
            {"AL09539", "RFL8 V05 2'PASS MP P35", "2e PASS", "600 gr", "600 gr", ""},
            {"AL09631", "RFL8 V05 2'PASS MP 11116", "2e PASS", "650 gr", "650 gr", ""},
            {"AL09541", "RFL8 V05 2'PASS GRAIN 12746", "2e PASS", "700 gr", "720 gr", ""},
            {"AL07713", "RFL8 V05 2'PASS MP 10727", "2e PASS", "650 gr", "550 gr", ""},
            {"AL07439", "RFL8 V05 2'P FT 417", "2e PASS", "700 gr", "700 gr", ""},
            {"AL08130", "RFL8 V05 2'PASS LAVA L06", "2e PASS", "600 gr", "600 gr", ""},
            {"AL09411", "RFL8 V05 2'PASS FT 135", "2e PASS", "600 gr", "560 gr", ""},
            {"AL07553", "RFL8 V05 2'PASS FT 431", "2e PASS", "600 gr", "570 gr", ""},
            {"AL07577", "RFL8 V05 2'PASS GRANITO G308", "2e PASS", "600 gr", "600 gr", ""},
            {"AL09697", "RFL8 V05 2'PASS GRAIN 521", "2e PASS", "600 gr", "550 gr", ""},
            {"AL09639", "RFL8 V05 2'PASS GRAIN 12812", "2e PASS", "580 gr", "550 gr", ""},
            {"AL09461", "RFL8 V05 2'PASS GRANITO 12613", "2e PASS", "600 gr", "550 gr", ""},
            {"AL09738", "RFL8 V05 2'PASS GRAIN 12868", "2e PASS", "", "600 gr", ""},
            {"AL09740", "RFL8 V05 2'PASS LAVA GRAIN 12903", "2e PASS", "600 gr", "600 gr", ""},
            {"AL08030", "RFL8 V05 2'PASS MP P84B", "2e PASS", "650 gr", "450 gr", ""},
            {"AL07833", "RFL8 V05 2'PASS FT 3181A", "2e PASS", "650 gr", "600 gr", ""},
            {"AL09747", "RFL8 V05 2'PASS GRANITO 12803", "2e PASS", "640 gr", "570 gr", ""},
            {"AT00130", "RFL8 IMERYS 2'P MP P51-106", "2e PASS", "580 gr", "580 gr", ""},
            {"AT00126", "RFL8 V05 2'P GWP", "2e PASS", "320 gr", "", ""},
            {"AL09489", "RFL8 V05 2'PASS GRANITO 12658", "2e PASS", "650 gr", "600 gr", ""},
            {"AL08575", "RFL8 V05 2'PASS UNI 12081", "2e PASS", "", "", ""},
            {"AL10040", "RFL8 V05 2'PASS ALBA 13011 CLAIR", "", "", "700 gr", ""},
            {"AL10042", "RFL8 V05 2'PASS ALBA 13011 FONCE", "2e PASS", "700 gr", "700 gr", ""},
    };

    private static final int MIN_ROW_COUNT = 32;

    private final JComboBox<String> cmbFormule = new JComboBox<String>(FORMULES);
    private final JTextField txtSearch = new JTextField();
    private final CardLayout cardLayout = new CardLayout();
    private final JPanel cardPanel = new JPanel(cardLayout);
    private final Map<String, ZbecPagePanel> pages = new LinkedHashMap<String, ZbecPagePanel>();
    private Map<String, List<String[]>> loadedData = new LinkedHashMap<String, List<String[]>>();

    public ZBEC() {
        this(1);
    }

    public ZBEC(int banbury) {
        super("ZBEC B" + (banbury == 2 ? "2" : "1") + " - " + APP_VERSION);
        this.selectedBanbury = banbury == 2 ? 2 : 1;
        this.dataDir = this.selectedBanbury == 2 ? "C:\\_tools\\banbury2" : "C:\\_tools\\banbury1";
        this.dataFilePath = this.dataDir + (this.selectedBanbury == 2 ? "\\zbec-b2.csv" : "\\zbec-b1.csv");
        this.formulesFilePath = this.dataDir + (this.selectedBanbury == 2 ? "\\ZBEC_FORMULES_B2.txt" : "\\ZBEC_FORMULES_B1.txt");
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setSize(1030, 760);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout(8, 8));

        loadFormulesExternalOrDefaults();
        cmbFormule.setModel(new DefaultComboBoxModel<String>(FORMULES));

        loadedData = loadExternalDataOrDefaults();
        add(buildToolbar(), BorderLayout.NORTH);
        add(buildPages(), BorderLayout.CENTER);

        cmbFormule.addActionListener(this::formulaChanged);
        cmbFormule.setSelectedItem("CO2011");
        cardLayout.show(cardPanel, getSelectedFormule());
    }

    private JComponent buildToolbar() {
        JPanel bar = new JPanel();
        bar.setLayout(new BoxLayout(bar, BoxLayout.Y_AXIS));
        bar.setBorder(new MatteBorder(0, 0, 1, 0, new Color(180, 180, 180)));

        JPanel selector = new JPanel();
        selector.setLayout(new BoxLayout(selector, BoxLayout.Y_AXIS));
        selector.setOpaque(false);
        selector.setAlignmentX(Component.CENTER_ALIGNMENT);
        selector.add(toolbarRule());

        JPanel selectorLine = new JPanel(null);
        selectorLine.setOpaque(false);
        Dimension selectorSize = new Dimension(540, 42);
        selectorLine.setPreferredSize(selectorSize);
        selectorLine.setMaximumSize(selectorSize);
        selectorLine.setMinimumSize(selectorSize);
        selectorLine.setAlignmentX(Component.CENTER_ALIGNMENT);

        cmbFormule.setFont(new Font("SansSerif", Font.BOLD, 24));
        cmbFormule.setBounds(150, 4, 240, 34);
        cmbFormule.setPreferredSize(new Dimension(240, 34));
        selectorLine.add(cmbFormule);

        selector.add(selectorLine);
        selector.add(toolbarRule());

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 6));
        buttons.setOpaque(false);
        buttons.setAlignmentX(Component.CENTER_ALIGNMENT);

        JButton btnPrint = new JButton("Imprimer");
        JButton btnSave = new JButton("Sauvegarder");
        JButton btnAddRow = new JButton("Ajouter ligne");
        JButton btnRemoveRow = new JButton("Supprimer ligne");
        JButton btnReload = new JButton("Recharger fichier");
        JButton btnReset = new JButton("Réinitialiser page");
        JButton btnExport = new JButton("Exporter Excel");
        JButton btnAddFormule = new JButton("Ajouter formule");
        JButton btnDeleteFormule = new JButton("Supprimer formule");
        JButton btnClearSearch = new JButton("Effacer recherche");

        btnPrint.addActionListener(e -> printCurrentPage());
        btnSave.addActionListener(e -> saveAllPagesWithMessage());
        btnAddRow.addActionListener(e -> addRowToCurrentPage());
        btnRemoveRow.addActionListener(e -> removeSelectedRowsFromCurrentPage());
        btnReload.addActionListener(e -> reloadFromFile());
        btnReset.addActionListener(e -> resetCurrentPage());
        btnExport.addActionListener(e -> exportCurrentPageAsExcelCsv());
        btnAddFormule.addActionListener(e -> addFormuleToComboBox());
        btnDeleteFormule.addActionListener(e -> deleteCurrentFormule());
        btnClearSearch.addActionListener(e -> { txtSearch.setText(""); updateCurrentFilter(); });
        txtSearch.addActionListener(e -> updateCurrentFilter());

        JLabel searchLabel = new JLabel("Recherche:");
        searchLabel.setFont(new Font("SansSerif", Font.BOLD, 13));
        txtSearch.setPreferredSize(new Dimension(170, 28));

        buttons.add(btnPrint);
        buttons.add(btnSave);
        buttons.add(btnAddRow);
        buttons.add(btnRemoveRow);
        buttons.add(btnReload);
        buttons.add(btnReset);
        buttons.add(btnExport);

        // Seconda riga: formule e ricerca (la prima riga era troppo larga e veniva tagliata).
        JPanel buttons2 = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 6));
        buttons2.setOpaque(false);
        buttons2.setAlignmentX(Component.CENTER_ALIGNMENT);
        buttons2.add(btnAddFormule);
        buttons2.add(btnDeleteFormule);
        buttons2.add(searchLabel);
        buttons2.add(txtSearch);
        buttons2.add(btnClearSearch);

        bar.add(Box.createVerticalStrut(4));
        bar.add(selector);
        bar.add(buttons);
        bar.add(buttons2);
        return bar;
    }

    private JComponent toolbarRule() {
        JPanel p = new JPanel();
        p.setBackground(Color.BLACK);
        p.setMaximumSize(new Dimension(540, 2));
        p.setPreferredSize(new Dimension(540, 2));
        p.setAlignmentX(Component.CENTER_ALIGNMENT);
        return p;
    }


    private void addFormuleToComboBox() {
        String value = JOptionPane.showInputDialog(
                this,
                "Nom de la nouvelle formule :",
                "Ajouter formule",
                JOptionPane.QUESTION_MESSAGE
        );

        if (value == null) return;

        String formule = normalizeNewFormuleName(value);
        if (formule.isEmpty()) {
            JOptionPane.showMessageDialog(this,
                    "Nom formule vide.",
                    "ZBEC",
                    JOptionPane.WARNING_MESSAGE);
            return;
        }

        for (String existing : FORMULES) {
            if (existing.equalsIgnoreCase(formule)) {
                JOptionPane.showMessageDialog(this,
                        "La formule existe déjà : " + existing,
                        "ZBEC",
                        JOptionPane.INFORMATION_MESSAGE);
                cmbFormule.setSelectedItem(existing);
                return;
            }
        }

        String[] updated = Arrays.copyOf(FORMULES, FORMULES.length + 1);
        updated[updated.length - 1] = formule;
        FORMULES = updated;

        cmbFormule.setModel(new DefaultComboBoxModel<String>(FORMULES));
        loadedData.put(formule, new ArrayList<String[]>());

        ZbecPagePanel page = new ZbecPagePanel(formule, rowsForFormule(formule));
        pages.put(formule, page);
        cardPanel.add(page, formule);

        try {
            saveFormulesToDb();
        } catch (Exception ex) {
            ex.printStackTrace();
            JOptionPane.showMessageDialog(this,
                    "Formule ajoutée, mais erreur sauvegarde dans la base :\n" + fullError(ex),
                    "ZBEC",
                    JOptionPane.WARNING_MESSAGE);
        }

        cmbFormule.setSelectedItem(formule);
        cardLayout.show(cardPanel, formule);
        cardPanel.revalidate();
        cardPanel.repaint();
    }

    private static String normalizeNewFormuleName(String value) {
        if (value == null) return "";
        return value.trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
    }

    private void loadFormulesExternalOrDefaults() {
        LinkedHashMap<String, String> values = new LinkedHashMap<String, String>();

        for (String formule : DEFAULT_FORMULES) {
            String f = normalizeNewFormuleName(formule);
            if (!f.isEmpty()) values.put(f, f);
        }

        // Base de données : liste complète des formules (une fois la base initialisée, elle fait foi).
        try {
            dbLoadAll();
            dbAvailable = true;
            if (dbSeeded) {
                LinkedHashMap<String, String> fromDb = new LinkedHashMap<String, String>();
                java.util.Set<String> inDb = new java.util.LinkedHashSet<String>(dbFormules);
                inDb.addAll(dbData.keySet());
                for (String f : DEFAULT_FORMULES) {
                    String n = normalizeNewFormuleName(f);
                    if (inDb.remove(n)) fromDb.put(n, n);
                }
                for (String f : inDb) fromDb.put(f, f);
                FORMULES = fromDb.values().toArray(new String[0]);
                return;
            }
            for (String f : dbFormules) values.put(f, f);
            for (String f : dbData.keySet()) values.put(f, f);
        } catch (Exception ex) {
            dbAvailable = false;
            ex.printStackTrace();
            JOptionPane.showMessageDialog(this,
                    "Erreur lecture base de données ZBEC. Les fichiers locaux/valeurs par défaut sont utilisés.\n" + fullError(ex),
                    "ZBEC", JOptionPane.WARNING_MESSAGE);
        }
        if (dbAvailable && !dbHasRows) {
            // Première utilisation de la base : reprise de l'ancien fichier CSV/TXT s'il existe.
            loadFormulesFromLegacyFiles(values);
        } else if (!dbAvailable) {
            loadFormulesFromLegacyFiles(values);
        }

        FORMULES = values.values().toArray(new String[0]);
        if (dbAvailable) {
            // Première utilisation : écrit dans la base toutes les formules d'origine.
            try { saveFormulesToDb(); }
            catch (Exception ex) {
                ex.printStackTrace();
                JOptionPane.showMessageDialog(this,
                        "Erreur écriture des formules dans la base : " + fullError(ex),
                        "ZBEC", JOptionPane.WARNING_MESSAGE);
            }
        }
    }

    private void loadFormulesFromLegacyFiles(LinkedHashMap<String, String> values) {

        Path dataPath = Paths.get(dataFilePath);
        if (Files.exists(dataPath)) {
            try (BufferedReader in = Files.newBufferedReader(dataPath, StandardCharsets.UTF_8)) {
                String line;
                boolean firstLine = true;
                while ((line = in.readLine()) != null) {
                    if (firstLine) {
                        firstLine = false;
                        if (line.toUpperCase(Locale.ROOT).startsWith("FORMULE;")) continue;
                    }
                    List<String> cols = parseCsvLine(line);
                    if (cols.size() > 0) {
                        String f = normalizeNewFormuleName(cols.get(0));
                        if (!f.isEmpty()) values.put(f, f);
                    }
                }
            } catch (Exception ex) {
                ex.printStackTrace();
                JOptionPane.showMessageDialog(this,
                        "Erreur lecture formules depuis le fichier ZBEC. Les formules par défaut sont chargées.\n" + fullError(ex),
                        "ZBEC",
                        JOptionPane.WARNING_MESSAGE);
            }
        }

        Path path = Paths.get(formulesFilePath);
        if (Files.exists(path)) {
            try (BufferedReader in = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                String line;
                while ((line = in.readLine()) != null) {
                    String f = normalizeNewFormuleName(line);
                    if (!f.isEmpty()) values.put(f, f);
                }
            } catch (Exception ex) {
                ex.printStackTrace();
                JOptionPane.showMessageDialog(this,
                        "Erreur lecture fichier formules. Les formules par défaut sont chargées.\n" + fullError(ex),
                        "ZBEC",
                        JOptionPane.WARNING_MESSAGE);
            }
        }
    }


    // ===== Persistance base de données (SQL Server "Mondo", via TicketFormula.openMondoConnection) =====
    private boolean dbAvailable = false;
    private boolean dbHasRows = false;
    private boolean dbSeeded = false; // formules d'origine déjà écrites dans la base pour ce Banbury
    private final List<String> dbFormules = new ArrayList<String>();
    private final Map<String, List<String[]>> dbData = new LinkedHashMap<String, List<String[]>>();

    private static void ensureZbecTables(java.sql.Connection conn) throws Exception {
        try (java.sql.Statement st = conn.createStatement()) {
            st.execute("IF OBJECT_ID('dbo.ZbecFormules','U') IS NULL "
                    + "CREATE TABLE dbo.ZbecFormules ("
                    + "Banbury INT NOT NULL, Nom NVARCHAR(200) NOT NULL, "
                    + "PRIMARY KEY (Banbury, Nom))");
            st.execute("IF OBJECT_ID('dbo.FormuleSeed','U') IS NULL "
                    + "CREATE TABLE dbo.FormuleSeed (App NVARCHAR(30) NOT NULL PRIMARY KEY, "
                    + "DateSeed DATETIME NOT NULL DEFAULT GETDATE())");
            st.execute("IF OBJECT_ID('dbo.ZbecRighe','U') IS NULL "
                    + "CREATE TABLE dbo.ZbecRighe ("
                    + "Banbury INT NOT NULL, Formule NVARCHAR(200) NOT NULL, Ordre INT NOT NULL, "
                    + "Article NVARCHAR(100) NULL, Produit NVARCHAR(300) NULL, Pass NVARCHAR(50) NULL, "
                    + "ZbecInf NVARCHAR(50) NULL, ZbecSup NVARCHAR(50) NULL, Retard NVARCHAR(50) NULL, "
                    + "PRIMARY KEY (Banbury, Formule, Ordre))");
        }
    }

    private void dbLoadAll() throws Exception {
        dbFormules.clear();
        dbData.clear();
        dbHasRows = false;
        dbSeeded = false;
        try (java.sql.Connection conn = TicketFormula.openMondoConnection()) {
            ensureZbecTables(conn);
            try (java.sql.PreparedStatement ps = conn.prepareStatement(
                    "SELECT COUNT(*) FROM dbo.FormuleSeed WHERE App = ?")) {
                ps.setString(1, seedKey());
                try (java.sql.ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    dbSeeded = rs.getInt(1) > 0;
                }
            }
            try (java.sql.PreparedStatement ps = conn.prepareStatement(
                    "SELECT Nom FROM dbo.ZbecFormules WHERE Banbury = ? ORDER BY Nom")) {
                ps.setInt(1, selectedBanbury);
                try (java.sql.ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String f = normalizeNewFormuleName(rs.getString(1));
                        if (!f.isEmpty()) dbFormules.add(f);
                    }
                }
            }
            try (java.sql.PreparedStatement ps = conn.prepareStatement(
                    "SELECT Formule, Article, Produit, Pass, ZbecInf, ZbecSup, Retard FROM dbo.ZbecRighe "
                            + "WHERE Banbury = ? ORDER BY Formule, Ordre")) {
                ps.setInt(1, selectedBanbury);
                try (java.sql.ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String f = normalizeNewFormuleName(rs.getString(1));
                        String[] row = new String[COLUMNS.length];
                        for (int i = 0; i < COLUMNS.length; i++) {
                            String v = rs.getString(i + 2);
                            row[i] = v == null ? "" : v;
                        }
                        List<String[]> list = dbData.get(f);
                        if (list == null) { list = new ArrayList<String[]>(); dbData.put(f, list); }
                        list.add(row);
                        dbHasRows = true;
                    }
                }
            }
        }
    }

    private String seedKey() { return "ZBEC_B" + selectedBanbury; }

    private static void markSeeded(java.sql.Connection conn, String app) throws Exception {
        try (java.sql.PreparedStatement ps = conn.prepareStatement(
                "IF NOT EXISTS (SELECT 1 FROM dbo.FormuleSeed WHERE App = ?) "
                        + "INSERT INTO dbo.FormuleSeed (App) VALUES (?)")) {
            ps.setString(1, app);
            ps.setString(2, app);
            ps.executeUpdate();
        }
    }

    /** Enregistre la liste complète des formules (d'origine et ajoutées) dans la base. */
    private void saveFormulesToDb() throws Exception {
        try (java.sql.Connection conn = TicketFormula.openMondoConnection()) {
            ensureZbecTables(conn);
            conn.setAutoCommit(false);
            try {
                try (java.sql.PreparedStatement ps = conn.prepareStatement(
                        "DELETE FROM dbo.ZbecFormules WHERE Banbury = ?")) {
                    ps.setInt(1, selectedBanbury);
                    ps.executeUpdate();
                }
                try (java.sql.PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO dbo.ZbecFormules (Banbury, Nom) VALUES (?, ?)")) {
                    for (String formule : FORMULES) {
                        String f = normalizeNewFormuleName(formule);
                        if (f.isEmpty()) continue;
                        ps.setInt(1, selectedBanbury);
                        ps.setString(2, f);
                        ps.addBatch();
                    }
                    ps.executeBatch();
                }
                markSeeded(conn, seedKey());
                conn.commit();
            } catch (Exception ex) {
                conn.rollback();
                throw ex;
            }
        }
        dbSeeded = true;
    }

    /** Remplace dans la base toutes les formules et lignes de ce Banbury par l'état actuel des pages. */
    private void saveAllPagesToDb() throws Exception {
        try (java.sql.Connection conn = TicketFormula.openMondoConnection()) {
            ensureZbecTables(conn);
            conn.setAutoCommit(false);
            try {
                for (String sql : new String[] {
                        "DELETE FROM dbo.ZbecRighe WHERE Banbury = ?",
                        "DELETE FROM dbo.ZbecFormules WHERE Banbury = ?" }) {
                    try (java.sql.PreparedStatement ps = conn.prepareStatement(sql)) {
                        ps.setInt(1, selectedBanbury);
                        ps.executeUpdate();
                    }
                }
                try (java.sql.PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO dbo.ZbecFormules (Banbury, Nom) VALUES (?, ?)")) {
                    for (String formule : FORMULES) {
                        String f = normalizeNewFormuleName(formule);
                        if (f.isEmpty()) continue;
                        ps.setInt(1, selectedBanbury);
                        ps.setString(2, f);
                        ps.addBatch();
                    }
                    ps.executeBatch();
                }
                try (java.sql.PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO dbo.ZbecRighe (Banbury, Formule, Ordre, Article, Produit, Pass, ZbecInf, ZbecSup, Retard) "
                                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
                    for (String formule : FORMULES) {
                        ZbecPagePanel page = pages.get(formule);
                        if (page == null) continue;
                        int ordre = 0;
                        for (String[] row : page.getRows()) {
                            if (isBlankRow(row)) continue;
                            ps.setInt(1, selectedBanbury);
                            ps.setString(2, normalizeNewFormuleName(formule));
                            ps.setInt(3, ordre++);
                            for (int c = 0; c < COLUMNS.length; c++) {
                                ps.setString(4 + c, c < row.length && row[c] != null ? row[c] : "");
                            }
                            ps.addBatch();
                        }
                    }
                    ps.executeBatch();
                }
                markSeeded(conn, seedKey());
                conn.commit();
            } catch (Exception ex) {
                conn.rollback();
                throw ex;
            }
        }
        dbSeeded = true;
        dbAvailable = true;
    }

    /** Supprime une formule (d'origine ou ajoutée) et ses lignes de la base. */
    private void deleteCurrentFormule() {
        String formule = getSelectedFormule();
        if (FORMULES.length <= 1) {
            JOptionPane.showMessageDialog(this, "Impossible de supprimer la dernière formule.",
                    "ZBEC", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        if (!dbSeeded) {
            // Première utilisation : écrit d'abord la liste complète des formules pour pouvoir en supprimer une.
            try { saveFormulesToDb(); }
            catch (Exception ex) {
                ex.printStackTrace();
                JOptionPane.showMessageDialog(this, "Erreur base de données : " + fullError(ex),
                        "ZBEC", JOptionPane.ERROR_MESSAGE);
                return;
            }
        }
        int answer = JOptionPane.showConfirmDialog(this,
                "Supprimer définitivement la formule " + formule + " et toutes ses lignes ?",
                "ZBEC", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (answer != JOptionPane.YES_OPTION) return;

        try (java.sql.Connection conn = TicketFormula.openMondoConnection()) {
            ensureZbecTables(conn);
            conn.setAutoCommit(false);
            try {
                for (String sql : new String[] {
                        "DELETE FROM dbo.ZbecRighe WHERE Banbury = ? AND Formule = ?",
                        "DELETE FROM dbo.ZbecFormules WHERE Banbury = ? AND Nom = ?" }) {
                    try (java.sql.PreparedStatement ps = conn.prepareStatement(sql)) {
                        ps.setInt(1, selectedBanbury);
                        ps.setString(2, formule);
                        ps.executeUpdate();
                    }
                }
                conn.commit();
            } catch (Exception ex) {
                conn.rollback();
                throw ex;
            }
        } catch (Exception ex) {
            ex.printStackTrace();
            JOptionPane.showMessageDialog(this,
                    "Erreur de suppression dans la base : " + fullError(ex),
                    "ZBEC", JOptionPane.ERROR_MESSAGE);
            return;
        }

        List<String> remaining = new ArrayList<String>();
        for (String f : FORMULES) if (!f.equals(formule)) remaining.add(f);
        FORMULES = remaining.toArray(new String[0]);
        loadedData.remove(formule);
        ZbecPagePanel page = pages.remove(formule);
        if (page != null) cardPanel.remove(page);
        cmbFormule.setModel(new DefaultComboBoxModel<String>(FORMULES));
        cardLayout.show(cardPanel, getSelectedFormule());
        cardPanel.revalidate();
        cardPanel.repaint();
    }

    private JComponent buildPages() {
        JPanel outer = new JPanel(new BorderLayout());
        outer.setBackground(new Color(245, 245, 245));
        outer.setBorder(new EmptyBorder(10, 10, 10, 10));

        pages.clear();
        cardPanel.removeAll();
        for (String formule : FORMULES) {
            ZbecPagePanel page = new ZbecPagePanel(formule, rowsForFormule(formule));
            pages.put(formule, page);
            cardPanel.add(page, formule);
        }

        outer.add(cardPanel, BorderLayout.CENTER);
        return outer;
    }

    private void formulaChanged(ActionEvent e) {
        cardLayout.show(cardPanel, getSelectedFormule());
        updateCurrentFilter();
    }

    private String getSelectedFormule() {
        Object selected = cmbFormule.getSelectedItem();
        return selected == null ? FORMULES[0] : selected.toString();
    }

    private ZbecPagePanel getCurrentPage() {
        return pages.get(getSelectedFormule());
    }

    private void addRowToCurrentPage() {
        ZbecPagePanel page = getCurrentPage();
        if (page != null) page.addEmptyRow();
    }

    private void removeSelectedRowsFromCurrentPage() {
        ZbecPagePanel page = getCurrentPage();
        if (page != null) page.removeSelectedRows();
    }

    private void resetCurrentPage() {
        String formule = getSelectedFormule();
        ZbecPagePanel page = pages.get(formule);
        if (page == null) return;
        int answer = JOptionPane.showConfirmDialog(this,
                "Réinitialiser la page " + formule + " avec les valeurs par défaut ?",
                "ZBEC",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.QUESTION_MESSAGE);
        if (answer == JOptionPane.YES_OPTION) page.setRows(defaultRowsForFormule(formule));
    }



    private void updateCurrentFilter() {
        ZbecPagePanel page = getCurrentPage();
        if (page != null) page.setFilter(txtSearch.getText());
    }

    private void exportCurrentPageAsExcelCsv() {
        ZbecPagePanel page = getCurrentPage();
        if (page == null) return;
        page.stopEditing();

        String formule = getSelectedFormule();
        String safeName = formule.replaceAll("[^A-Za-z0-9_\\-]", "_");
        File file = new File(dataDir + "\\ZBEC_" + safeName + ".csv");
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();

        try (BufferedWriter out = Files.newBufferedWriter(file.toPath(), StandardCharsets.UTF_8)) {
            out.write("ARTICLE;PRODUIT;PASS.;ZBEC-INF;ZBEC-SUP;RETARD.");
            out.newLine();
            for (String[] row : page.getRows()) {
                if (isBlankRow(row)) continue;
                for (int c = 0; c < COLUMNS.length; c++) {
                    if (c > 0) out.write(';');
                    out.write(csv(c < row.length ? row[c] : ""));
                }
                out.newLine();
            }
            JOptionPane.showMessageDialog(this,
                    "Export compatible Excel créé :\n" + file.getAbsolutePath(),
                    "ZBEC",
                    JOptionPane.INFORMATION_MESSAGE);
        } catch (Exception ex) {
            ex.printStackTrace();
            JOptionPane.showMessageDialog(this,
                    "Erreur export Excel : " + fullError(ex),
                    "ZBEC",
                    JOptionPane.ERROR_MESSAGE);
        }
    }

    private void reloadFromFile() {
        int answer = JOptionPane.showConfirmDialog(this,
                "Recharger les données ZBEC B" + selectedBanbury + " depuis la base ?\nLes modifications non sauvegardées seront perdues.",
                "ZBEC",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.QUESTION_MESSAGE);
        if (answer != JOptionPane.YES_OPTION) return;

        loadedData = loadExternalDataOrDefaults();
        for (String formule : FORMULES) {
            ZbecPagePanel page = pages.get(formule);
            if (page != null) page.setRows(rowsForFormule(formule));
        }
    }

    private void saveAllPagesWithMessage() {
        try {
            stopEditingTables();
            saveAllPagesToDb();
            JOptionPane.showMessageDialog(this,
                    "Données ZBEC B" + selectedBanbury + " sauvegardées dans la base de données.",
                    "ZBEC",
                    JOptionPane.INFORMATION_MESSAGE);
        } catch (Exception ex) {
            ex.printStackTrace();
            JOptionPane.showMessageDialog(this,
                    "Erreur de sauvegarde : " + fullError(ex),
                    "ZBEC",
                    JOptionPane.ERROR_MESSAGE);
        }
    }

    private void stopEditingTables() {
        for (ZbecPagePanel page : pages.values()) {
            page.stopEditing();
        }
    }


    private Map<String, List<String[]>> loadExternalDataOrDefaults() {
        Map<String, List<String[]>> data = emptyDataMap();

        // Base de données (source principale).
        try {
            dbLoadAll();
            dbAvailable = true;
            if (dbHasRows) {
                for (Map.Entry<String, List<String[]>> e : dbData.entrySet()) {
                    List<String[]> target = data.get(e.getKey());
                    if (target == null) { target = new ArrayList<String[]>(); data.put(e.getKey(), target); }
                    target.addAll(e.getValue());
                }
                return data;
            }
        } catch (Exception ex) {
            dbAvailable = false;
            ex.printStackTrace();
            JOptionPane.showMessageDialog(this,
                    "Erreur lecture base de données ZBEC. Fichier local/valeurs par défaut utilisés.\n" + fullError(ex),
                    "ZBEC", JOptionPane.WARNING_MESSAGE);
        }

        // Base vide (première utilisation) ou indisponible : ancien fichier CSV, sinon valeurs par défaut.
        Path path = Paths.get(dataFilePath);
        if (!Files.exists(path)) return defaultDataMap();

        try (BufferedReader in = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            String line;
            boolean firstLine = true;
            while ((line = in.readLine()) != null) {
                if (firstLine) {
                    firstLine = false;
                    if (line.toUpperCase().startsWith("FORMULE;")) continue;
                }
                List<String> values = parseCsvLine(line);
                if (values.size() < 1) continue;
                String formule = normalizeNewFormuleName(values.get(0));
                if (!data.containsKey(formule)) continue;
                String[] row = new String[COLUMNS.length];
                for (int i = 0; i < COLUMNS.length; i++) {
                    int sourceIndex = i + 1;
                    row[i] = sourceIndex < values.size() ? values.get(sourceIndex) : "";
                }
                if (!isBlankRow(row)) data.get(formule).add(row);
            }
        } catch (Exception ex) {
            ex.printStackTrace();
            JOptionPane.showMessageDialog(this,
                    "Erreur lecture fichier ZBEC. Les valeurs par défaut sont chargées.\n" + fullError(ex),
                    "ZBEC",
                    JOptionPane.WARNING_MESSAGE);
            return defaultDataMap();
        }
        return data;
    }


    private List<String[]> rowsForFormule(String formule) {
        String key = normalizeNewFormuleName(formule);
        List<String[]> source = loadedData.get(key);
        if (source == null) source = new ArrayList<String[]>();
        List<String[]> rows = new ArrayList<String[]>();
        for (String[] row : source) rows.add(copyRow(row));
        ensureMinimumRows(rows);
        return rows;
    }

    private static Map<String, List<String[]>> emptyDataMap() {
        Map<String, List<String[]>> data = new LinkedHashMap<String, List<String[]>>();
        for (String formule : FORMULES) data.put(formule, new ArrayList<String[]>());
        return data;
    }

    private static Map<String, List<String[]>> defaultDataMap() {
        Map<String, List<String[]>> data = emptyDataMap();

        // Riga presente nell'immagine di riferimento.
        if (data.containsKey("CO2011")) data.get("CO2011").add(new String[] {
                "AL10066",
                "CONT.2011 Ph.Direct MP PL103/N INF",
                "PH. DIR.",
                "750 gr",
                "",
                ""
        });

        // Righe RFL8 V05 lette dall'immagine/Excel ZBEC.
        for (String[] row : RFL8V05_DEFAULT_ROWS) {
            if (data.containsKey("RFL8V05")) data.get("RFL8V05").add(copyRow(row));
        }

        return data;
    }

    private static List<String[]> defaultRowsForFormule(String formule) {
        Map<String, List<String[]>> defaults = defaultDataMap();
        List<String[]> source = defaults.get(normalizeNewFormuleName(formule));
        List<String[]> rows = new ArrayList<String[]>();
        if (source != null) for (String[] row : source) rows.add(copyRow(row));
        ensureMinimumRows(rows);
        return rows;
    }

    private static void ensureMinimumRows(List<String[]> rows) {
        while (rows.size() < MIN_ROW_COUNT) rows.add(new String[COLUMNS.length]);
    }

    private static String normalizeFormule(String formule) {
        String f = formule == null ? "" : formule.trim().toUpperCase();
        if ("DEL.115".equals(f) || "DEL 115".equals(f)) return "DEL115";
        if ("RFL8V05".equals(f.replace(" ", ""))) return "RFL8V05";
        for (String known : FORMULES) if (known.equalsIgnoreCase(f)) return known;
        return f;
    }

    private static String[] copyRow(String[] row) {
        String[] out = new String[COLUMNS.length];
        for (int i = 0; i < out.length; i++) out[i] = row != null && i < row.length && row[i] != null ? row[i] : "";
        return out;
    }

    private static boolean isBlankRow(String[] row) {
        if (row == null) return true;
        for (String cell : row) if (cell != null && !cell.trim().isEmpty()) return false;
        return true;
    }

    private static String csv(String value) {
        String v = value == null ? "" : value;
        boolean quote = v.contains(";") || v.contains("\"") || v.contains("\n") || v.contains("\r");
        v = v.replace("\"", "\"\"");
        return quote ? "\"" + v + "\"" : v;
    }

    private static List<String> parseCsvLine(String line) {
        List<String> out = new ArrayList<String>();
        if (line == null) return out;
        StringBuilder cur = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (quoted) {
                if (ch == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        cur.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    cur.append(ch);
                }
            } else {
                if (ch == '"') quoted = true;
                else if (ch == ';') {
                    out.add(cur.toString());
                    cur.setLength(0);
                } else {
                    cur.append(ch);
                }
            }
        }
        out.add(cur.toString());
        return out;
    }

    private static String fullError(Throwable ex) {
        if (ex == null) return "";
        StringBuilder sb = new StringBuilder();
        Throwable t = ex;
        while (t != null) {
            if (sb.length() > 0) sb.append(" -> ");
            sb.append(t.getClass().getSimpleName()).append(": ").append(t.getMessage());
            t = t.getCause();
        }
        return sb.toString();
    }

    private void printCurrentPage() {
        final ZbecPagePanel page = pages.get(getSelectedFormule());
        if (page == null) return;
        page.stopEditing();

        PrinterJob job = PrinterJob.getPrinterJob();
        job.setJobName("ZBEC - " + getSelectedFormule());
        job.setPrintable(new Printable() {
            public int print(Graphics graphics, PageFormat pageFormat, int pageIndex) throws PrinterException {
                if (pageIndex > 0) return NO_SUCH_PAGE;
                Graphics2D g2 = (Graphics2D) graphics.create();
                try {
                    g2.translate(pageFormat.getImageableX(), pageFormat.getImageableY());
                    g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    double sx = pageFormat.getImageableWidth() / page.getWidth();
                    double sy = pageFormat.getImageableHeight() / page.getHeight();
                    double scale = Math.min(sx, sy);
                    g2.scale(scale, scale);
                    page.printAll(g2);
                    return PAGE_EXISTS;
                } finally {
                    g2.dispose();
                }
            }
        }, createA4(job));

        if (job.printDialog()) {
            try {
                job.print();
            } catch (PrinterException ex) {
                ex.printStackTrace();
                JOptionPane.showMessageDialog(this,
                        "Erreur impression : " + ex.getMessage(),
                        "ZBEC",
                        JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    private PageFormat createA4(PrinterJob job) {
        PageFormat pf = job.defaultPage();
        pf.setOrientation(PageFormat.PORTRAIT);
        Paper paper = new Paper();
        double w = 210 * 72.0 / 25.4;
        double h = 297 * 72.0 / 25.4;
        paper.setSize(w, h);
        paper.setImageableArea(18, 18, w - 36, h - 36);
        pf.setPaper(paper);
        return pf;
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new ZBEC().setVisible(true));
    }

    static class ZbecPagePanel extends JPanel {
        private final String formule;
        private final ZbecTableModel model;
        private final JTable table;
        private final TableRowSorter<ZbecTableModel> sorter;
        private final JLabel lblTitle = new JLabel();

        ZbecPagePanel(String formule, List<String[]> rows) {
            this.formule = formule;
            this.model = new ZbecTableModel(rows);
            this.table = new ZbecTable(model);
            this.sorter = new TableRowSorter<ZbecTableModel>(model);
            this.table.setRowSorter(sorter);
            installArticleLookup();
            setLayout(new BorderLayout());
            setBackground(Color.WHITE);
            setBorder(new EmptyBorder(0, 0, 0, 0));

            lblTitle.setText(formule);
            lblTitle.setFont(new Font("SansSerif", Font.BOLD, 22));
            lblTitle.setHorizontalAlignment(SwingConstants.CENTER);
            lblTitle.setBorder(new EmptyBorder(4, 0, 6, 0));
            lblTitle.setVisible(false); // La grafica richiesta mostra solo la griglia.

            JScrollPane scrollPane = new JScrollPane(
                    table,
                    JScrollPane.VERTICAL_SCROLLBAR_ALWAYS,
                    JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
            scrollPane.setBorder(null);
            scrollPane.getVerticalScrollBar().setUnitIncrement(20);
            scrollPane.getHorizontalScrollBar().setUnitIncrement(20);
            scrollPane.getViewport().setBackground(Color.WHITE);

            JPanel tableHolder = new JPanel(new BorderLayout());
            tableHolder.setBackground(Color.WHITE);
            tableHolder.add(scrollPane, BorderLayout.CENTER);

            add(tableHolder, BorderLayout.CENTER);
        }


        private JTextField createArticleTableField() {
            JTextField field = new JTextField();
            field.setFont(new Font("SansSerif", Font.BOLD, 14));
            field.setHorizontalAlignment(SwingConstants.CENTER);
            field.setBorder(BorderFactory.createLineBorder(new Color(0x00, 0x70, 0xC0), 2));
            field.setBackground(new Color(0xE8, 0xF3, 0xFF));
            field.setSelectionColor(new Color(0x00, 0x70, 0xC0));
            field.setSelectedTextColor(Color.WHITE);
            ((AbstractDocument) field.getDocument()).setDocumentFilter(new UppercaseDocumentFilter());
            return field;
        }

        private void installArticleLookup() {
            table.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
            table.getColumnModel().getColumn(0).setCellEditor(new ArticleCellEditor(table, createArticleTableField()));
        }

        private class ArticleCellEditor extends DefaultCellEditor {
            private final JTable table;
            private boolean lookupDoneForThisEdit = false;

            ArticleCellEditor(JTable table, JTextField field) {
                super(field);
                this.table = table;
                setClickCountToStart(1);
                field.setFocusTraversalKeysEnabled(false);

                AbstractAction confirmArticleAction = new AbstractAction() {
                    @Override public void actionPerformed(ActionEvent e) {
                        stopCellEditing();
                    }
                };

                field.addActionListener(confirmArticleAction);
                field.getInputMap(JComponent.WHEN_FOCUSED).put(
                        KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ENTER, 0), "confirmArticleEnter");
                field.getActionMap().put("confirmArticleEnter", confirmArticleAction);
                field.getInputMap(JComponent.WHEN_FOCUSED).put(
                        KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_TAB, 0), "confirmArticleTab");
                field.getActionMap().put("confirmArticleTab", confirmArticleAction);
            }

            @Override
            public Component getTableCellEditorComponent(JTable table, Object value, boolean isSelected, int row, int column) {
                lookupDoneForThisEdit = false;
                Component c = super.getTableCellEditorComponent(table, value, isSelected, row, column);
                if (c instanceof JTextField) {
                    JTextField field = (JTextField) c;
                    String text = value != null ? value.toString().trim().toUpperCase(Locale.ROOT) : "";
                    if (text.isEmpty()) {
                        field.setText("AL");
                        field.setCaretPosition(field.getText().length());
                    } else {
                        field.setText(text);
                        if ("AL".equalsIgnoreCase(text.trim())) {
                            field.setCaretPosition(field.getText().length());
                        } else {
                            field.selectAll();
                        }
                    }
                }
                return c;
            }

            @Override
            public boolean stopCellEditing() {
                int editingRow = table.getEditingRow();
                int editingColumn = table.getEditingColumn();
                boolean stopped = super.stopCellEditing();
                if (stopped && !lookupDoneForThisEdit && editingColumn == 0 && editingRow >= 0) {
                    lookupDoneForThisEdit = true;
                    SwingUtilities.invokeLater(() -> lookupArticleForRow(table, editingRow));
                }
                return stopped;
            }

            @Override
            public void cancelCellEditing() {
                lookupDoneForThisEdit = true;
                super.cancelCellEditing();
            }
        }

        private void lookupArticleForRow(JTable table, int viewRow) {
            if (table == null || viewRow < 0 || viewRow >= table.getRowCount()) return;

            int modelRow = table.convertRowIndexToModel(viewRow);
            Object value = table.getModel().getValueAt(modelRow, 0);
            String article = value != null ? value.toString().trim().toUpperCase(Locale.ROOT) : "";

            @SuppressWarnings("unchecked")
            java.util.Map<Integer, String> manualArticleRows =
                    (java.util.Map<Integer, String>) table.getClientProperty("manualArticleRows");
            if (manualArticleRows == null) {
                manualArticleRows = new java.util.HashMap<Integer, String>();
                table.putClientProperty("manualArticleRows", manualArticleRows);
            }

            if (article.isEmpty() || "AL".equals(article)) {
                manualArticleRows.remove(modelRow);
                table.getModel().setValueAt("", modelRow, 0);
                table.getModel().setValueAt("", modelRow, 1);
                return;
            }

            table.getModel().setValueAt(article, modelRow, 0);

            String manualArticle = manualArticleRows.get(modelRow);
            if (article.equals(manualArticle)) return;
            manualArticleRows.remove(modelRow);

            try {
                String produit = DbOracleManager.findPartDescriptionByCode(article);
                if (produit != null) produit = produit.replace("MESCOLA", "").trim();
                table.getModel().setValueAt(produit != null ? produit : "", modelRow, 1);

                if (produit == null || produit.trim().isEmpty()) {
                    askManualArticleRow(table, viewRow, modelRow, article, manualArticleRows);
                } else {
                    moveFocusToColumn(table, modelRow, 2, true);
                }
            } catch (Exception ex) {
                table.getModel().setValueAt("", modelRow, 1);
                System.err.println("Erreur recherche article " + article + ": " + ex.getMessage());
                askManualArticleRow(table, viewRow, modelRow, article, manualArticleRows);
            }
        }

        private void askManualArticleRow(JTable table, int viewRow, int modelRow, String article,
                                         java.util.Map<Integer, String> manualArticleRows) {
            blinkTableCell(table, viewRow, 0);

            int choice = JOptionPane.showConfirmDialog(
                    SwingUtilities.getWindowAncestor(table),
                    "L'article " + article + " n'existe pas dans la base.\n"
                            + "Voulez-vous écrire cette ligne manuellement ?",
                    "Article non trouvé",
                    JOptionPane.YES_NO_OPTION,
                    JOptionPane.QUESTION_MESSAGE
            );

            if (choice == JOptionPane.YES_OPTION) {
                manualArticleRows.put(modelRow, article);
                table.getModel().setValueAt(article, modelRow, 0);
                table.getModel().setValueAt("", modelRow, 1);
                moveFocusToColumn(table, modelRow, 1, true);
            } else {
                manualArticleRows.remove(modelRow);
                table.getModel().setValueAt("", modelRow, 0);
                table.getModel().setValueAt("", modelRow, 1);
                moveFocusToColumn(table, modelRow, 0, false);
            }
        }

        private void moveFocusToColumn(JTable table, int modelRow, int modelCol, boolean selectAll) {
            if (table == null || modelRow < 0 || modelCol < 0) return;
            int viewRow = table.convertRowIndexToView(modelRow);
            int viewCol = table.convertColumnIndexToView(modelCol);
            if (viewRow < 0 || viewCol < 0) return;

            SwingUtilities.invokeLater(() -> {
                table.requestFocusInWindow();
                table.changeSelection(viewRow, viewCol, false, false);
                table.editCellAt(viewRow, viewCol);
                Component editor = table.getEditorComponent();
                if (editor != null) {
                    editor.requestFocusInWindow();
                    if (editor instanceof JTextField) {
                        JTextField field = (JTextField) editor;
                        if (selectAll) field.selectAll();
                        else if ("AL".equalsIgnoreCase(field.getText().trim())) field.setCaretPosition(field.getText().length());
                    }
                }
            });
        }

        private void blinkTableCell(JTable table, int row, int column) {
            if (table == null || row < 0 || column < 0) return;
            Rectangle rect = table.getCellRect(row, column, true);
            Timer blinkTimer = new Timer(180, null);
            blinkTimer.addActionListener(new ActionListener() {
                private int step = 0;
                @Override public void actionPerformed(ActionEvent e) {
                    if (step % 2 == 0) table.putClientProperty("blinkCell", new Point(row, column));
                    else table.putClientProperty("blinkCell", null);
                    table.repaint(rect);
                    step++;
                    if (step >= 4) {
                        table.putClientProperty("blinkCell", null);
                        table.repaint(rect);
                        blinkTimer.stop();
                    }
                }
            });
            blinkTimer.setInitialDelay(0);
            blinkTimer.start();
        }

        void setRows(List<String[]> rows) {
            model.setRows(rows);
        }

        List<String[]> getRows() {
            stopEditing();
            return model.getRowsCopy();
        }

        void addEmptyRow() {
            model.addRow(new String[COLUMNS.length]);
            int last = model.getRowCount() - 1;
            table.changeSelection(last, 0, false, false);
            table.requestFocusInWindow();
        }

        void removeSelectedRows() {
            int[] selected = table.getSelectedRows();
            if (selected == null || selected.length == 0) return;
            Arrays.sort(selected);
            for (int i = selected.length - 1; i >= 0; i--) {
                model.removeRow(table.convertRowIndexToModel(selected[i]));
            }
        }

        void stopEditing() {
            if (table.isEditing()) table.getCellEditor().stopCellEditing();
        }

        void setFilter(String text) {
            String filter = text == null ? "" : text.trim();
            if (filter.isEmpty()) {
                sorter.setRowFilter(null);
                return;
            }
            sorter.setRowFilter(RowFilter.regexFilter("(?i)" + Pattern.quote(filter), 0, 1));
        }
    }

    static class ZbecTableModel extends AbstractTableModel {
        private final List<String[]> rows = new ArrayList<String[]>();

        ZbecTableModel(List<String[]> rows) {
            setRows(rows);
        }

        void setRows(List<String[]> newRows) {
            rows.clear();
            if (newRows != null) {
                for (String[] row : newRows) rows.add(copyRow(row));
            }
            ensureMinimumRows(rows);
            fireTableDataChanged();
        }

        void addRow(String[] row) {
            rows.add(copyRow(row));
            int r = rows.size() - 1;
            fireTableRowsInserted(r, r);
        }

        void removeRow(int rowIndex) {
            if (rowIndex < 0 || rowIndex >= rows.size()) return;
            rows.remove(rowIndex);
            if (rows.size() < MIN_ROW_COUNT) rows.add(new String[COLUMNS.length]);
            fireTableDataChanged();
        }

        List<String[]> getRowsCopy() {
            List<String[]> copy = new ArrayList<String[]>();
            for (String[] row : rows) copy.add(copyRow(row));
            return copy;
        }

        public int getRowCount() { return rows.size(); }
        public int getColumnCount() { return COLUMNS.length; }
        public String getColumnName(int column) { return COLUMNS[column]; }
        public Object getValueAt(int rowIndex, int columnIndex) { return rows.get(rowIndex)[columnIndex]; }
        public boolean isCellEditable(int rowIndex, int columnIndex) { return true; }
        public void setValueAt(Object aValue, int rowIndex, int columnIndex) {
            rows.get(rowIndex)[columnIndex] = aValue == null ? "" : aValue.toString();
            fireTableCellUpdated(rowIndex, columnIndex);
        }
    }

    static class ZbecTable extends JTable {
        private final TableCellRenderer renderer = new ZbecCellRenderer();

        ZbecTable(ZbecTableModel model) {
            super(model);
            setFont(new Font("Serif", Font.PLAIN, 14));
            setRowHeight(21);
            setGridColor(new Color(210, 210, 210));
            setShowGrid(true);
            setIntercellSpacing(new Dimension(0, 0));
            setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
            setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
            setCellSelectionEnabled(true);
            setBackground(Color.WHITE);
            setFillsViewportHeight(false);
            putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);

            JTableHeader header = getTableHeader();
            header.setFont(new Font("Serif", Font.PLAIN, 14));
            header.setReorderingAllowed(false);
            header.setResizingAllowed(true);
            header.setPreferredSize(new Dimension(0, 22));
            header.setDefaultRenderer(new ZbecHeaderRenderer(header.getDefaultRenderer()));

            int[] widths = {95, 420, 85, 85, 85, 85};
            for (int i = 0; i < widths.length; i++) {
                TableColumn column = getColumnModel().getColumn(i);
                column.setPreferredWidth(widths[i]);
                column.setMinWidth(45);
            }
        }

        public TableCellRenderer getCellRenderer(int row, int column) {
            return renderer;
        }
    }

    static class ZbecCellRenderer extends DefaultTableCellRenderer {
        ZbecCellRenderer() {
            setOpaque(true);
            setFont(new Font("Serif", Font.PLAIN, 14));
        }

        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                       boolean hasFocus, int row, int column) {
            JLabel c = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            c.setText(value == null ? "" : value.toString());
            c.setHorizontalAlignment(SwingConstants.CENTER);
            c.setVerticalAlignment(SwingConstants.CENTER);
            Object blink = table.getClientProperty("blinkCell");
            boolean isBlinkCell = blink instanceof Point && ((Point) blink).x == row && ((Point) blink).y == column;
            c.setBackground(isBlinkCell ? new Color(0xFF, 0x66, 0x66) : (isSelected ? table.getSelectionBackground() : Color.WHITE));
            c.setForeground(isSelected ? table.getSelectionForeground() : Color.BLACK);
            c.setBorder(buildCellBorder(column));
            return c;
        }

        private Border buildCellBorder(int column) {
            int left = column == 0 ? 2 : 1;
            int right = 1;
            if (column == 0 || column == 1 || column == 2 || column == 3 || column == 4 || column == 5) right = 2;
            return new MatteBorder(0, left, 1, right, Color.BLACK);
        }
    }

    static class ZbecHeaderRenderer implements TableCellRenderer {
        private final TableCellRenderer delegate;

        ZbecHeaderRenderer(TableCellRenderer delegate) {
            this.delegate = delegate;
        }

        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                       boolean hasFocus, int row, int column) {
            JLabel c = (JLabel) delegate.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            c.setFont(new Font("Serif", Font.PLAIN, 14));
            c.setHorizontalAlignment(SwingConstants.CENTER);
            c.setBackground(Color.WHITE);
            c.setForeground(Color.BLACK);
            c.setBorder(buildHeaderBorder(column));
            return c;
        }

        private Border buildHeaderBorder(int column) {
            int left = column == 0 ? 2 : 1;
            int right = 2;
            return new MatteBorder(2, left, 2, right, Color.BLACK);
        }
    }

    static class UppercaseDocumentFilter extends DocumentFilter {
        @Override
        public void insertString(FilterBypass fb, int offset, String string, AttributeSet attr) throws BadLocationException {
            replace(fb, offset, 0, string, attr);
        }

        @Override
        public void replace(FilterBypass fb, int offset, int length, String text, AttributeSet attrs) throws BadLocationException {
            if (text == null) text = "";
            super.replace(fb, offset, length, text.toUpperCase(Locale.ROOT), attrs);
        }
    }

}
