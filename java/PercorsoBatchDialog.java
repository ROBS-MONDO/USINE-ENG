package MES;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Arc2D;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * "Percorso del batch": la scheda completa di un batch di produzione, dall'inizio alla fine.
 *
 * Mostra, per un batch (N. LOT del foglio di produzione): riepilogo e indicatori, anomalie,
 * linea del tempo per zona, materie prime usate (previsto/pesato), scostamenti, operatori,
 * genealogia dei lotti a monte (fornitore, bolla, lotto fornitore, scadenza, validazione) ed
 * esportazione (CSV, report HTML stampabile).
 *
 * La finestra non accede al database: riceve un oggetto {@link Dati} gia' caricato (da
 * TracciabilitaManager, fuori dal thread grafico). I dati non ancora disponibili (ciclo Banbury,
 * qualita', spedizione) hanno la loro sezione pronta nella scheda "Altri dati".
 */
public class PercorsoBatchDialog extends JDialog {

    // ------------------------------------------------------------------
    // Dati in ingresso
    // ------------------------------------------------------------------

    /** Una pesata/dose registrata per il batch, con i dati del lotto usato. */
    public static final class Dose {
        public String id = "";
        public String dataOra = "";        // yyyy-MM-dd HH:mm:ss
        public String zona = "";
        public String codiceMp = "";
        public String descrizione = "";
        public String lottoInterno = "";
        public String lottoFornitore = "";
        public String fornitore = "";
        public String bolla = "";
        public String scadenza = "";
        public String statoLotto = "";
        public String validatoDa = "";
        public String um = "G";
        public String esito = "";
        public String operatore = "";
        public double prevista;
        public double min;
        public double max;
        public double pesata;
        public boolean manuale;

        LocalDateTime quando() {
            try {
                String s = dataOra == null ? "" : dataOra.trim();
                if (s.length() < 19) return null;
                return LocalDateTime.parse(s.substring(0, 19).replace(' ', 'T'));
            } catch (Exception ex) {
                return null;
            }
        }

        double pesataKg() { return inKg(pesata, um); }
        double previstaKg() { return inKg(prevista, um); }
        boolean fuoriTol() { return esito.toUpperCase(Locale.ROOT).contains("FUORI"); }
        boolean parziale() { return esito.toUpperCase(Locale.ROOT).contains("PARZIALE"); }
        boolean deroga() { return esito.toUpperCase(Locale.ROOT).contains("DEROGA"); }
        boolean ok() { return !fuoriTol() && !parziale(); }
        /** Scostamento % rispetto al previsto; NaN se il previsto non c'e'. */
        double scostPct() { return prevista > 0 ? (pesata - prevista) / prevista * 100.0 : Double.NaN; }
    }

    /** Intestazione del batch e tutte le sue dosi. */
    public static final class Dati {
        public String batch = "";
        public String distinta = "";
        public String revisione = "";
        public String stato = "";
        public String creato = "";
        public String chiuso = "";
        public int numMescole;
        public final List<Dose> dosi = new ArrayList<>();
    }

    private static double inKg(double v, String um) {
        String u = um == null ? "" : um.trim().toUpperCase(Locale.ROOT);
        switch (u) {
            case "G": return v / 1000.0;
            case "MG": return v / 1_000_000.0;
            case "T": return v * 1000.0;
            default: return v;   // KG e unita' non convertibili (L, PZ...): si lasciano cosi'
        }
    }

    // ------------------------------------------------------------------
    // Tavolozza e formati
    // ------------------------------------------------------------------

    private static final Color VERDE = new Color(46, 125, 50);
    private static final Color AMBRA = new Color(230, 126, 0);
    private static final Color ROSSO = new Color(198, 40, 40);
    private static final Color BLU = new Color(25, 118, 210);
    private static final Color BLU_CHIARO = new Color(144, 190, 240);
    private static final Color GRIGIO = new Color(120, 120, 120);
    private static final Color GRIGLIA = new Color(225, 225, 225);
    private static final Font F_BASE = new Font("SansSerif", Font.PLAIN, 13);
    private static final Font F_BOLD = new Font("SansSerif", Font.BOLD, 13);
    private static final DateTimeFormatter ORA = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final DateTimeFormatter ORA_BREVE = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DATA_ORA = DateTimeFormatter.ofPattern("dd/MM HH:mm");

    private static Color coloreDose(Dose d) {
        if (d.fuoriTol()) return ROSSO;
        if (d.parziale() || d.deroga()) return AMBRA;
        return VERDE;
    }

    private static String num(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format(Locale.ROOT, "%.3f", v);
    }

    private static String kg(double v) {
        return String.format(Locale.ROOT, "%,.2f kg", v).replace(',', ' ');
    }

    private static String durata(Duration d) {
        long m = d.toMinutes();
        if (m < 1) return d.getSeconds() + " s";
        if (m < 60) return m + " min";
        return (m / 60) + " h " + String.format("%02d", m % 60) + " min";
    }

    // ------------------------------------------------------------------
    // Statistiche calcolate una volta sola
    // ------------------------------------------------------------------

    private final Dati dati;
    private final List<Dose> dosi;     // in ordine cronologico
    private int nOk, nFuori, nParziali, nManuali, nDeroghe, nNonValidati;
    private double totPrevistoKg, totPesatoKg;
    private LocalDateTime primo, ultimo;
    private final Set<String> operatori = new LinkedHashSet<>();
    private final Set<String> zone = new LinkedHashSet<>();
    private final Set<String> lottiInterni = new LinkedHashSet<>();
    private final Set<String> fornitori = new LinkedHashSet<>();
    private final Set<String> materie = new LinkedHashSet<>();
    private final List<String> anomalie = new ArrayList<>();

    public PercorsoBatchDialog(Frame owner, Dati dati) {
        super(owner, "Percorso del batch " + dati.batch, false);
        this.dati = dati;
        this.dosi = new ArrayList<>(dati.dosi);
        this.dosi.sort(Comparator.comparing((Dose d) -> d.quando() == null ? LocalDateTime.MAX : d.quando())
                .thenComparing(d -> d.id));
        calcola();

        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        JTabbedPane tabs = new JTabbedPane();
        tabs.setFont(new Font("SansSerif", Font.BOLD, 14));
        tabs.addTab("Riepilogo", buildRiepilogo());
        tabs.addTab("Linea del tempo", buildTimeline());
        tabs.addTab("Materie prime", buildMaterie());
        tabs.addTab("Genealogia lotti", buildGenealogia());
        tabs.addTab("Operatori e zone", buildOperatori());
        tabs.addTab("Cronologia dosi", buildCronologia());
        tabs.addTab("Altri dati", buildAltriDati());

        JPanel root = new JPanel(new BorderLayout(0, 0));
        root.add(buildIntestazione(), BorderLayout.NORTH);
        root.add(tabs, BorderLayout.CENTER);
        root.add(buildBarraBottoni(), BorderLayout.SOUTH);
        setContentPane(root);

        Dimension schermo = Toolkit.getDefaultToolkit().getScreenSize();
        setSize(Math.min(1300, schermo.width - 60), Math.min(820, schermo.height - 80));
        setLocationRelativeTo(owner);
    }

    private void calcola() {
        for (Dose d : dosi) {
            if (d.fuoriTol()) nFuori++;
            else if (d.parziale()) nParziali++;
            else nOk++;
            if (d.manuale) nManuali++;
            if (d.deroga()) nDeroghe++;
            if (!d.statoLotto.isEmpty() && !"OK".equalsIgnoreCase(d.statoLotto)) nNonValidati++;
            totPrevistoKg += d.previstaKg();
            totPesatoKg += d.pesataKg();
            if (!d.operatore.isEmpty()) operatori.add(d.operatore);
            if (!d.zona.isEmpty()) zone.add(d.zona);
            if (!d.lottoInterno.isEmpty()) lottiInterni.add(d.lottoInterno);
            if (!d.fornitore.isEmpty()) fornitori.add(d.fornitore);
            if (!d.codiceMp.isEmpty()) materie.add(d.codiceMp);
            LocalDateTime q = d.quando();
            if (q != null) {
                if (primo == null || q.isBefore(primo)) primo = q;
                if (ultimo == null || q.isAfter(ultimo)) ultimo = q;
            }
        }
        if (nFuori > 0) anomalie.add(nFuori + (nFuori == 1 ? " dose fuori tolleranza" : " dosi fuori tolleranza"));
        if (nParziali > 0) anomalie.add(nParziali + (nParziali == 1 ? " dose parziale" : " dosi parziali")
                + " (completata con piu' pesate)");
        if (nManuali > 0) anomalie.add(nManuali + (nManuali == 1 ? " peso digitato" : " pesi digitati")
                + " a mano (non letto dalla bilancia)");
        if (nDeroghe > 0) anomalie.add(nDeroghe + (nDeroghe == 1 ? " deroga FEFO" : " deroghe FEFO")
                + " (usato un lotto diverso dal piu' vecchio)");
        if (nNonValidati > 0) anomalie.add(nNonValidati + (nNonValidati == 1 ? " dose con lotto" : " dosi con lotto")
                + " non validato/bloccato");
        LocalDateTime riferimento = primo == null ? LocalDateTime.now() : primo;
        for (Dose d : dosi) {
            try {
                if (!d.scadenza.isEmpty() && java.time.LocalDate.parse(d.scadenza.substring(0, 10))
                        .isBefore(riferimento.toLocalDate())) {
                    anomalie.add("Lotto " + d.lottoInterno + " (" + d.codiceMp + ") scaduto il " + d.scadenza
                            + " ma usato il " + d.dataOra.substring(0, 10));
                }
            } catch (Exception ignored) {
            }
        }
        if (dosi.isEmpty()) anomalie.add("Nessuna dose registrata per questo batch");
    }

    // ------------------------------------------------------------------
    // Intestazione e bottoni
    // ------------------------------------------------------------------

    private JComponent buildIntestazione() {
        JPanel p = new JPanel(new BorderLayout(12, 0));
        p.setBorder(new EmptyBorder(10, 14, 10, 14));
        p.setBackground(new Color(34, 52, 74));

        JLabel titolo = new JLabel("Batch " + dati.batch);
        titolo.setFont(new Font("SansSerif", Font.BOLD, 24));
        titolo.setForeground(Color.WHITE);

        StringBuilder sub = new StringBuilder();
        if (!dati.distinta.isEmpty()) {
            sub.append("Distinta ").append(dati.distinta);
            if (!dati.revisione.isEmpty()) sub.append(" rev. ").append(dati.revisione);
        } else {
            sub.append("Distinta non registrata");
        }
        if (dati.numMescole > 0) sub.append("   |   ").append(dati.numMescole).append(" mescole");
        if (primo != null) {
            sub.append("   |   ").append(primo.format(DATA_ORA));
            if (ultimo != null && !ultimo.equals(primo)) sub.append(" → ").append(ultimo.format(DATA_ORA));
        }
        JLabel sottotitolo = new JLabel(sub.toString());
        sottotitolo.setFont(new Font("SansSerif", Font.PLAIN, 14));
        sottotitolo.setForeground(new Color(200, 214, 232));

        JPanel testo = new JPanel(new GridLayout(2, 1));
        testo.setOpaque(false);
        testo.add(titolo);
        testo.add(sottotitolo);
        p.add(testo, BorderLayout.CENTER);

        // Esito globale: colore e frase in base ai controlli.
        String frase;
        Color col;
        if (dosi.isEmpty()) { frase = "NESSUNA DOSE"; col = GRIGIO; }
        else if (nFuori > 0 || nNonValidati > 0) { frase = "DA VERIFICARE"; col = ROSSO; }
        else if (nParziali > 0 || nManuali > 0 || nDeroghe > 0) { frase = "CON NOTE"; col = AMBRA; }
        else { frase = "CONFORME"; col = VERDE; }
        JLabel chip = new JLabel(frase, SwingConstants.CENTER);
        chip.setFont(new Font("SansSerif", Font.BOLD, 15));
        chip.setForeground(Color.WHITE);
        chip.setOpaque(true);
        chip.setBackground(col);
        chip.setBorder(new EmptyBorder(8, 18, 8, 18));
        JPanel dx = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 6));
        dx.setOpaque(false);
        if (!dati.stato.isEmpty()) {
            JLabel st = new JLabel("Stato batch: " + dati.stato + "   ");
            st.setForeground(new Color(200, 214, 232));
            st.setFont(F_BASE);
            dx.add(st);
        }
        dx.add(chip);
        p.add(dx, BorderLayout.EAST);
        return p;
    }

    private JComponent buildBarraBottoni() {
        JButton csv = new JButton("Esporta CSV (Excel)");
        csv.addActionListener(e -> esporta(false));
        JButton html = new JButton("Report stampabile (HTML)");
        html.addActionListener(e -> esporta(true));
        JButton chiudi = new JButton("Chiudi");
        chiudi.addActionListener(e -> dispose());
        JPanel p = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        p.add(csv);
        p.add(html);
        p.add(chiudi);
        return p;
    }

    // ------------------------------------------------------------------
    // 1. Riepilogo
    // ------------------------------------------------------------------

    private JComponent kpi(String valore, String etichetta, Color accento) {
        JPanel c = new JPanel(new BorderLayout());
        c.setBackground(Color.WHITE);
        c.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 5, 0, 0, accento),
                BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(new Color(215, 215, 215)),
                        new EmptyBorder(8, 12, 8, 12))));
        JLabel v = new JLabel(valore);
        v.setFont(new Font("SansSerif", Font.BOLD, 22));
        v.setForeground(accento);
        JLabel e = new JLabel(etichetta);
        e.setFont(F_BASE);
        e.setForeground(GRIGIO);
        c.add(v, BorderLayout.CENTER);
        c.add(e, BorderLayout.SOUTH);
        return c;
    }

    private JComponent buildRiepilogo() {
        int n = dosi.size();
        double pctOk = n == 0 ? 0 : 100.0 * nOk / n;
        double scostTot = totPrevistoKg > 0 ? (totPesatoKg - totPrevistoKg) / totPrevistoKg * 100 : Double.NaN;
        String durataTxt = primo != null && ultimo != null ? durata(Duration.between(primo, ultimo)) : "-";

        JPanel kpis = new JPanel(new GridLayout(2, 4, 10, 10));
        kpis.add(kpi(String.valueOf(n), "dosi registrate", BLU));
        kpis.add(kpi(kg(totPesatoKg), "pesato (previsto " + kg(totPrevistoKg) + ")", BLU));
        kpis.add(kpi(String.format(Locale.ROOT, "%.0f %%", pctOk), "dosi in tolleranza",
                nFuori == 0 ? VERDE : ROSSO));
        kpis.add(kpi(Double.isNaN(scostTot) ? "-" : String.format(Locale.ROOT, "%+.2f %%", scostTot),
                "scostamento totale", Math.abs(scostTot) > 1 ? AMBRA : VERDE));
        kpis.add(kpi(durataTxt, "durata del prelievo", BLU));
        kpis.add(kpi(materie.size() + " MP / " + lottiInterni.size() + " lotti", "materie e lotti usati", BLU));
        kpis.add(kpi(fornitori.size() + " fornitori", "origine dei materiali", BLU));
        kpis.add(kpi(operatori.size() + " operatori / " + zone.size() + " zone", "persone e zone coinvolte", BLU));

        // Anomalie
        JPanel an = new JPanel();
        an.setLayout(new BoxLayout(an, BoxLayout.Y_AXIS));
        an.setBorder(BorderFactory.createTitledBorder("Controlli e anomalie"));
        boolean tuttoBene = anomalie.isEmpty();
        if (tuttoBene) {
            an.add(riga("Nessuna anomalia: tutte le dosi in tolleranza, lotti validati, pesi letti dalla bilancia.", VERDE));
        } else {
            for (String a : anomalie) {
                boolean grave = a.contains("fuori tolleranza") || a.contains("non validato") || a.contains("scaduto")
                        || a.startsWith("Nessuna dose");
                an.add(riga(a, grave ? ROSSO : AMBRA));
            }
        }

        JPanel destra = new JPanel(new GridLayout(1, 2, 10, 0));
        destra.add(new DonutChart("Esito delle dosi",
                new String[]{"In tolleranza", "Parziali / deroga FEFO", "Fuori tolleranza"},
                new double[]{countOk(), countAvviso(), nFuori}, new Color[]{VERDE, AMBRA, ROSSO}));
        Map<String, Double> perOp = new LinkedHashMap<>();
        for (Dose d : dosi) perOp.merge(d.operatore.isEmpty() ? "(non indicato)" : d.operatore, d.pesataKg(), Double::sum);
        destra.add(new HBarChart("Peso movimentato per operatore (kg)", new ArrayList<>(perOp.keySet()),
                new String[]{"kg"}, new Color[]{BLU}, valori(perOp)));
        destra.setPreferredSize(new Dimension(100, 250));

        JPanel p = new JPanel(new BorderLayout(10, 10));
        p.setBorder(new EmptyBorder(12, 12, 12, 12));
        JPanel alto = new JPanel(new BorderLayout(10, 10));
        alto.add(kpis, BorderLayout.NORTH);
        alto.add(an, BorderLayout.CENTER);
        p.add(alto, BorderLayout.NORTH);
        p.add(destra, BorderLayout.CENTER);
        return new JScrollPane(p, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
    }

    private int countOk() {
        int c = 0;
        for (Dose d : dosi) if (d.ok() && !d.deroga()) c++;
        return c;
    }

    private int countAvviso() {
        int c = 0;
        for (Dose d : dosi) if (!d.fuoriTol() && (d.parziale() || d.deroga())) c++;
        return c;
    }

    private static double[][] valori(Map<String, Double> m) {
        double[] v = new double[m.size()];
        int i = 0;
        for (double x : m.values()) v[i++] = x;
        return new double[][]{v};
    }

    private static JComponent riga(String testo, Color colore) {
        JLabel l = new JLabel("●  " + testo);
        l.setFont(F_BASE);
        l.setForeground(colore);
        l.setBorder(new EmptyBorder(2, 6, 2, 6));
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    // ------------------------------------------------------------------
    // 2. Linea del tempo
    // ------------------------------------------------------------------

    private JComponent buildTimeline() {
        JPanel p = new JPanel(new BorderLayout(8, 8));
        p.setBorder(new EmptyBorder(10, 10, 10, 10));
        TimelineChart tl = new TimelineChart();
        tl.setPreferredSize(new Dimension(900, 40 + 56 * Math.max(1, zone.size()) + 40));
        DeviationChart dv = new DeviationChart();
        dv.setPreferredSize(new Dimension(900, 300));
        JPanel col = new JPanel(new GridLayout(2, 1, 0, 10));
        col.add(tl);
        col.add(dv);
        JLabel nota = new JLabel("<html><div style='width:850px'>Ogni punto e' una dose (verde = in tolleranza, arancio = parziale o deroga FEFO, "
                + "rosso = fuori tolleranza). Nel grafico in basso la linea grigia verticale e' l'intervallo di tolleranza "
                + "della dose. Passa il mouse sui punti per i dettagli.</div></html>");
        nota.setForeground(GRIGIO);
        nota.setFont(F_BASE);
        p.add(col, BorderLayout.CENTER);
        p.add(nota, BorderLayout.SOUTH);
        return p;
    }

    // ------------------------------------------------------------------
    // 3. Materie prime
    // ------------------------------------------------------------------

    private static final class RigaMp {
        String codice = "", descrizione = "";
        double prevKg, pesKg;
        int dosiTot, fuori;
        final Set<String> lotti = new LinkedHashSet<>();
    }

    private JComponent buildMaterie() {
        Map<String, RigaMp> per = new LinkedHashMap<>();
        for (Dose d : dosi) {
            RigaMp r = per.computeIfAbsent(d.codiceMp, k -> new RigaMp());
            r.codice = d.codiceMp;
            if (r.descrizione.isEmpty()) r.descrizione = d.descrizione;
            r.prevKg += d.previstaKg();
            r.pesKg += d.pesataKg();
            r.dosiTot++;
            if (d.fuoriTol()) r.fuori++;
            r.lotti.add(d.lottoInterno);
        }
        DefaultTableModel m = nonEditabile("Code MP", "Désignation", "Dosi", "Previsto (kg)", "Pesato (kg)",
                "Scost. %", "Fuori tol.", "Lotti usati");
        List<String> etichette = new ArrayList<>();
        double[] prev = new double[per.size()];
        double[] pes = new double[per.size()];
        int i = 0;
        for (RigaMp r : per.values()) {
            double sc = r.prevKg > 0 ? (r.pesKg - r.prevKg) / r.prevKg * 100 : Double.NaN;
            m.addRow(new Object[]{r.codice, r.descrizione, r.dosiTot, num3(r.prevKg), num3(r.pesKg),
                    Double.isNaN(sc) ? "-" : String.format(Locale.ROOT, "%+.2f", sc), r.fuori,
                    String.join(", ", r.lotti)});
            etichette.add(r.codice);
            prev[i] = r.prevKg;
            pes[i] = r.pesKg;
            i++;
        }
        JTable t = tabella(m);
        JScrollPane sp = new JScrollPane(t);
        sp.setBorder(BorderFactory.createTitledBorder("Materie prime usate nel batch"));
        sp.setPreferredSize(new Dimension(100, 220));

        HBarChart chart = new HBarChart("Previsto e pesato per materia prima (kg)", etichette,
                new String[]{"Previsto", "Pesato"}, new Color[]{BLU_CHIARO, BLU}, new double[][]{prev, pes});
        chart.setPreferredSize(new Dimension(800, 70 + 44 * Math.max(1, per.size())));
        JScrollPane spc = new JScrollPane(chart);
        spc.setBorder(null);

        JPanel p = new JPanel(new BorderLayout(8, 8));
        p.setBorder(new EmptyBorder(10, 10, 10, 10));
        p.add(sp, BorderLayout.NORTH);
        p.add(spc, BorderLayout.CENTER);
        return p;
    }

    private static String num3(double v) {
        return String.format(Locale.ROOT, "%.3f", v);
    }

    // ------------------------------------------------------------------
    // 4. Genealogia dei lotti (a monte: fornitore, bolla, validazione)
    // ------------------------------------------------------------------

    private JComponent buildGenealogia() {
        DefaultMutableTreeNode root = new DefaultMutableTreeNode("Batch " + dati.batch
                + (dati.distinta.isEmpty() ? "" : "  -  distinta " + dati.distinta));
        Map<String, DefaultMutableTreeNode> perMp = new LinkedHashMap<>();
        Map<String, Double> kgMp = new LinkedHashMap<>();
        Map<String, Map<String, double[]>> kgLotto = new LinkedHashMap<>();
        Map<String, Dose> primaDose = new LinkedHashMap<>();
        for (Dose d : dosi) {
            kgMp.merge(d.codiceMp, d.pesataKg(), Double::sum);
            kgLotto.computeIfAbsent(d.codiceMp, k -> new LinkedHashMap<>())
                    .computeIfAbsent(d.lottoInterno, k -> new double[2]);
            double[] a = kgLotto.get(d.codiceMp).get(d.lottoInterno);
            a[0] += d.pesataKg();
            a[1]++;
            primaDose.putIfAbsent(d.codiceMp + "|" + d.lottoInterno, d);
        }
        for (Map.Entry<String, Map<String, double[]>> e : kgLotto.entrySet()) {
            Dose uno = primaDose.get(e.getKey() + "|" + e.getValue().keySet().iterator().next());
            DefaultMutableTreeNode mp = new DefaultMutableTreeNode(e.getKey()
                    + (uno.descrizione.isEmpty() ? "" : " - " + uno.descrizione) + "   (" + kg(kgMp.get(e.getKey())) + ")");
            perMp.put(e.getKey(), mp);
            root.add(mp);
            for (Map.Entry<String, double[]> l : e.getValue().entrySet()) {
                Dose d = primaDose.get(e.getKey() + "|" + l.getKey());
                DefaultMutableTreeNode ln = new DefaultMutableTreeNode("Lotto interno " + l.getKey() + "   ("
                        + kg(l.getValue()[0]) + " in " + (int) l.getValue()[1] + " dosi)");
                mp.add(ln);
                ln.add(new DefaultMutableTreeNode("Fornitore: " + vuoto(d.fornitore)));
                ln.add(new DefaultMutableTreeNode("Bolla di ingresso: " + vuoto(d.bolla)));
                ln.add(new DefaultMutableTreeNode("Lotto fornitore: " + vuoto(d.lottoFornitore)));
                ln.add(new DefaultMutableTreeNode("Scadenza: " + vuoto(d.scadenza)));
                ln.add(new DefaultMutableTreeNode("Validazione: " + vuoto(d.statoLotto)
                        + (d.validatoDa.isEmpty() ? "" : " da " + d.validatoDa)));
            }
        }
        JTree tree = new JTree(new DefaultTreeModel(root));
        tree.setFont(new Font("SansSerif", Font.PLAIN, 14));
        tree.setRowHeight(24);
        for (int i = 0; i < tree.getRowCount(); i++) tree.expandRow(i);
        for (int i = 0; i < tree.getRowCount(); i++) tree.expandRow(i);
        JScrollPane sp = new JScrollPane(tree);
        sp.setBorder(BorderFactory.createTitledBorder(
                "Dal batch ai lotti dei fornitori (tracciabilita' all'indietro)"));
        JPanel p = new JPanel(new BorderLayout());
        p.setBorder(new EmptyBorder(10, 10, 10, 10));
        p.add(sp, BorderLayout.CENTER);
        return p;
    }

    private static String vuoto(String s) {
        return s == null || s.isEmpty() ? "(non registrato)" : s;
    }

    // ------------------------------------------------------------------
    // 5. Operatori e zone
    // ------------------------------------------------------------------

    private JComponent buildOperatori() {
        DefaultTableModel mo = nonEditabile("Operatore", "Dosi", "Peso (kg)", "Fuori tol.", "Manuali", "Zone",
                "Prima dose", "Ultima dose");
        Map<String, List<Dose>> perOp = new LinkedHashMap<>();
        for (Dose d : dosi) perOp.computeIfAbsent(d.operatore.isEmpty() ? "(non indicato)" : d.operatore,
                k -> new ArrayList<>()).add(d);
        for (Map.Entry<String, List<Dose>> e : perOp.entrySet()) mo.addRow(rigaGruppo(e.getKey(), e.getValue(), false));

        DefaultTableModel mz = nonEditabile("Zona", "Dosi", "Peso (kg)", "Fuori tol.", "Manuali", "Operatori",
                "Prima dose", "Ultima dose");
        Map<String, List<Dose>> perZona = new LinkedHashMap<>();
        for (Dose d : dosi) perZona.computeIfAbsent(d.zona.isEmpty() ? "(non indicata)" : d.zona,
                k -> new ArrayList<>()).add(d);
        List<String> nomiZone = new ArrayList<>(perZona.keySet());
        nomiZone.sort(String::compareTo);
        double[] kgZona = new double[nomiZone.size()];
        int i = 0;
        for (String z : nomiZone) {
            mz.addRow(rigaGruppo(z, perZona.get(z), true));
            for (Dose d : perZona.get(z)) kgZona[i] += d.pesataKg();
            i++;
        }

        JScrollPane s1 = new JScrollPane(tabella(mo));
        s1.setBorder(BorderFactory.createTitledBorder("Operatori coinvolti"));
        JScrollPane s2 = new JScrollPane(tabella(mz));
        s2.setBorder(BorderFactory.createTitledBorder("Zone di prelievo"));
        HBarChart ch = new HBarChart("Peso prelevato per zona (kg)", nomiZone, new String[]{"kg"},
                new Color[]{BLU}, new double[][]{kgZona});
        JPanel sx = new JPanel(new GridLayout(2, 1, 0, 8));
        sx.add(s1);
        sx.add(s2);
        JPanel p = new JPanel(new GridLayout(1, 2, 10, 0));
        p.setBorder(new EmptyBorder(10, 10, 10, 10));
        p.add(sx);
        p.add(ch);
        return p;
    }

    private Object[] rigaGruppo(String chiave, List<Dose> l, boolean perZona) {
        double peso = 0;
        int fuori = 0, man = 0;
        Set<String> altri = new LinkedHashSet<>();
        LocalDateTime a = null, b = null;
        for (Dose d : l) {
            peso += d.pesataKg();
            if (d.fuoriTol()) fuori++;
            if (d.manuale) man++;
            altri.add(perZona ? (d.operatore.isEmpty() ? "-" : d.operatore) : (d.zona.isEmpty() ? "-" : d.zona));
            LocalDateTime q = d.quando();
            if (q != null) {
                if (a == null || q.isBefore(a)) a = q;
                if (b == null || q.isAfter(b)) b = q;
            }
        }
        return new Object[]{chiave, l.size(), num3(peso), fuori, man, String.join(", ", altri),
                a == null ? "-" : a.format(ORA), b == null ? "-" : b.format(ORA)};
    }

    // ------------------------------------------------------------------
    // 6. Cronologia dosi
    // ------------------------------------------------------------------

    private JComponent buildCronologia() {
        DefaultTableModel m = nonEditabile("Data/ora", "Zona", "Code MP", "Désignation", "Lotto interno",
                "Lotto fornitore", "Fournisseur", "Bolla", "Previsto", "Min", "Max", "Pesato", "Scost. %",
                "Esito", "Operatore", "Peso");
        for (Dose d : dosi) {
            double sc = d.scostPct();
            m.addRow(new Object[]{d.dataOra, d.zona, d.codiceMp, d.descrizione, d.lottoInterno, d.lottoFornitore,
                    d.fornitore, d.bolla, num(d.prevista) + " " + d.um, num(d.min), num(d.max),
                    num(d.pesata) + " " + d.um, Double.isNaN(sc) ? "-" : String.format(Locale.ROOT, "%+.2f", sc),
                    d.esito, d.operatore, d.manuale ? "manuale" : "bilancia"});
        }
        JTable t = tabella(m);
        t.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        int[] larg = {135, 70, 90, 180, 100, 110, 140, 80, 85, 60, 60, 85, 70, 150, 100, 75};
        for (int i = 0; i < larg.length; i++) t.getColumnModel().getColumn(i).setPreferredWidth(larg[i]);
        t.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable tb, Object v, boolean sel, boolean foc, int r, int c) {
                Component comp = super.getTableCellRendererComponent(tb, v, sel, foc, r, c);
                if (!sel) {
                    Dose d = dosi.get(tb.convertRowIndexToModel(r));
                    comp.setForeground(d.fuoriTol() ? ROSSO : Color.BLACK);
                    comp.setBackground(d.fuoriTol() ? new Color(255, 235, 235)
                            : (d.parziale() || d.deroga() || d.manuale) ? new Color(255, 246, 225) : Color.WHITE);
                }
                return comp;
            }
        });
        JScrollPane sp = new JScrollPane(t);
        JPanel p = new JPanel(new BorderLayout());
        p.setBorder(new EmptyBorder(10, 10, 10, 10));
        p.add(sp, BorderLayout.CENTER);
        return p;
    }

    // ------------------------------------------------------------------
    // 7. Altri dati (non ancora disponibili)
    // ------------------------------------------------------------------

    private JComponent buildAltriDati() {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(new EmptyBorder(12, 12, 12, 12));
        JLabel intro = new JLabel("<html>Sezioni gia' previste nel percorso del batch. Appariranno qui man mano che "
                + "i dati diventano disponibili; per ognuna e' indicata la fonte prevista.</html>");
        intro.setFont(F_BASE);
        intro.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(intro);
        p.add(Box.createVerticalStrut(10));
        p.add(sezione("Ciclo di mescolazione (Banbury)",
                "Ora di inizio e fine mescola, tempo di ciclo, fasi (carica, mescola, scarico), temperatura massima, "
                        + "energia/potenza e giri del rotore, pressione del pestello, curve nel tempo.",
                "Fonte prevista: PLC / programma ProdMelBanb (curva del ciclo)"));
        p.add(sezione("Carico da silos (GOVONI-Silos)",
                "Silo di provenienza dei materiali sfusi, peso reale caricato nel Banbury, lotti presenti nel silo "
                        + "in quel momento.",
                "Fonte prevista: DB GOVONI-Silos + tabella SiloCarichi"));
        p.add(sezione("Qualita' del prodotto (laboratorio)",
                "Esito dei controlli sulla mescola: viscosita' Mooney, reometro (MH, ML, ts2, t90), densita', "
                        + "durezza, giudizio finale e tecnico che ha validato.",
                "Fonte prevista: modulo di laboratorio Quasar"));
        p.add(sezione("Dopo la produzione",
                "Pallet o contenitori prodotti, ubicazione di magazzino, clienti e ordini a cui il batch e' stato "
                        + "consegnato, bolle di uscita (per un eventuale richiamo).",
                "Fonte prevista: Quasar (bolle di uscita / magazzino prodotto finito)"));
        p.add(sezione("Eventi e fermi",
                "Fermi macchina, interruzioni, allarmi e interventi di manutenzione durante il batch.",
                "Fonte prevista: da definire"));
        p.add(Box.createVerticalGlue());
        return new JScrollPane(p);
    }

    private static JComponent sezione(String titolo, String descrizione, String fonte) {
        JPanel c = new JPanel(new BorderLayout(10, 2));
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        c.setMaximumSize(new Dimension(Integer.MAX_VALUE, 110));
        c.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 5, 0, 0, new Color(190, 190, 190)),
                new EmptyBorder(8, 12, 8, 12)));
        JLabel t = new JLabel(titolo + "   -   dati non ancora disponibili");
        t.setFont(new Font("SansSerif", Font.BOLD, 14));
        JLabel d = new JLabel("<html>" + descrizione + "</html>");
        d.setFont(F_BASE);
        JLabel f = new JLabel(fonte);
        f.setFont(new Font("SansSerif", Font.ITALIC, 12));
        f.setForeground(GRIGIO);
        c.add(t, BorderLayout.NORTH);
        c.add(d, BorderLayout.CENTER);
        c.add(f, BorderLayout.SOUTH);
        JPanel wrap = new JPanel(new BorderLayout());
        wrap.setAlignmentX(Component.LEFT_ALIGNMENT);
        wrap.setBorder(new EmptyBorder(0, 0, 8, 0));
        wrap.setMaximumSize(new Dimension(Integer.MAX_VALUE, 120));
        wrap.add(c);
        return wrap;
    }

    // ------------------------------------------------------------------
    // Utilita' tabelle
    // ------------------------------------------------------------------

    private static DefaultTableModel nonEditabile(String... colonne) {
        return new DefaultTableModel(colonne, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
    }

    private static JTable tabella(DefaultTableModel m) {
        JTable t = new JTable(m);
        t.setRowHeight(24);
        t.setFont(F_BASE);
        t.getTableHeader().setFont(F_BOLD);
        t.setAutoCreateRowSorter(false);
        return t;
    }

    // ------------------------------------------------------------------
    // Esportazione
    // ------------------------------------------------------------------

    private void esporta(boolean html) {
        JFileChooser fc = new JFileChooser();
        String base = "Batch_" + dati.batch.replaceAll("[^A-Za-z0-9._-]", "_");
        fc.setSelectedFile(new File(base + (html ? ".html" : ".csv")));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        try {
            File f = fc.getSelectedFile();
            String contenuto = html ? buildHtml() : buildCsv();
            // CSV con BOM e separatore ';' per aprirlo correttamente con Excel in italiano/francese.
            Files.write(f.toPath(), ((html ? "" : "﻿") + contenuto).getBytes(StandardCharsets.UTF_8));
            if (html && Desktop.isDesktopSupported()) {
                try { Desktop.getDesktop().open(f); } catch (Exception ignored) { }
            } else {
                JOptionPane.showMessageDialog(this, "File salvato:\n" + f.getAbsolutePath());
            }
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Salvataggio non riuscito: " + ex.getMessage(),
                    "Erreur", JOptionPane.ERROR_MESSAGE);
        }
    }

    private static String csv(String s) {
        String v = s == null ? "" : s;
        return v.contains(";") || v.contains("\"") || v.contains("\n") ? "\"" + v.replace("\"", "\"\"") + "\"" : v;
    }

    private String buildCsv() {
        StringBuilder sb = new StringBuilder();
        sb.append("Batch;Data/ora;Zona;Code MP;Designation;Lotto interno;Lotto fornitore;Fornitore;Bolla;Scadenza;")
                .append("Stato lotto;Previsto;Min;Max;Pesato;UM;Scost %;Esito;Operatore;Peso manuale\n");
        for (Dose d : dosi) {
            double sc = d.scostPct();
            String[] c = {dati.batch, d.dataOra, d.zona, d.codiceMp, d.descrizione, d.lottoInterno, d.lottoFornitore,
                    d.fornitore, d.bolla, d.scadenza, d.statoLotto, num(d.prevista), num(d.min), num(d.max),
                    num(d.pesata), d.um, Double.isNaN(sc) ? "" : String.format(Locale.ROOT, "%.2f", sc),
                    d.esito, d.operatore, d.manuale ? "SI" : "NO"};
            for (int i = 0; i < c.length; i++) sb.append(i == 0 ? "" : ";").append(csv(c[i]));
            sb.append('\n');
        }
        return sb.toString();
    }

    private static String h(String s) {
        return (s == null ? "" : s).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private String buildHtml() {
        StringBuilder sb = new StringBuilder();
        sb.append("<!doctype html><html><head><meta charset='utf-8'><title>Batch ").append(h(dati.batch))
                .append("</title><style>body{font-family:Segoe UI,Arial,sans-serif;margin:24px;color:#222}")
                .append("h1{margin:0}h2{margin-top:26px;border-bottom:2px solid #22344a;padding-bottom:4px}")
                .append("table{border-collapse:collapse;width:100%;font-size:12px}")
                .append("th,td{border:1px solid #ccc;padding:4px 6px;text-align:left}th{background:#eef2f7}")
                .append(".k{display:inline-block;margin:4px 10px 4px 0;padding:8px 14px;border:1px solid #ccc;")
                .append("border-left:5px solid #1976d2}.k b{font-size:18px;display:block}")
                .append(".r{color:#c62828}.a{color:#b36200}@media print{body{margin:8mm}}</style></head><body>");
        sb.append("<h1>Percorso del batch ").append(h(dati.batch)).append("</h1><div>");
        sb.append("Distinta ").append(h(dati.distinta)).append(" rev. ").append(h(dati.revisione));
        if (primo != null) sb.append(" - dal ").append(primo.format(DATA_ORA));
        if (ultimo != null) sb.append(" al ").append(ultimo.format(DATA_ORA));
        sb.append("</div><h2>Indicatori</h2>");
        sb.append(kpiHtml(String.valueOf(dosi.size()), "dosi"));
        sb.append(kpiHtml(kg(totPesatoKg), "pesato (previsto " + kg(totPrevistoKg) + ")"));
        sb.append(kpiHtml(nOk + " / " + dosi.size(), "dosi in tolleranza"));
        sb.append(kpiHtml(String.valueOf(materie.size()), "materie prime"));
        sb.append(kpiHtml(String.valueOf(lottiInterni.size()), "lotti interni"));
        sb.append(kpiHtml(String.valueOf(operatori.size()), "operatori"));
        sb.append("<h2>Controlli e anomalie</h2>");
        if (anomalie.isEmpty()) sb.append("<p>Nessuna anomalia.</p>");
        else {
            sb.append("<ul>");
            for (String a : anomalie) sb.append("<li class='").append(a.contains("fuori") ? "r" : "a").append("'>")
                    .append(h(a)).append("</li>");
            sb.append("</ul>");
        }
        sb.append("<h2>Cronologia delle dosi</h2><table><tr><th>Data/ora</th><th>Zona</th><th>MP</th><th>Lotto int.</th>")
                .append("<th>Lotto forn.</th><th>Fornitore</th><th>Bolla</th><th>Previsto</th><th>Pesato</th>")
                .append("<th>Scost. %</th><th>Esito</th><th>Operatore</th></tr>");
        for (Dose d : dosi) {
            double sc = d.scostPct();
            sb.append("<tr class='").append(d.fuoriTol() ? "r" : "").append("'><td>").append(h(d.dataOra))
                    .append("</td><td>").append(h(d.zona)).append("</td><td>").append(h(d.codiceMp))
                    .append("</td><td>").append(h(d.lottoInterno)).append("</td><td>").append(h(d.lottoFornitore))
                    .append("</td><td>").append(h(d.fornitore)).append("</td><td>").append(h(d.bolla))
                    .append("</td><td>").append(num(d.prevista)).append(' ').append(h(d.um))
                    .append("</td><td>").append(num(d.pesata)).append(' ').append(h(d.um))
                    .append("</td><td>").append(Double.isNaN(sc) ? "-" : String.format(Locale.ROOT, "%+.2f", sc))
                    .append("</td><td>").append(h(d.esito)).append("</td><td>").append(h(d.operatore))
                    .append("</td></tr>");
        }
        sb.append("</table><p style='color:#777;font-size:11px'>Generato il ")
                .append(LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")))
                .append(" da Traçabilité matières premières.</p></body></html>");
        return sb.toString();
    }

    private static String kpiHtml(String v, String e) {
        return "<span class='k'><b>" + h(v) + "</b>" + h(e) + "</span>";
    }

    // ------------------------------------------------------------------
    // Grafici (Java2D, senza librerie esterne)
    // ------------------------------------------------------------------

    private abstract static class Grafico extends JPanel {
        final String titolo;

        Grafico(String titolo) {
            this.titolo = titolo;
            setBackground(Color.WHITE);
            setBorder(BorderFactory.createLineBorder(new Color(215, 215, 215)));
        }

        @Override
        protected void paintComponent(Graphics g0) {
            super.paintComponent(g0);
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setFont(new Font("SansSerif", Font.BOLD, 14));
            g.setColor(new Color(40, 40, 40));
            g.drawString(titolo, 12, 20);
            g.setFont(F_BASE);
            disegna(g, getWidth(), getHeight());
            g.dispose();
        }

        abstract void disegna(Graphics2D g, int w, int h);

        void vuoto(Graphics2D g, int w, int h) {
            g.setColor(GRIGIO);
            String s = "Nessun dato";
            g.drawString(s, (w - g.getFontMetrics().stringWidth(s)) / 2, h / 2);
        }

        static String taglia(Graphics2D g, String s, int maxPx) {
            if (g.getFontMetrics().stringWidth(s) <= maxPx) return s;
            while (s.length() > 1 && g.getFontMetrics().stringWidth(s + "…") > maxPx) s = s.substring(0, s.length() - 1);
            return s + "…";
        }
    }

    /** Barre orizzontali raggruppate (una o piu' serie per categoria). */
    private static final class HBarChart extends Grafico {
        final List<String> etichette;
        final String[] serie;
        final Color[] colori;
        final double[][] valori;

        HBarChart(String titolo, List<String> etichette, String[] serie, Color[] colori, double[][] valori) {
            super(titolo);
            this.etichette = etichette;
            this.serie = serie;
            this.colori = colori;
            this.valori = valori;
        }

        @Override
        void disegna(Graphics2D g, int w, int h) {
            int n = etichette.size();
            if (n == 0) { vuoto(g, w, h); return; }
            int left = 120, right = 70, top = 34, bottom = 30;
            double max = 0;
            for (double[] s : valori) for (double v : s) max = Math.max(max, v);
            if (max <= 0) max = 1;
            double passo = nicePasso(max);
            max = Math.ceil(max / passo) * passo;
            int area = w - left - right;
            // griglia verticale
            g.setFont(new Font("SansSerif", Font.PLAIN, 11));
            for (double v = 0; v <= max + 1e-9; v += passo) {
                int x = left + (int) (area * v / max);
                g.setColor(GRIGLIA);
                g.drawLine(x, top, x, h - bottom);
                g.setColor(GRIGIO);
                String s = num(v);
                g.drawString(s, x - g.getFontMetrics().stringWidth(s) / 2, h - bottom + 14);
            }
            g.setFont(F_BASE);
            double hCat = (double) (h - top - bottom) / n;
            int ns = serie.length;
            int hBarra = (int) Math.max(6, Math.min(26, (hCat - 8) / ns));
            for (int i = 0; i < n; i++) {
                double yc = top + hCat * i + hCat / 2;
                g.setColor(new Color(40, 40, 40));
                String et = taglia(g, etichette.get(i), left - 14);
                g.drawString(et, left - 8 - g.getFontMetrics().stringWidth(et), (int) yc + 4);
                for (int s = 0; s < ns; s++) {
                    double v = valori[s][i];
                    int len = (int) (area * v / max);
                    int y = (int) (yc - hBarra * ns / 2.0 + s * hBarra);
                    g.setColor(colori[s]);
                    g.fillRect(left, y, Math.max(1, len), hBarra - 2);
                    g.setColor(new Color(60, 60, 60));
                    g.setFont(new Font("SansSerif", Font.PLAIN, 11));
                    g.drawString(num2(v), left + len + 4, y + hBarra - 4);
                    g.setFont(F_BASE);
                }
            }
            g.setColor(new Color(150, 150, 150));
            g.drawLine(left, top, left, h - bottom);
            if (ns > 1) {   // legenda
                int x = w - right - 10;
                for (int s = ns - 1; s >= 0; s--) {
                    int lw = g.getFontMetrics().stringWidth(serie[s]);
                    x -= lw;
                    g.setColor(new Color(40, 40, 40));
                    g.drawString(serie[s], x, 20);
                    x -= 16;
                    g.setColor(colori[s]);
                    g.fillRect(x, 10, 11, 11);
                    x -= 14;
                }
            }
        }

        static String num2(double v) {
            return v >= 100 ? String.format(Locale.ROOT, "%.0f", v) : String.format(Locale.ROOT, "%.2f", v);
        }

        static double nicePasso(double max) {
            double raw = max / 5;
            double mag = Math.pow(10, Math.floor(Math.log10(raw)));
            double f = raw / mag;
            return (f <= 1 ? 1 : f <= 2 ? 2 : f <= 5 ? 5 : 10) * mag;
        }
    }

    /** Grafico ad anello con legenda. */
    private static final class DonutChart extends Grafico {
        final String[] nomi;
        final double[] valori;
        final Color[] colori;

        DonutChart(String titolo, String[] nomi, double[] valori, Color[] colori) {
            super(titolo);
            this.nomi = nomi;
            this.valori = valori;
            this.colori = colori;
        }

        @Override
        void disegna(Graphics2D g, int w, int h) {
            double tot = 0;
            for (double v : valori) tot += v;
            if (tot <= 0) { vuoto(g, w, h); return; }
            int d = Math.max(60, Math.min(w - 40, h - 100));
            int x = (w - d) / 2, y = 34;
            double ang = 90;
            for (int i = 0; i < valori.length; i++) {
                double ext = -360.0 * valori[i] / tot;
                g.setColor(colori[i]);
                g.fill(new Arc2D.Double(x, y, d, d, ang, ext, Arc2D.PIE));
                ang += ext;
            }
            int sp = (int) (d * 0.56);
            g.setColor(Color.WHITE);
            g.fillOval(x + (d - sp) / 2, y + (d - sp) / 2, sp, sp);
            g.setColor(new Color(40, 40, 40));
            g.setFont(new Font("SansSerif", Font.BOLD, 20));
            String c = String.valueOf((int) tot);
            g.drawString(c, x + d / 2 - g.getFontMetrics().stringWidth(c) / 2, y + d / 2 + 2);
            g.setFont(new Font("SansSerif", Font.PLAIN, 11));
            String sub = "dosi";
            g.drawString(sub, x + d / 2 - g.getFontMetrics().stringWidth(sub) / 2, y + d / 2 + 16);
            g.setFont(F_BASE);
            int ly = y + d + 18;
            for (int i = 0; i < nomi.length; i++) {
                g.setColor(colori[i]);
                g.fillRect(16, ly - 10, 11, 11);
                g.setColor(new Color(40, 40, 40));
                g.drawString(nomi[i] + ": " + (int) valori[i], 34, ly);
                ly += 18;
            }
        }
    }

    /** Punto di un grafico, con il suo testo di suggerimento. */
    private static final class Punto {
        final int x, y;
        final String testo;

        Punto(int x, int y, String testo) {
            this.x = x;
            this.y = y;
            this.testo = testo;
        }
    }

    private static String htmlTip(Dose d) {
        return "<html><b>" + h(d.codiceMp) + "</b> " + h(d.descrizione) + "<br>" + h(d.dataOra) + " - " + h(d.zona)
                + "<br>Lotto " + h(d.lottoInterno) + " (forn. " + h(d.lottoFornitore) + ")<br>Previsto "
                + num(d.prevista) + " " + h(d.um) + " / pesato " + num(d.pesata) + " " + h(d.um)
                + "<br>" + h(d.esito) + " - " + h(d.operatore) + "</html>";
    }

    /** Righe = zone, asse orizzontale = tempo; un punto per dose. */
    private final class TimelineChart extends Grafico {
        private final List<Punto> punti = new ArrayList<>();

        TimelineChart() {
            super("Linea del tempo dei prelievi per zona");
            ToolTipManager.sharedInstance().registerComponent(this);
        }

        @Override
        public String getToolTipText(MouseEvent e) {
            return tip(punti, e);
        }

        @Override
        void disegna(Graphics2D g, int w, int h) {
            punti.clear();
            if (primo == null || zone.isEmpty()) { vuoto(g, w, h); return; }
            List<String> righe = new ArrayList<>(zone);
            righe.sort(String::compareTo);
            int left = 90, right = 24, top = 36, bottom = 36;
            long t0 = primo.toEpochSecond(java.time.ZoneOffset.UTC);
            long t1 = ultimo.toEpochSecond(java.time.ZoneOffset.UTC);
            if (t1 - t0 < 120) t1 = t0 + 120;   // evita un asse di larghezza zero
            long span = t1 - t0;
            int area = w - left - right;
            double hRiga = (double) (h - top - bottom) / righe.size();
            // asse tempo: circa 6 tacche
            long passoS = passoTempo(span);
            g.setFont(new Font("SansSerif", Font.PLAIN, 11));
            long tick = t0 - (t0 % passoS) + passoS;
            if (t0 % passoS == 0) tick = t0;
            for (; tick <= t1; tick += passoS) {
                int x = left + (int) (area * (double) (tick - t0) / span);
                g.setColor(GRIGLIA);
                g.drawLine(x, top, x, h - bottom);
                g.setColor(GRIGIO);
                String s = LocalDateTime.ofEpochSecond(tick, 0, java.time.ZoneOffset.UTC).format(ORA_BREVE);
                g.drawString(s, x - g.getFontMetrics().stringWidth(s) / 2, h - bottom + 14);
            }
            g.setFont(F_BASE);
            for (int r = 0; r < righe.size(); r++) {
                int yc = (int) (top + hRiga * r + hRiga / 2);
                g.setColor(new Color(40, 40, 40));
                g.drawString(righe.get(r), 12, yc + 4);
                long a = Long.MAX_VALUE, b = Long.MIN_VALUE;
                for (Dose d : dosi) {
                    if (!righe.get(r).equals(d.zona) || d.quando() == null) continue;
                    long t = d.quando().toEpochSecond(java.time.ZoneOffset.UTC);
                    a = Math.min(a, t);
                    b = Math.max(b, t);
                }
                if (a != Long.MAX_VALUE) {   // fascia di attivita' della zona
                    int xa = left + (int) (area * (double) (a - t0) / span);
                    int xb = left + (int) (area * (double) (b - t0) / span);
                    g.setColor(new Color(220, 232, 247));
                    g.fillRoundRect(xa - 6, yc - 12, Math.max(12, xb - xa + 12), 24, 12, 12);
                }
                g.setColor(new Color(235, 235, 235));
                g.drawLine(left, yc, w - right, yc);
            }
            for (Dose d : dosi) {
                if (d.quando() == null) continue;
                int r = righe.indexOf(d.zona);
                if (r < 0) continue;
                int x = left + (int) (area * (double) (d.quando().toEpochSecond(java.time.ZoneOffset.UTC) - t0) / span);
                int y = (int) (top + hRiga * r + hRiga / 2);
                g.setColor(coloreDose(d));
                g.fillOval(x - 6, y - 6, 12, 12);
                g.setColor(Color.WHITE);
                g.drawOval(x - 6, y - 6, 12, 12);
                punti.add(new Punto(x, y, htmlTip(d)));
            }
        }

        private long passoTempo(long span) {
            long[] c = {30, 60, 120, 300, 600, 900, 1800, 3600, 7200, 14400, 43200, 86400};
            for (long p : c) if (span / p <= 7) return p;
            return 86400;
        }
    }

    /** Scostamento % di ogni dose nel tempo, con l'intervallo di tolleranza. */
    private final class DeviationChart extends Grafico {
        private final List<Punto> punti = new ArrayList<>();

        DeviationChart() {
            super("Scostamento % delle dosi rispetto al previsto");
            ToolTipManager.sharedInstance().registerComponent(this);
        }

        @Override
        public String getToolTipText(MouseEvent e) {
            return tip(punti, e);
        }

        @Override
        void disegna(Graphics2D g, int w, int h) {
            punti.clear();
            List<Dose> v = new ArrayList<>();
            for (Dose d : dosi) if (!Double.isNaN(d.scostPct())) v.add(d);
            if (v.isEmpty()) { vuoto(g, w, h); return; }
            double lim = 1;
            for (Dose d : v) {
                lim = Math.max(lim, Math.abs(d.scostPct()));
                if (d.max > 0 && d.prevista > 0) lim = Math.max(lim, Math.abs((d.max - d.prevista) / d.prevista * 100));
                if (d.min > 0 && d.prevista > 0) lim = Math.max(lim, Math.abs((d.min - d.prevista) / d.prevista * 100));
            }
            double passo = HBarChart.nicePasso(lim * 2 / 1.2);
            lim = Math.ceil(lim * 1.1 / passo) * passo;
            int left = 56, right = 24, top = 36, bottom = 30;
            int area = w - left - right, alt = h - top - bottom;
            g.setFont(new Font("SansSerif", Font.PLAIN, 11));
            for (double y = -lim; y <= lim + 1e-9; y += passo) {
                int py = top + (int) (alt * (1 - (y + lim) / (2 * lim)));
                g.setColor(Math.abs(y) < 1e-9 ? new Color(120, 120, 120) : GRIGLIA);
                g.drawLine(left, py, w - right, py);
                g.setColor(GRIGIO);
                String s = String.format(Locale.ROOT, "%+.1f%%", y);
                g.drawString(s, left - 6 - g.getFontMetrics().stringWidth(s), py + 4);
            }
            int n = v.size();
            for (int i = 0; i < n; i++) {
                Dose d = v.get(i);
                int x = n == 1 ? left + area / 2 : left + 14 + (int) ((area - 28) * (double) i / (n - 1));
                if (d.min > 0 && d.max > 0 && d.prevista > 0) {   // intervallo di tolleranza
                    double lo = (d.min - d.prevista) / d.prevista * 100, hi = (d.max - d.prevista) / d.prevista * 100;
                    int y1 = top + (int) (alt * (1 - (hi + lim) / (2 * lim)));
                    int y2 = top + (int) (alt * (1 - (lo + lim) / (2 * lim)));
                    g.setColor(new Color(190, 190, 190));
                    g.drawLine(x, y1, x, y2);
                    g.drawLine(x - 4, y1, x + 4, y1);
                    g.drawLine(x - 4, y2, x + 4, y2);
                }
                int y = top + (int) (alt * (1 - (d.scostPct() + lim) / (2 * lim)));
                g.setColor(coloreDose(d));
                g.fillOval(x - 5, y - 5, 10, 10);
                punti.add(new Punto(x, y, htmlTip(d)));
                // etichetta oraria sotto l'asse, a intervalli radi per non sovrapporsi
                if (d.quando() != null && (n <= 8 || i % Math.max(1, n / 8) == 0)) {
                    g.setColor(GRIGIO);
                    String s = d.quando().format(ORA_BREVE);
                    g.drawString(s, x - g.getFontMetrics().stringWidth(s) / 2, h - bottom + 14);
                }
            }
            g.setFont(F_BASE);
        }
    }

    private static String tip(List<Punto> punti, MouseEvent e) {
        Punto best = null;
        double dmin = 12 * 12;
        for (Punto p : punti) {
            double dd = (p.x - e.getX()) * (double) (p.x - e.getX()) + (p.y - e.getY()) * (double) (p.y - e.getY());
            if (dd <= dmin) {
                dmin = dd;
                best = p;
            }
        }
        return best == null ? null : best.testo;
    }
}
