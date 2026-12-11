package PM;

import SVC.DbOracleManager;

import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.io.File;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Form Swing che sostituisce il template Excel "open_orders_extraction"
 * (connessione ODBC "DSN=poker" -> POKER.DBMV_ORDPAV_CHECK_VILLA).
 *
 * La connessione ora passa da {@link DbOracleManager#getConnection()} (JDBC thin),
 * quindi non serve piu' alcun DSN ODBC sul PC.
 *
 * Funzioni: aggiorna (come il refreshOnLoad di Excel), filtro rapido su tutte le
 * colonne, filtro "solo righe aperte", export CSV apribile in Excel.
 * La tabella pivot del template non e' replicata: si fa aprendo il CSV in Excel.
 */
public class OpenOrdersForm extends JFrame {

    // Da incrementare a ogni modifica del form.
    private static final String VERSION = "V1.3";

    private static final String VIEW = "POKER.DBMV_ORDPAV_CHECK_VILLA";

    // Stesse colonne, nello stesso ordine, della query del template Excel.
    private static final String[] COLUMNS = {
        "CU_GROUPING", "CUST_TYPE", "ORDER_USER_INS", "ORDER_USER", "EXE", "PROT", "NUM",
        "ORDER_TYPE", "ORDER_DATE", "CLOSED", "AGENT", "DESC_AGENT", "VENDOR", "DESC_VENDOR",
        "CUSTOMER", "CUST_DESCR", "CUST_CITY", "CUST_COUNTRY", "CONTRACT", "REFER", "CURRENCY",
        "CHANG", "LINE", "FAMILY", "ITEM", "PARTI_G1", "ITEM_CARACT", "PARTI_G2", "PARTI_G3",
        "PARTI_G4", "FORMAT_DESC", "PARTI_G6", "TICKNESS", "DESCRIPTION", "BATCH", "UM",
        "ORDER_QTY", "PRICE", "EUROS_PRICE", "ORDER_AMOUNT", "ORDER_EUROS_AMOUNT",
        "DELIVERED_QTY", "DELIVERED_EUROS_AMOUNT", "QUANTITY_TO_DELIVER", "EUROS_TO_DELIVER",
        "TYPE_LINE", "DELIVERY_DATE", "YEAR_DELIV", "MONTH_DELIV", "CLOSE_LINE"
    };

    private static final String SQL = buildSql();

    private static String buildSql() {
        StringBuilder sb = new StringBuilder("SELECT ");
        for (int i = 0; i < COLUMNS.length; i++) {
            if (i > 0) sb.append(", ");
            sb.append(COLUMNS[i]);
        }
        return sb.append(" FROM ").append(VIEW).toString();
    }

    private final OrdersModel model = new OrdersModel();
    private final JTable table = new JTable(model);
    private final TableRowSorter<OrdersModel> sorter = new TableRowSorter<>(model);
    private final JTextField filterField = new JTextField(22);
    private final JCheckBox onlyOpen = new JCheckBox("Solo righe aperte");
    private final JComboBox<String> colCombo = new JComboBox<>(COLUMNS);
    private final JComboBox<String> valCombo = new JComboBox<>();
    private List<String> valChoices = new ArrayList<>();
    private boolean updatingCombo = false;
    private static final String[] DATE_COLUMNS = {"ORDER_DATE", "DELIVERY_DATE"};
    private static final SimpleDateFormat DATE_FMT = newDateFmt();
    private final JComboBox<String> dateCombo = new JComboBox<>(DATE_COLUMNS);
    private final JTextField dateFrom = new JTextField(8);
    private final JTextField dateTo = new JTextField(8);
    private final JButton refreshBtn = new JButton("Aggiorna");
    private final JButton exportBtn = new JButton("Esporta CSV");
    private final JLabel status = new JLabel(" ");

    public OpenOrdersForm() {
        super("Open orders extraction - " + VERSION);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(1300, 700);
        setLocationRelativeTo(null);

        table.setRowSorter(sorter);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        table.setFillsViewportHeight(true);
        table.setDefaultRenderer(Date.class, new DateRenderer());
        table.setDefaultRenderer(Double.class, new NumberRenderer());

        JPanel top = new JPanel(new GridLayout(2, 1));
        JPanel row1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        JPanel row2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        top.add(row1);
        top.add(row2);
        row2.add(new JLabel("Data su:"));
        row2.add(dateCombo);
        row2.add(new JLabel("dal"));
        dateFrom.setToolTipText("gg/mm/aaaa (vuoto = nessun limite)");
        row2.add(dateFrom);
        row2.add(new JLabel("al"));
        dateTo.setToolTipText("gg/mm/aaaa (vuoto = nessun limite)");
        row2.add(dateTo);
        JButton clearDates = new JButton("Azzera date");
        row2.add(clearDates);
        clearDates.addActionListener(e -> { dateFrom.setText(""); dateTo.setText(""); });
        dateCombo.addActionListener(e -> applyFilter());
        javax.swing.event.DocumentListener dl = new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent e) { applyFilter(); }
            public void removeUpdate(javax.swing.event.DocumentEvent e) { applyFilter(); }
            public void changedUpdate(javax.swing.event.DocumentEvent e) { applyFilter(); }
        };
        dateFrom.getDocument().addDocumentListener(dl);
        dateTo.getDocument().addDocumentListener(dl);

        row1.add(refreshBtn);
        row1.add(new JLabel("Filtro:"));
        row1.add(filterField);
        row1.add(new JLabel("Colonna:"));
        colCombo.setSelectedItem("CUST_COUNTRY");
        row1.add(colCombo);
        row1.add(new JLabel("Valore:"));
        valCombo.setEditable(true);
        valCombo.setPrototypeDisplayValue("XXXXXXXXXXXXXXXXXXXX");
        row1.add(valCombo);
        row1.add(onlyOpen);
        row1.add(exportBtn);

        JPanel bottom = new JPanel(new BorderLayout());
        bottom.setBorder(BorderFactory.createEmptyBorder(3, 8, 3, 8));
        bottom.add(status, BorderLayout.WEST);
        bottom.add(new JLabel(VERSION), BorderLayout.EAST);

        add(top, BorderLayout.NORTH);
        add(new JScrollPane(table), BorderLayout.CENTER);
        add(bottom, BorderLayout.SOUTH);

        refreshBtn.addActionListener(e -> refresh());
        exportBtn.addActionListener(e -> exportCsv());
        onlyOpen.addActionListener(e -> applyFilter());
        filterField.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent e) { applyFilter(); }
            public void removeUpdate(javax.swing.event.DocumentEvent e) { applyFilter(); }
            public void changedUpdate(javax.swing.event.DocumentEvent e) { applyFilter(); }
        });

        colCombo.addActionListener(e -> { fillValues(); applyFilter(); });
        valCombo.addActionListener(e -> { if (!updatingCombo) applyFilter(); });
        ((JTextField) valCombo.getEditor().getEditorComponent()).getDocument()
                .addDocumentListener(new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent e) { if (!updatingCombo) applyFilter(); }
            public void removeUpdate(javax.swing.event.DocumentEvent e) { if (!updatingCombo) applyFilter(); }
            public void changedUpdate(javax.swing.event.DocumentEvent e) { if (!updatingCombo) applyFilter(); }
        });

        // Come refreshOnLoad="1" del template Excel.
        SwingUtilities.invokeLater(this::refresh);
    }

    // ------------------------------------------------------------------ dati

    private void refresh() {
        refreshBtn.setEnabled(false);
        exportBtn.setEnabled(false);
        status.setText("Caricamento da Oracle...");
        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));

        new SwingWorker<Loaded, Void>() {
            @Override protected Loaded doInBackground() throws Exception {
                try (Connection c = DbOracleManager.getConnection();
                     PreparedStatement ps = c.prepareStatement(SQL)) {
                    ps.setFetchSize(500);
                    try (ResultSet rs = ps.executeQuery()) {
                        return load(rs);
                    }
                }
            }

            @Override protected void done() {
                setCursor(Cursor.getDefaultCursor());
                refreshBtn.setEnabled(true);
                exportBtn.setEnabled(true);
                try {
                    Loaded l = get();
                    model.setData(l.classes, l.rows);
                    sizeColumns();
                    fillValues();
                    applyFilter();
                    status.setText(l.rows.size() + " righe - aggiornato "
                            + new SimpleDateFormat("dd/MM/yyyy HH:mm:ss").format(new Date()));
                } catch (Exception ex) {
                    Throwable t = ex.getCause() != null ? ex.getCause() : ex;
                    status.setText("Errore: " + t.getMessage());
                    JOptionPane.showMessageDialog(OpenOrdersForm.this,
                            "Errore di connessione/lettura Oracle:\n" + t.getMessage(),
                            "Errore", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private static final class Loaded {
        final Class<?>[] classes;
        final List<Object[]> rows;
        Loaded(Class<?>[] classes, List<Object[]> rows) { this.classes = classes; this.rows = rows; }
    }

    private static Loaded load(ResultSet rs) throws SQLException {
        ResultSetMetaData md = rs.getMetaData();
        int n = COLUMNS.length;
        Class<?>[] classes = new Class<?>[n];
        for (int i = 0; i < n; i++) {
            switch (md.getColumnType(i + 1)) {
                case java.sql.Types.DATE:
                case java.sql.Types.TIMESTAMP:
                case java.sql.Types.TIMESTAMP_WITH_TIMEZONE:
                    classes[i] = Date.class; break;
                case java.sql.Types.NUMERIC:
                case java.sql.Types.DECIMAL:
                case java.sql.Types.INTEGER:
                case java.sql.Types.BIGINT:
                case java.sql.Types.SMALLINT:
                case java.sql.Types.DOUBLE:
                case java.sql.Types.FLOAT:
                case java.sql.Types.REAL:
                    classes[i] = Double.class; break;
                default:
                    classes[i] = String.class;
            }
        }
        List<Object[]> rows = new ArrayList<>();
        while (rs.next()) {
            Object[] row = new Object[n];
            for (int i = 0; i < n; i++) {
                if (classes[i] == Date.class) {
                    Timestamp ts = rs.getTimestamp(i + 1);
                    row[i] = ts == null ? null : new Date(ts.getTime());
                } else if (classes[i] == Double.class) {
                    BigDecimal bd = rs.getBigDecimal(i + 1);
                    row[i] = bd == null ? null : bd.doubleValue();
                } else {
                    String s = rs.getString(i + 1);
                    row[i] = s == null ? null : s.trim();
                }
            }
            rows.add(row);
        }
        return new Loaded(classes, rows);
    }

    // ---------------------------------------------------------------- filtri

    private void applyFilter() {
        List<RowFilter<OrdersModel, Integer>> filters = new ArrayList<>();
        String text = filterField.getText().trim();
        if (!text.isEmpty()) {
            filters.add(RowFilter.regexFilter("(?i)" + Pattern.quote(text)));
        }
        // Filtro per colonna: valore scelto dalla lista = uguale (es. ITA solo ITA);
        // testo digitato a mano e non in lista = "contiene".
        final int col = colCombo.getSelectedIndex();
        Object sel = valCombo.getEditor().getItem();
        final String val = sel == null ? "" : sel.toString().trim();
        if (col >= 0 && !val.isEmpty()) {
            final boolean exact = valChoices.contains(val);
            filters.add(new RowFilter<OrdersModel, Integer>() {
                @Override public boolean include(Entry<? extends OrdersModel, ? extends Integer> e) {
                    String s = e.getStringValue(col);
                    if (s == null) s = "";
                    return exact ? s.trim().equalsIgnoreCase(val)
                                 : s.toLowerCase(Locale.ROOT).contains(val.toLowerCase(Locale.ROOT));
                }
            });
        }
        // Filtro per intervallo di date (gg/mm/aaaa, estremi inclusi).
        final Date from = parseDate(dateFrom, false);
        final Date to = parseDate(dateTo, true);
        if (from != null || to != null) {
            final int dcol = indexOfColumn((String) dateCombo.getSelectedItem());
            filters.add(new RowFilter<OrdersModel, Integer>() {
                @Override public boolean include(Entry<? extends OrdersModel, ? extends Integer> e) {
                    Date d = toDate(e.getValue(dcol));
                    if (d == null) return false;
                    return (from == null || !d.before(from)) && (to == null || !d.after(to));
                }
            });
        }
        if (onlyOpen.isSelected()) {
            // CLOSE_LINE e' l'ultima colonna: considera "aperta" una riga non chiusa.
            final int idx = COLUMNS.length - 1;
            filters.add(new RowFilter<OrdersModel, Integer>() {
                @Override public boolean include(Entry<? extends OrdersModel, ? extends Integer> e) {
                    String v = e.getStringValue(idx);
                    return v == null || v.trim().isEmpty() || "N".equalsIgnoreCase(v.trim()) || "0".equals(v.trim());
                }
            });
        }
        sorter.setRowFilter(filters.isEmpty() ? null : RowFilter.andFilter(filters));
        status.setText(table.getRowCount() + " / " + model.getRowCount() + " righe visibili");
    }

    private static SimpleDateFormat newDateFmt() {
        SimpleDateFormat f = new SimpleDateFormat("dd/MM/yyyy");
        f.setLenient(false);
        return f;
    }

    private static int indexOfColumn(String name) {
        for (int i = 0; i < COLUMNS.length; i++) if (COLUMNS[i].equals(name)) return i;
        return -1;
    }

    /** Legge una data gg/mm/aaaa dal campo; vuoto o non valida = nessun limite (campo in rosso). */
    private Date parseDate(JTextField f, boolean endOfDay) {
        String t = f.getText().trim();
        f.setBackground(Color.WHITE);
        if (t.isEmpty()) return null;
        try {
            Date d;
            synchronized (DATE_FMT) { d = DATE_FMT.parse(t); }
            if (endOfDay) d = new Date(d.getTime() + 24L * 3600 * 1000 - 1);
            return d;
        } catch (java.text.ParseException ex) {
            f.setBackground(new Color(255, 200, 200));
            return null;
        }
    }

    /** Il valore puo' essere Date (colonna DATE Oracle) oppure testo gg/mm/aaaa, gg/mm/aa o aaaa-mm-gg. */
    private static Date toDate(Object v) {
        if (v == null) return null;
        if (v instanceof Date) return (Date) v;
        String s = v.toString().trim();
        if (s.length() > 10) s = s.substring(0, 10);
        for (String p : new String[] {"dd/MM/yyyy", "dd/MM/yy", "yyyy-MM-dd"}) {
            try {
                SimpleDateFormat f = new SimpleDateFormat(p);
                f.setLenient(false);
                return f.parse(s);
            } catch (java.text.ParseException ignore) { }
        }
        return null;
    }

    /** Riempie la lista "Valore" con i valori distinti della colonna scelta. */
    private void fillValues() {
        int col = colCombo.getSelectedIndex();
        java.util.TreeSet<String> distinct = new java.util.TreeSet<>();
        if (col >= 0) {
            for (int r = 0; r < model.getRowCount(); r++) {
                Object v = model.getValueAt(r, col);
                if (v != null && !(v instanceof Date) && !v.toString().trim().isEmpty()) {
                    distinct.add(v.toString().trim());
                }
            }
        }
        updatingCombo = true;
        try {
            valChoices = new ArrayList<>(distinct);
            valCombo.removeAllItems();
            for (String s : distinct) valCombo.addItem(s);
            valCombo.setSelectedItem("");   // vuoto = nessun filtro
        } finally {
            updatingCombo = false;
        }
    }

    private void sizeColumns() {
        for (int c = 0; c < table.getColumnCount(); c++) {
            int w = Math.max(70, COLUMNS[c].length() * 8 + 16);
            int sample = Math.min(model.getRowCount(), 200);
            for (int r = 0; r < sample; r++) {
                Object v = model.getValueAt(r, c);
                if (v != null) w = Math.max(w, Math.min(280, v.toString().length() * 7 + 12));
            }
            table.getColumnModel().getColumn(c).setPreferredWidth(w);
        }
    }

    // ---------------------------------------------------------------- export

    private void exportCsv() {
        JFileChooser fc = new JFileChooser();
        fc.setSelectedFile(new File("open_orders_"
                + new SimpleDateFormat("yyyyMMdd_HHmm").format(new Date()) + ".csv"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File f = fc.getSelectedFile();
        if (!f.getName().toLowerCase(Locale.ROOT).endsWith(".csv")) f = new File(f.getPath() + ".csv");

        SimpleDateFormat df = new SimpleDateFormat("dd/MM/yyyy");
        DecimalFormat nf = new DecimalFormat("0.######", DecimalFormatSymbols.getInstance(Locale.ITALY));
        nf.setGroupingUsed(false);

        // BOM UTF-8 + separatore ';' : Excel (locale IT/FR/LU) lo apre direttamente.
        try (PrintWriter w = new PrintWriter(new OutputStreamWriter(
                new java.io.FileOutputStream(f), StandardCharsets.UTF_8))) {
            w.print('﻿');
            w.print(String.join(";", COLUMNS));
            w.print("\r\n");
            for (int r = 0; r < table.getRowCount(); r++) {
                int mr = table.convertRowIndexToModel(r);
                StringBuilder sb = new StringBuilder();
                for (int c = 0; c < COLUMNS.length; c++) {
                    if (c > 0) sb.append(';');
                    Object v = model.getValueAt(mr, c);
                    String s;
                    if (v == null) s = "";
                    else if (v instanceof Date) s = df.format((Date) v);
                    else if (v instanceof Double) s = nf.format((Double) v);
                    else s = v.toString();
                    if (s.indexOf(';') >= 0 || s.indexOf('"') >= 0 || s.indexOf('\n') >= 0 || s.indexOf('\r') >= 0) {
                        s = '"' + s.replace("\"", "\"\"") + '"';
                    }
                    sb.append(s);
                }
                w.print(sb.append("\r\n"));
            }
            if (w.checkError()) throw new IOException("scrittura fallita");
            status.setText("Esportato: " + f.getAbsolutePath());
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, "Errore export:\n" + ex.getMessage(),
                    "Errore", JOptionPane.ERROR_MESSAGE);
        }
    }

    // --------------------------------------------------------- model/renderer

    private static final class OrdersModel extends AbstractTableModel {
        private Class<?>[] classes = new Class<?>[COLUMNS.length];
        private List<Object[]> rows = new ArrayList<>();

        OrdersModel() { java.util.Arrays.fill(classes, String.class); }

        void setData(Class<?>[] classes, List<Object[]> rows) {
            this.classes = classes;
            this.rows = rows;
            fireTableStructureChanged();
        }

        @Override public int getRowCount() { return rows.size(); }
        @Override public int getColumnCount() { return COLUMNS.length; }
        @Override public String getColumnName(int c) { return COLUMNS[c]; }
        @Override public Class<?> getColumnClass(int c) { return classes[c]; }
        @Override public Object getValueAt(int r, int c) { return rows.get(r)[c]; }
    }

    private static final class DateRenderer extends DefaultTableCellRenderer {
        private final SimpleDateFormat f = new SimpleDateFormat("dd/MM/yyyy");
        @Override protected void setValue(Object v) { setText(v instanceof Date ? f.format((Date) v) : ""); }
    }

    private static final class NumberRenderer extends DefaultTableCellRenderer {
        private final DecimalFormat f = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.ITALY));
        NumberRenderer() { setHorizontalAlignment(SwingConstants.RIGHT); }
        @Override protected void setValue(Object v) { setText(v instanceof Number ? f.format(((Number) v).doubleValue()) : ""); }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new OpenOrdersForm().setVisible(true));
    }
}
