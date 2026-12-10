package Banbury;

import javax.swing.*;
import javax.swing.border.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.DocumentFilter;
import javax.swing.text.PlainDocument;
import java.awt.*;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.awt.print.PageFormat;
import java.awt.print.Paper;
import java.awt.print.Printable;
import java.awt.print.PrinterException;
import java.awt.print.PrinterJob;
import java.text.SimpleDateFormat;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.Properties;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

import net.sf.jasperreports.engine.JREmptyDataSource;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.JasperPrintManager;
import net.sf.jasperreports.view.JasperViewer;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

/**
 * TicketFormule
 * UI ticket formula con righe diverse per ogni formula.
 * Le righe fisse e la temperatura sono modificabili con doppio click.
 */
public class TicketFormula extends JFrame {

    private static final String VERSION = "V21.03";

    private static final String RECIPES_DB_URL =
            "jdbc:sqlserver://srv-bambury:1433;"
                    + "databaseName=Mondo;"
                    + "encrypt=true;"
                    + "trustServerCertificate=true;"
                    + "sslProtocol=TLSv1.2;"
                    + "loginTimeout=5";
    private static final String RECIPES_DB_USER = "mondouser";
    private static final String RECIPES_DB_PASS = "Mond0Acc3ss";
    private static final String RECIPE_ASSOCIATIONS_FILE =
            "C:\\_Tools\\Banbury\\TicketFormulaRecipes.properties";

    private static final String[] FORMULES = new String[] {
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

    private static final String[] COULEUR_CHOICES = new String[] {
            "", "COULEUR MANUELLE", "MÉLANGE MÈRE", "MEL.MERE + SBR 1605", "SBR 1605",
            "M.MÈRE + COUL. MANUELLE"
    };

    private static final String[] TITANE_CHOICES = buildTitaneChoices();
    private static final String[] SILANO_CHOICES = buildSilanoChoices();
    private static final String[] HUILE_CHOICES = buildHuileChoices();


    private final DefaultComboBoxModel<String> formulaModel = new DefaultComboBoxModel<String>(FORMULES);
    private final JComboBox<String> cmbFormule = new JComboBox<String>(formulaModel);
    private final Map<String, FormuleData> copiedFormules = new LinkedHashMap<String, FormuleData>();
    private final Map<String, String> recipeByFormule = new LinkedHashMap<String, String>();
    private final Map<String, String> recipeByFormuleLeft = new LinkedHashMap<String, String>();
    private final Map<String, String> recipeByFormuleRight = new LinkedHashMap<String, String>();
    // Numero (Id) della ricetta associata in dbo.Recipes: serve per mostrare la
    // colonna N° nel dialogo di associazione e per rilevare, alla stampa, se la
    // ricetta associata e' stata rinominata o eliminata nel DB.
    private final Map<String, Integer> recipeIdByFormule = new LinkedHashMap<String, Integer>();
    private final Map<String, Integer> recipeIdByFormuleLeft = new LinkedHashMap<String, Integer>();
    private final Map<String, Integer> recipeIdByFormuleRight = new LinkedHashMap<String, Integer>();
    // V21.02: identita immutabile; i vecchi ID rimangono solo numeri di visualizzazione.
    private final Map<String, String> recipeUidByFormule = new LinkedHashMap<>();
    private final Map<String, String> recipeUidByFormuleLeft = new LinkedHashMap<>();
    private final Map<String, String> recipeUidByFormuleRight = new LinkedHashMap<>();
    private final JLabel lblAssociatedRecipe = new JLabel("Recette associée : -");
    private final JTextField txtFormuleExtra = new JTextField();
    private final JCheckBox chkSyncLabels = new JCheckBox("Synchroniser les deux étiquettes", true);
    private final TicketEditorPanel ticketLeft = new TicketEditorPanel("Étiquette 1", 1);
    private final TicketEditorPanel ticketRight = new TicketEditorPanel("Étiquette 2", 2);
    private boolean syncingLabels = false;

    public TicketFormula() {
        super("Formule Ticket - " + VERSION);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setSize(1550, 980);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout(8, 8));

        chkSyncLabels.setSelected(true);
        loadRecipeAssociations();
        loadCopiedFormules();

        add(buildToolbar(), BorderLayout.NORTH);
        add(buildTicketPanel(), BorderLayout.CENTER);

        ticketLeft.setChangeCallback(() -> syncFrom(ticketLeft));
        ticketRight.setChangeCallback(() -> syncFrom(ticketRight));

        ticketLeft.applyFormuleDefaults();
        ticketRight.applyFormuleDefaults();
        updateAssociatedRecipeLabel();
    }

    private JComponent buildToolbar() {
        JPanel bar = new JPanel(new BorderLayout(10, 0));
        bar.setBorder(new MatteBorder(0, 0, 1, 0, new Color(180, 180, 180)));

        JPanel leftButtons = new JPanel();
        leftButtons.setLayout(new BoxLayout(leftButtons, BoxLayout.Y_AXIS));
        leftButtons.setBorder(new EmptyBorder(4, 0, 4, 0));

        JPanel leftButtonsTop = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 2));
        JPanel leftButtonsBottom = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 2));

        JButton btnPrint = new JButton("Imprimer");
        JButton btnCopy = new JButton("COPIER");
        JButton btnAssociateRecipe = new JButton("ASSOCIER RECETTE");
        JButton btnDeleteFormule = new JButton("SUPPRIMER FORMULE");
        JButton btnReset = new JButton("Réinitialiser les deux étiquettes");
        btnPrint.addActionListener(e -> printTicket());
        btnCopy.addActionListener(e -> copyCurrentFormule());
        btnAssociateRecipe.addActionListener(e -> associateRecipeToCurrentFormule());
        btnDeleteFormule.addActionListener(e -> deleteCurrentCopiedFormule());
        btnReset.addActionListener(e -> {
            ticketLeft.applyFormuleDefaults();
            ticketRight.applyFormuleDefaults();
        });
        chkSyncLabels.setFont(new Font("SansSerif", Font.BOLD, 15));
        chkSyncLabels.setOpaque(false);
        chkSyncLabels.setToolTipText("Si sélectionné, chaque modification sur une étiquette est copiée sur l'autre");
        chkSyncLabels.addActionListener(e -> {
            if (chkSyncLabels.isSelected()) {
                syncFrom(ticketLeft);
            } else {
                initializeIndependentRecipesFromSynchronizedRecipe();
            }
            updateAssociatedRecipeLabel();
        });

        leftButtonsTop.add(btnPrint);
        leftButtonsTop.add(btnCopy);
        leftButtonsTop.add(btnReset);
        leftButtonsTop.add(chkSyncLabels);
        leftButtonsBottom.add(btnAssociateRecipe);
        leftButtonsBottom.add(btnDeleteFormule);
        leftButtons.add(leftButtonsTop);
        leftButtons.add(leftButtonsBottom);

        JPanel recipeSelector = new JPanel();
        recipeSelector.setLayout(new BoxLayout(recipeSelector, BoxLayout.Y_AXIS));
        recipeSelector.setOpaque(false);
        recipeSelector.add(toolbarRule());

        JPanel selectorLine = new JPanel(null);
        selectorLine.setOpaque(false);
        Dimension selectorSize = new Dimension(540, 38);
        selectorLine.setPreferredSize(selectorSize);
        selectorLine.setMaximumSize(selectorSize);
        selectorLine.setMinimumSize(selectorSize);
        selectorLine.setAlignmentX(Component.CENTER_ALIGNMENT);

        cmbFormule.setFont(new Font("SansSerif", Font.BOLD, 24));
        cmbFormule.setBounds(21, 2, 240, 34);
        cmbFormule.setPreferredSize(new Dimension(240, 34));

        txtFormuleExtra.setFont(new Font("SansSerif", Font.BOLD, 24));
        txtFormuleExtra.setHorizontalAlignment(JTextField.CENTER);
        txtFormuleExtra.setBounds(269, 2, 250, 34);
        txtFormuleExtra.setPreferredSize(new Dimension(250, 34));
        txtFormuleExtra.setMinimumSize(new Dimension(250, 34));
        txtFormuleExtra.setMaximumSize(new Dimension(250, 34));
        txtFormuleExtra.setMargin(new Insets(0, 0, 0, 0));
        txtFormuleExtra.setDocument(new LimitedUppercaseDocument(15));

        selectorLine.add(cmbFormule);
        selectorLine.add(txtFormuleExtra);
        recipeSelector.add(selectorLine);
        lblAssociatedRecipe.setFont(new Font("SansSerif", Font.BOLD, 13));
        lblAssociatedRecipe.setHorizontalAlignment(SwingConstants.CENTER);
        lblAssociatedRecipe.setAlignmentX(Component.CENTER_ALIGNMENT);
        lblAssociatedRecipe.setMaximumSize(new Dimension(540, 22));
        recipeSelector.add(lblAssociatedRecipe);
        recipeSelector.add(toolbarRule());

        cmbFormule.addActionListener(e -> {
            ticketLeft.applyFormuleDefaults();
            ticketRight.applyFormuleDefaults();
            if (!chkSyncLabels.isSelected()) initializeIndependentRecipesFromSynchronizedRecipe();
            updateAssociatedRecipeLabel();
        });
        addSharedDocListener(txtFormuleExtra);

        bar.add(leftButtons, BorderLayout.WEST);
        bar.add(recipeSelector, BorderLayout.CENTER);
        bar.add(Box.createHorizontalStrut(340), BorderLayout.EAST);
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

    private void addSharedDocListener(JTextField f) {
        f.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { sharedFormuleChanged(); }
            public void removeUpdate(DocumentEvent e) { sharedFormuleChanged(); }
            public void changedUpdate(DocumentEvent e) { sharedFormuleChanged(); }
        });
    }

    private void sharedFormuleChanged() {
        updateAssociatedRecipeLabel();
        refreshBothBarcodes();
    }

    private void refreshBothBarcodes() {
        ticketLeft.refreshBarcode();
        ticketRight.refreshBarcode();
    }

    private void syncFrom(TicketEditorPanel source) {
        if (syncingLabels || !chkSyncLabels.isSelected()) return;
        syncingLabels = true;
        try {
            TicketEditorPanel target = source == ticketLeft ? ticketRight : ticketLeft;
            // Pour les formules a contenu different par etiquette (ex. S.T.HEAVY GRIS
            // PHASE A / PHASE B), la synchronisation copie uniquement les champs communs
            // (lot, suffixe, serie, etc.) sans ecraser les lignes ni la temperature.
            boolean includeFormulaContent = !hasPerLabelDefaults(getSelectedFormule());
            target.applyEditableState(source.captureEditableState(), includeFormulaContent);
        } finally {
            syncingLabels = false;
        }
    }

    /**
     * Formules dont les deux etiquettes ont un contenu par defaut different
     * (etiquette 1 = PHASE A, etiquette 2 = PHASE B).
     */
    private static boolean hasPerLabelDefaults(String formula) {
        String f = formula == null ? "" : formula.toUpperCase().trim();
        return f.equals("S.T.HEAVY GRIS");
    }

    private String getSelectedFormule() {
        Object item = cmbFormule.getSelectedItem();
        return item == null ? "ADVANCE" : item.toString();
    }

    private String getSharedFormuleHeaderText() {
        String formula = getSelectedFormule();
        String extra = txtFormuleExtra.getText() == null ? "" : txtFormuleExtra.getText().trim().toUpperCase();
        if (extra.isEmpty()) return formula;
        return formula + " " + extra;
    }

    private JComponent buildTicketPanel() {
        JPanel outer = new JPanel(new GridBagLayout());
        outer.setBackground(new Color(245, 245, 245));

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.insets = new Insets(0, 0, 0, 16);
        outer.add(ticketLeft, gbc);

        gbc.gridx = 1;
        gbc.insets = new Insets(0, 16, 0, 0);
        outer.add(ticketRight, gbc);

        return new JScrollPane(outer);
    }

    private FormuleData getFormuleData(String formula, int labelNumber) {
        String f = formula == null ? "" : formula.toUpperCase().trim();
        FormuleData copied = copiedFormules.get(f);
        if (copied != null) {
            if (labelNumber == 2 && copied.label2 != null) return copied.label2.copy();
            return copied.copy();
        }
        if (f.contains("ADVANCE")) return formula("150",
                title("SBR1502 / CN"),
                title("ADDITIFS TECHNIQUES"),
                fixedValue("KAOLIN :", "( CHARGE SILO )"),
                silano("SILANO LIQUID :", "1.5", "LITRES"),
                text("SILICE :", "", ""),
                couleur("COULEUR :", "M.MÈRE + COUL. MANUELLE"),
                titane("TITANE :", "")
        );

        if (f.equals("CK")) return formula("155",
                title("SBR1502"),
                title("ADDITIFS TECHNIQUES"),
                title("HT STYRENE 62.5%"),
                title("SILICE"),
                fixedValue("KAOLIN :", "( charge silo )"),
                couleur("", "COULEUR MANUELLE"),
                titane("TITANE :", "")
        );

        if (f.equals("RFL5") || f.equals("CO2011")) return formula("155",
                title("SBR1502 / BUNA"),
                title("HT STYRENE 62.5%"),
                title("ADDITIFS TECHNIQUES / ANTI UV"),
                silano("SILANO LIQUID :", "1.7", "LITRES"),
                title("SILICE / ARGIREC"),
                fixedValue("KAOLIN :", "( charge silo )"),
                granules("GRANULES :", ""),
                couleur("", "COULEUR MANUELLE"),
                titane("TITANE :", "")
        );

        if (f.equals("DEL115")) return formula("155",
                title("SBR1502 / BUNA"),
                title("ADDITIFS TECHNIQUES / ANTI UV"),
                silano("SILANO LIQUID :", "1.7", "LITRES"),
                title("HT STYRENE 62.5%"),
                title("SILICE / ARGIREC"),
                fixedValue("KAOLIN :", "( charge silo )"),
                granules("GRANULES :", ""),
                couleur("", "COULEUR MANUELLE"),
                titane("TITANE :", "")
        );

        if (f.equals("LSF")) return formula("150",
                title("SBR1502 / NITRIL PVC"),
                title("ADDITIFS TECHNIQUES /ANTIMOINE 8KG"),
                fixedValue("KAOLIN + ATH :", "( charge silo )"),
                text("PARAFFINE CHLOREE :", "6", "LITRES"),
                silano("SILANO LIQUID :", "2", "LITRES"),
                text("SILICE :", "15kg", ""),
                granules("GRANULES :", ""),
                couleur("", "COULEUR MANUELLE"),
                titane("TITANE :", "")
        );

        if (f.equals("FLI")) return formula("150",
                title("SBR1502 / BUNA"),
                title("ADDITIFS TECHNIQUES / ANTI UV"),
                title("BORATE DE ZINC"),
                silano("SILANO LIQUID :", "1.8", "LITRES"),
                title("CARBONATE DE MAGNESIUM"),
                title("SILICE / ULTRASIL AS7"),
                fixedValue("KAOLIN / ATH :", "( charge silo )"),
                granules("GRANULES :", ""),
                couleur("", "SBR 1605"),
                titane("TITANE :", "")
        );

        if (f.equals("RFL8 INF")) return formula("155",
                title("SBR1502 / BUNA"),
                title("ADDITIFS TECHNIQUES / ANTI UV"),
                title("BORATE DE ZINC"),
                silano("SILANO LIQUID :", "1.8", "LITRES"),
                title("SILICE / ULTRASIL AS7"),
                title("CARBONATE DE MAGNESIUM"),
                fixedValue("KAOLIN / ATH :", "( charge silo )"),
                granules("GRANULES :", ""),
                couleur("", "COULEUR MANUELLE"),
                titane("TITANE :", "")
        );

        if (f.equals("RFL8 SUP")) return formula("155",
                title("SBR1502 / BUNA"),
                title("ADDITIFS TECHNIQUES / ANTI UV"),
                title("BORATE DE ZINC"),
                silano("SILANO LIQUID :", "1.8", "LITRES"),
                title("ULTRASIL AS7"),
                title("SILICE"),
                fixedValue("KAOLIN / ATH :", "( charge silo )"),
                granules("GRANULES :", ""),
                couleur("", "COULEUR MANUELLE"),
                titane("TITANE :", "")
        );

        if (f.equals("RFL16")) return formula("160",
                title("SBR1502 / NITRIL"),
                title("ADDITIFS TECHNIQUES"),
                fixedValue("ATH :", "( charge silo )"),
                huile("HUILE PLASTIFIANTE :", "2.8", "LITRES"),
                silano("SILANO LIQUID :", "2.8", "LITRES"),
                title("SILICE"),
                text("ARGIREC :", "1X", "SACS"),
                title("BORATE DE ZINC"),
                granules("GRANULES :", ""),
                couleur("", "COULEUR MANUELLE"),
                titane("TITANE :", "")
        );

        if (f.equals("RFL8V05")) return formula("160",
                title("SBR1502"),
                title("NITRIL"),
                title("ADDITIFS TECHNIQUES"),
                text("HUILE DOA :", "5", "LITRES"),
                silano("SILANO LIQUID :", "2.9", "LITRES"),
                title("SILICE"),
                fixedValue("KAOLIN + ATH:", "( charge silo )"),
                granules("GRANULES :", ""),
                couleur("", "COULEUR MANUELLE"),
                titane("OX. TITANE :", "")
        );

        if (f.equals("RFL11MC")) return formula("155",
                title("SBR1502 / NITRIL PVC"),
                title("ADDITIFS TECHNIQUES /ANTIMOINE 6KG"),
                fixedValue("KAOLIN + ATH :", "( charge silo )"),
                text("PARAFFINE CHLOREE :", "6", "LITRES"),
                silano("SILANO LIQUID :", "2", "LITRES"),
                title("ULTRASIL AS7"),
                title("SILICE"),
                text("CARBONATE DE MAGNESIUM :", "1X", "SACS"),
                granules("GRANULES :", ""),
                couleur("", "COULEUR MANUELLE"),
                titane("TITANE :", ""),
                text("AC. STEARIQUE :", "2.5kg", "")
        );

        if (f.equals("RFL18")) return formula("160",
                title("EPDM 570F / EPDM 2320"),
                title("ADDITIFS TECHNIQUES / DISPERGATOR SI"),
                text("AVANTATIC", "2X", "SACS"),
                text("OXYDE DE ZINC :", "2kg", ""),
                huile("HUILE PLASTIFIANTE :", "3.8", "LITRES"),
                silano("SILANO LIQUID :", "4", "LITRES"),
                text("KAOLIN NUCAP :", "1X", "SACS"),
                fixedValue("ATH :", "SILO (charge)"),
                title("SILICE"),
                granules("GRANULES :", ""),
                couleur("", "COULEUR MANUELLE"),
                titane("TITANE :", "")
        );

        if (f.equals("RENFE")) return formula("145",
                title("NITRIL PVC"),
                title("ADDITIFS TECHNIQUES"),
                fixedValue("KAOLIN + ATH :", "( charge silo )"),
                text("PARAFFINE CHLOREE :", "14", "LITRES"),
                granules("GRANULES :", ""),
                couleur("", "COULEUR MANUELLE"),
                titane("TITANE :", "")
        );

        if (f.equals("RFL22")) return formula("155",
                title("SBR 1502 /BUNA  / NITRIL / CN"),
                title("ADDITIFS TECHNIQUES"),
                silano("SILANO LIQUID :", "1.7", "LITRES"),
                huile("HUILE PLASTIFIANTE :", "3X", "LITRES"),
                fixedValue("KAOLIN+ATH:", "(Charges Silo)"),
                title("SILICE"),
                granules("GRANULES", ""),
                couleur("", "COULEUR MANUELLE"),
                titane("TITANE :", "")
        );

        if (f.equals("ROMAN SOLID")) return formula("155",
                title("SBR1502 / NITRIL"),
                title("ADDITIFS TECHNIQUES"),
                fixedValue("KAOLIN :", "( charge silo )"),
                huile("HUILE PLASTIFIANTE :", "2.8", "LITRES"),
                silano("SILANO LIQUID :", "3.6", "LITRES"),
                title("HT STYRENE 62,5%"),
                title("SILICE / CALCILIT ECO 6G 25kg"),
                granules("GRANULES :", ""),
                couleur("", "COULEUR MANUELLE"),
                titane("TITANE :", "")
        );

        if (f.equals("RAMFLEX")) return formula("155",
                title("SBR1502 / SBR1507 / EPDM"),
                title("ADDITIFS TECHNIQUES"),
                text("KAOLIN NUCAP :", "1X +9kg", "SACS"),
                huile("HUILE PLASTIFIANTE :", "5", "LITRES"),
                silano("SILANO LIQUID :", "1.8", "LITRES"),
                text("ULTRASIL 360 :", "2X+16kg", "SACS"),
                granules("GRANULES :", ""),
                couleur("", "COULEUR MANUELLE"),
                titane("TITANE :", "")
        );

        if (f.equals("SPORTIMPACT")) return formula("155",
                title("SBR1502 / SBR1507 / EPDM"),
                title("ADDITIFS TECHNIQUES"),
                fixedValue("KAOLIN :", "(charge silo )"),
                huile("HUILE PLASTIFIANTE :", "3", "LITRES"),
                silano("SILANO LIQUID :", "1.8", "LITRES"),
                text("ULTRASIL 360 :", "3X+6kg", "SACS"),
                granules("GRANULES :", ""),
                couleur("", "COULEUR MANUELLE"),
                titane("TITANE :", "")
        );

        if (f.equals("SPECIAL8")) return formula("110",
                title("SBR1502"),
                title("PREMASTICATION"),
                title("NETTOYAGE"),
                title("1xDALLE DE RECUP."),
                title("ADDITIFS TECHNIQUES"),
                fixedValue("KAOLIN / POUDRE LUX:", "(charge silo )"),
                huile("HUILE PLASTIFIANTE :", "17", "LITRES"),
                text("POUDRE PNEU:", "2", "SACS"),
                title("ACCELERATEUR")
        );

        if (f.equals("S.T.IMPACT 2017")) return formula("110",
                title("SBR1502"),
                title("NETTOYAGE"),
                title("ADDITIFS TECHNIQUES"),
                fixedValue("KAOLIN /CRAIE/ POUDRE LUX:", "(charge silo )"),
                huile("HUILE PLASTIFIANTE :", "8", "LITRES"),
                title("ACCELERATEUR + VANILLE")
        );

        if (f.equals("STS")) return formula("110",
                title("SBR1502"),
                title("PREMASTICATION"),
                title("ADDITIFS TECHNIQUES"),
                fixedValue("KAOLIN / POUDRE LUX/SABLEUSE", "(charge silo )"),
                huile("HUILE PLASTIFIANTE :", "24", "LITRES"),
                title("SBR1605"),
                title("ACCELERATEUR + VANILLE")
        );

        if (f.equals("TN")) return formula("155",
                title("SBR1502 / BUNA"),
                title("ADDITIFS TECHNIQUES"),
                title("ARGIREC"),
                title("HT STYRENE 62.5%"),
                title("SILICE"),
                fixedValue("KAOLIN :", "( charge silo )"),
                granules("GRANULES :", ""),
                couleur("", "COULEUR MANUELLE"),
                titane("TITANE :", "")
        );


        if (f.equals("S.T.HEAVY GRIS")) {
            // Etiquette 1 = PHASE A, etiquette 2 = PHASE B : contenus differents.
            if (labelNumber == 2) return formula("110",
                    title("PHASE A"),
                    fixedValue("KAOLIN / CRAIE / POUDRE LUX :", "charge silo"),
                    title("ACCELERATEUR")
            );
            return formula("120",
                    title("SBR1502"),
                    title("ADDITIFS TECHNIQUES"),
                    fixedValue("KAOLIN :", "(charge silo )"),
                    huile("HUILE PLASTIFIANTE :", "8", "LITRES"),
                    titane("TITANE :", "5")
            );
        }


        if (f.equals("SOPA")) return formula("100",
                title("SBR1502"),
                title("ADDITIFS TECHNIQUES"),
                huile("HUILE PLAST:", "3", "LITRES"),
                fixedValue("KAOLIN / CRAIE :", "( charge silo )"),
                granules("GRANULES :", ""),
                couleur("", "COULEUR MANUELLE"),
                titane("TITANE :", ""),
                title("ACCELERATEUR + VANILLE")
        );

        return formula("",
                title(""),
                title("ADDITIFS TECHNIQUES"),
                text("SILANO LIQUID :", "", "LITRES"),
                text("SILICE :", "", ""),
                fixedValue("KAOLIN :", "( charge silo )"),
                granules("GRANULES :", ""),
                couleur("", "COULEUR MANUELLE"),
                titane("TITANE :", "")
        );
    }

    private static FormuleData formula(String temperature, LineData... lines) {
        FormuleData d = new FormuleData();
        d.temperature = temperature;
        for (LineData l : lines) d.lines.add(l);
        return d;
    }

    private static LineData title(String text) { return new LineData(LineType.TITLE, text, "", ""); }
    private static LineData fixedValue(String label, String value) { return new LineData(LineType.FIXED_VALUE, label, value, ""); }
    private static LineData text(String label, String value, String unit) { return new LineData(LineType.TEXT_VALUE, label, value, unit); }
    private static LineData silano(String label, String value, String unit) { return new LineData(LineType.SILANO, label, value, unit); }
    private static LineData huile(String label, String value, String unit) { return new LineData(LineType.HUILE, label, value, unit); }
    private static LineData couleur(String label, String value) { return new LineData(LineType.COULEUR, label, value, ""); }
    private static LineData titane(String label, String value) { return new LineData(LineType.TITANE, label, value, ""); }
    private static LineData granules(String label, String value) { return new LineData(LineType.GRANULES, label, value, ""); }


    private static String val(JComboBox<String> c) {
        Object item = c.getSelectedItem();
        return item == null ? "" : item.toString();
    }

    private static String clean(String s) {
        if (s == null) return "";
        return cleanBarcodeText(s);
    }

    // V21.00: visibilite elargie de private a "package" (static, sans modificateur) pour
    // permettre a ProdMelBanb.java (meme "package Banbury;") de reutiliser exactement le
    // meme nettoyage de texte pour code-barres, au lieu d'en dupliquer la logique.
    static String cleanBarcodeText(String s) {
        return cleanBarcodeText(s, false);
    }

    private static String cleanBarcodePayloadText(String s) {
        return cleanBarcodeText(s, true);
    }

    private static String cleanBarcodeText(String s, boolean keepSemicolon) {
        if (s == null) return "";
        String value = java.text.Normalizer.normalize(s.trim(), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        value = value.replace('È', 'E').replace('É', 'E').replace('À', 'A').replace('Ç', 'C');
        if (!keepSemicolon) value = value.replace(';', '_');
        // Nel payload QR preservare '=' per il campo RECIPEUID=<GUID>.
        if (!keepSemicolon) value = value.replace('=', '_');
        value = value.replace('|', '_');
        value = value.replaceAll("[^\\x20-\\x7E]", "_");
        return value;
    }



    private String getSelectedFormuleKey() {
        return getSharedFormuleHeaderText().trim().toUpperCase();
    }

    private String buildAssociationKey(String formuleKey, String suffix) {
        String f = formuleKey == null ? "" : formuleKey.trim().toUpperCase();
        return suffix + "." + f;
    }

    private void loadRecipeAssociations() {
        recipeByFormule.clear();
        recipeByFormuleLeft.clear();
        recipeByFormuleRight.clear();
        recipeIdByFormule.clear();
        recipeIdByFormuleLeft.clear();
        recipeIdByFormuleRight.clear();
        recipeUidByFormule.clear();
        recipeUidByFormuleLeft.clear();
        recipeUidByFormuleRight.clear();
        File file = new File(RECIPE_ASSOCIATIONS_FILE);
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            if (!file.exists()) file.createNewFile();

            Properties props = new Properties();
            try (FileInputStream in = new FileInputStream(file)) {
                props.load(in);
            }

            for (String key : props.stringPropertyNames()) {
                String rawKey = key == null ? "" : key.trim();
                String recipe = props.getProperty(key, "");
                if (rawKey.isEmpty() || recipe == null || recipe.trim().isEmpty()) continue;

                String upperKey = rawKey.toUpperCase();
                if (upperKey.startsWith("UID.")) {
                    String uidKey = rawKey.substring(4).trim().toUpperCase();
                    String normalizedUid;
                    try { normalizedUid = java.util.UUID.fromString(recipe.trim()).toString(); }
                    catch (IllegalArgumentException ex) { continue; }
                    if (uidKey.startsWith("LEFT.")) recipeUidByFormuleLeft.put(uidKey.substring(5), normalizedUid);
                    else if (uidKey.startsWith("RIGHT.")) recipeUidByFormuleRight.put(uidKey.substring(6), normalizedUid);
                    else if (uidKey.startsWith("SYNC.")) recipeUidByFormule.put(uidKey.substring(5), normalizedUid);
                } else if (upperKey.startsWith("ID.")) {
                    String idKey = rawKey.substring("ID.".length()).trim();
                    String idUpper = idKey.toUpperCase();
                    Integer id;
                    try {
                        id = Integer.valueOf(recipe.trim());
                    } catch (Exception ignored) {
                        continue;
                    }
                    if (idUpper.startsWith("LEFT.")) {
                        String formula = idKey.substring("LEFT.".length()).trim().toUpperCase();
                        if (!formula.isEmpty()) recipeIdByFormuleLeft.put(formula, id);
                    } else if (idUpper.startsWith("RIGHT.")) {
                        String formula = idKey.substring("RIGHT.".length()).trim().toUpperCase();
                        if (!formula.isEmpty()) recipeIdByFormuleRight.put(formula, id);
                    } else if (idUpper.startsWith("SYNC.")) {
                        String formula = idKey.substring("SYNC.".length()).trim().toUpperCase();
                        if (!formula.isEmpty()) recipeIdByFormule.put(formula, id);
                    }
                } else if (upperKey.startsWith("LEFT.")) {
                    String formula = rawKey.substring("LEFT.".length()).trim().toUpperCase();
                    if (!formula.isEmpty()) recipeByFormuleLeft.put(formula, recipe.trim());
                } else if (upperKey.startsWith("RIGHT.")) {
                    String formula = rawKey.substring("RIGHT.".length()).trim().toUpperCase();
                    if (!formula.isEmpty()) recipeByFormuleRight.put(formula, recipe.trim());
                } else if (upperKey.startsWith("SYNC.")) {
                    String formula = rawKey.substring("SYNC.".length()).trim().toUpperCase();
                    if (!formula.isEmpty()) recipeByFormule.put(formula, recipe.trim());
                } else {
                    // Compatibilite avec les versions v18.xx : l'ancienne cle etait simplement le nom de la formule.
                    String formula = rawKey.trim().toUpperCase();
                    if (!formula.isEmpty()) recipeByFormule.put(formula, recipe.trim());
                }
            }
        } catch (Exception ex) {
            ex.printStackTrace();
            JOptionPane.showMessageDialog(this,
                    "Erreur de chargement du fichier d'associations : " + fullError(ex),
                    "Associations recettes",
                    JOptionPane.WARNING_MESSAGE);
        }
    }

    private static final String CHOICES_SEP = "\u001F";
    private static final int LABEL2_OFFSET = 1000; // lignes de l'étiquette 2 (PHASE B) : Ordre >= 1000

    // Formules créées avec COPIER : stockées dans la base (dbo.TicketFormuleCopies + lignes).
    private static void ensureCopiedFormuleTables(Connection conn) throws Exception {
        try (java.sql.Statement st = conn.createStatement()) {
            st.execute("IF OBJECT_ID('dbo.TicketFormuleCopies','U') IS NULL "
                    + "CREATE TABLE dbo.TicketFormuleCopies ("
                    + "Nom NVARCHAR(200) NOT NULL PRIMARY KEY, "
                    + "Temperature NVARCHAR(50) NULL, "
                    + "DateModif DATETIME NOT NULL DEFAULT GETDATE(), "
                    + "Temperature2 NVARCHAR(50) NULL)");
            st.execute("IF COL_LENGTH('dbo.TicketFormuleCopies','Temperature2') IS NULL "
                    + "ALTER TABLE dbo.TicketFormuleCopies ADD Temperature2 NVARCHAR(50) NULL");
            st.execute("IF OBJECT_ID('dbo.FormuleSeed','U') IS NULL "
                    + "CREATE TABLE dbo.FormuleSeed (App NVARCHAR(30) NOT NULL PRIMARY KEY, "
                    + "DateSeed DATETIME NOT NULL DEFAULT GETDATE())");
            st.execute("IF OBJECT_ID('dbo.TicketFormuleCopiesLignes','U') IS NULL "
                    + "CREATE TABLE dbo.TicketFormuleCopiesLignes ("
                    + "Nom NVARCHAR(200) NOT NULL, "
                    + "Ordre INT NOT NULL, "
                    + "Type NVARCHAR(30) NOT NULL, "
                    + "Label NVARCHAR(200) NULL, "
                    + "Valeur NVARCHAR(200) NULL, "
                    + "Unite NVARCHAR(50) NULL, "
                    + "Choix NVARCHAR(MAX) NULL, "
                    + "PRIMARY KEY (Nom, Ordre))");
        }
    }

    // Connexion partagée avec ZBEC.java (même base "Mondo").
    static Connection openMondoConnection() throws Exception {
        Class.forName("com.microsoft.sqlserver.jdbc.SQLServerDriver");
        DriverManager.setLoginTimeout(5);
        return DriverManager.getConnection(RECIPES_DB_URL, RECIPES_DB_USER, RECIPES_DB_PASS);
    }

    // Toutes les formules (d'origine et copies) sont stockées en base et peuvent être supprimées.
    private void deleteCurrentCopiedFormule() {
        String name = getSelectedFormule();
        if (name == null || !copiedFormules.containsKey(name.trim().toUpperCase())) {
            JOptionPane.showMessageDialog(this,
                    "Formule introuvable dans la base (base non disponible ?).",
                    "Supprimer formule", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        String key = name.trim().toUpperCase();
        if (formulaModel.getSize() <= 1) {
            JOptionPane.showMessageDialog(this, "Impossible de supprimer la dernière formule.",
                    "Supprimer formule", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        int answer = JOptionPane.showConfirmDialog(this,
                "Supprimer définitivement la formule \"" + key + "\" ?",
                "Supprimer formule", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (answer != JOptionPane.YES_OPTION) return;

        try (Connection conn = openMondoConnection()) {
            ensureCopiedFormuleTables(conn);
            conn.setAutoCommit(false);
            try {
                for (String sql : new String[] {
                        "DELETE FROM dbo.TicketFormuleCopiesLignes WHERE Nom = ?",
                        "DELETE FROM dbo.TicketFormuleCopies WHERE Nom = ?" }) {
                    try (PreparedStatement ps = conn.prepareStatement(sql)) {
                        ps.setString(1, key);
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
                    "Supprimer formule", JOptionPane.ERROR_MESSAGE);
            return;
        }
        copiedFormules.remove(key);
        formulaModel.removeElement(key);
        if (formulaModel.getSize() > 0) cmbFormule.setSelectedIndex(0);
        ticketLeft.applyFormuleDefaults();
        ticketRight.applyFormuleDefaults();
    }

    private static void insertFormule(Connection conn, String name, FormuleData d) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO dbo.TicketFormuleCopies (Nom, Temperature, Temperature2) VALUES (?, ?, ?)")) {
            ps.setString(1, name);
            ps.setString(2, d.temperature == null ? "" : d.temperature);
            ps.setString(3, d.label2 == null ? null : (d.label2.temperature == null ? "" : d.label2.temperature));
            ps.executeUpdate();
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO dbo.TicketFormuleCopiesLignes (Nom, Ordre, Type, Label, Valeur, Unite, Choix) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?)")) {
            for (int pass = 0; pass < 2; pass++) {
                FormuleData src = pass == 0 ? d : d.label2;
                if (src == null) continue;
                for (int i = 0; i < src.lines.size(); i++) {
                    LineData l = src.lines.get(i);
                    ps.setString(1, name);
                    ps.setInt(2, pass == 0 ? i : LABEL2_OFFSET + i);
                    ps.setString(3, l.type.name());
                    ps.setString(4, l.label == null ? "" : l.label);
                    ps.setString(5, l.value == null ? "" : l.value);
                    ps.setString(6, l.unit == null ? "" : l.unit);
                    ps.setString(7, l.choices == null ? null : String.join(CHOICES_SEP, l.choices));
                    ps.addBatch();
                }
            }
            ps.executeBatch();
        }
    }

    private void saveCopiedFormule(String name, FormuleData d) {
        try (Connection conn = openMondoConnection()) {
            ensureCopiedFormuleTables(conn);
            conn.setAutoCommit(false);
            try {
                for (String sql : new String[] {
                        "DELETE FROM dbo.TicketFormuleCopiesLignes WHERE Nom = ?",
                        "DELETE FROM dbo.TicketFormuleCopies WHERE Nom = ?" }) {
                    try (PreparedStatement ps = conn.prepareStatement(sql)) {
                        ps.setString(1, name);
                        ps.executeUpdate();
                    }
                }
                insertFormule(conn, name, d);
                conn.commit();
            } catch (Exception ex) {
                conn.rollback();
                throw ex;
            }
        } catch (Exception ex) {
            ex.printStackTrace();
            JOptionPane.showMessageDialog(this,
                    "Erreur d'enregistrement de la formule dans la base : " + fullError(ex),
                    "Formules copiées", JOptionPane.ERROR_MESSAGE);
        }
    }

    private static boolean sameData(FormuleData x, FormuleData y) {
        if (!nz(x.temperature).equals(nz(y.temperature)) || x.lines.size() != y.lines.size()) return false;
        for (int i = 0; i < x.lines.size(); i++) {
            LineData p = x.lines.get(i), q = y.lines.get(i);
            if (p.type != q.type || !nz(p.label).equals(nz(q.label)) || !nz(p.value).equals(nz(q.value))
                    || !nz(p.unit).equals(nz(q.unit))) return false;
        }
        return true;
    }

    private static String nz(String s) { return s == null ? "" : s; }

    /** Première utilisation : écrit dans la base toutes les formules d'origine (définies dans le code). */
    private void seedBuiltInFormules(Connection conn) throws Exception {
        conn.setAutoCommit(false);
        try {
            java.util.Set<String> existing = new java.util.HashSet<String>();
            try (PreparedStatement ps = conn.prepareStatement("SELECT Nom FROM dbo.TicketFormuleCopies");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) existing.add(rs.getString(1).trim().toUpperCase());
            }
            for (String f : FORMULES) {
                String name = f.trim().toUpperCase();
                if (existing.contains(name)) continue; // une copie utilisateur du même nom reste prioritaire
                FormuleData d1 = getFormuleData(name, 1);
                FormuleData d2 = getFormuleData(name, 2);
                if (!sameData(d1, d2)) d1.label2 = d2;
                insertFormule(conn, name, d1);
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO dbo.FormuleSeed (App) VALUES ('TICKETFORMULA')")) {
                ps.executeUpdate();
            }
            conn.commit();
        } catch (Exception ex) {
            conn.rollback();
            throw ex;
        } finally {
            conn.setAutoCommit(true);
        }
    }

    private void loadCopiedFormules() {
        try (Connection conn = openMondoConnection()) {
            ensureCopiedFormuleTables(conn);
            boolean seeded;
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT COUNT(*) FROM dbo.FormuleSeed WHERE App = 'TICKETFORMULA'");
                 ResultSet rs = ps.executeQuery()) {
                rs.next();
                seeded = rs.getInt(1) > 0;
            }
            if (!seeded) seedBuiltInFormules(conn);

            Map<String, FormuleData> loaded = new LinkedHashMap<String, FormuleData>();
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT Nom, Temperature, Temperature2 FROM dbo.TicketFormuleCopies ORDER BY DateModif, Nom");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    FormuleData d = new FormuleData();
                    d.temperature = nz(rs.getString("Temperature"));
                    String t2 = rs.getString("Temperature2");
                    if (t2 != null) { d.label2 = new FormuleData(); d.label2.temperature = t2; }
                    loaded.put(rs.getString("Nom").trim().toUpperCase(), d);
                }
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT Nom, Ordre, Type, Label, Valeur, Unite, Choix FROM dbo.TicketFormuleCopiesLignes "
                            + "ORDER BY Nom, Ordre");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    FormuleData d = loaded.get(rs.getString("Nom").trim().toUpperCase());
                    if (d == null) continue;
                    String ch = rs.getString("Choix");
                    String[] choices = ch == null ? null : ch.split(CHOICES_SEP, -1);
                    LineData l = new LineData(LineType.valueOf(rs.getString("Type")),
                            nz(rs.getString("Label")), nz(rs.getString("Valeur")),
                            nz(rs.getString("Unite")), choices);
                    if (rs.getInt("Ordre") >= LABEL2_OFFSET) {
                        if (d.label2 == null) d.label2 = new FormuleData();
                        d.label2.lines.add(l);
                    } else {
                        d.lines.add(l);
                    }
                }
            }
            // Les formules d'origine absentes de la base ont été supprimées par l'utilisateur.
            for (String f : FORMULES) {
                String name = f.trim().toUpperCase();
                if (!loaded.containsKey(name)) formulaModel.removeElement(f);
            }
            for (Map.Entry<String, FormuleData> e : loaded.entrySet()) {
                copiedFormules.put(e.getKey(), e.getValue());
                if (formulaModel.getIndexOf(e.getKey()) < 0) formulaModel.addElement(e.getKey());
            }
        } catch (Exception ex) {
            ex.printStackTrace();
            JOptionPane.showMessageDialog(this,
                    "Erreur de chargement des formules depuis la base : " + fullError(ex),
                    "Formules", JOptionPane.WARNING_MESSAGE);
        }
    }

    private void saveRecipeAssociations() {
        File file = new File(RECIPE_ASSOCIATIONS_FILE);
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();

            Properties props = new Properties();
            for (Map.Entry<String, String> entry : recipeByFormule.entrySet()) {
                String formula = entry.getKey() == null ? "" : entry.getKey().trim().toUpperCase();
                String recipe = entry.getValue() == null ? "" : entry.getValue().trim();
                if (!formula.isEmpty() && !recipe.isEmpty()) {
                    props.setProperty(formula, recipe); // ancien format conserve pour compatibilite
                    props.setProperty(buildAssociationKey(formula, "SYNC"), recipe);
                }
            }
            for (Map.Entry<String, String> entry : recipeByFormuleLeft.entrySet()) {
                String formula = entry.getKey() == null ? "" : entry.getKey().trim().toUpperCase();
                String recipe = entry.getValue() == null ? "" : entry.getValue().trim();
                if (!formula.isEmpty() && !recipe.isEmpty()) props.setProperty(buildAssociationKey(formula, "LEFT"), recipe);
            }
            for (Map.Entry<String, String> entry : recipeByFormuleRight.entrySet()) {
                String formula = entry.getKey() == null ? "" : entry.getKey().trim().toUpperCase();
                String recipe = entry.getValue() == null ? "" : entry.getValue().trim();
                if (!formula.isEmpty() && !recipe.isEmpty()) props.setProperty(buildAssociationKey(formula, "RIGHT"), recipe);
            }
            storeRecipeIds(props, recipeIdByFormule, "SYNC");
            storeRecipeIds(props, recipeIdByFormuleLeft, "LEFT");
            storeRecipeIds(props, recipeIdByFormuleRight, "RIGHT");
            storeRecipeUids(props, recipeUidByFormule, "SYNC");
            storeRecipeUids(props, recipeUidByFormuleLeft, "LEFT");
            storeRecipeUids(props, recipeUidByFormuleRight, "RIGHT");

            try (FileOutputStream out = new FileOutputStream(file)) {
                props.store(out, "Associations Formule -> Recette");
            }
        } catch (Exception ex) {
            ex.printStackTrace();
            JOptionPane.showMessageDialog(this,
                    "Erreur d'enregistrement du fichier d'associations : " + fullError(ex),
                    "Associations recettes",
                    JOptionPane.ERROR_MESSAGE);
        }
    }

    private void storeRecipeIds(Properties props, Map<String, Integer> ids, String suffix) {
        for (Map.Entry<String, Integer> entry : ids.entrySet()) {
            String formula = entry.getKey() == null ? "" : entry.getKey().trim().toUpperCase();
            Integer id = entry.getValue();
            if (!formula.isEmpty() && id != null) {
                props.setProperty("ID." + buildAssociationKey(formula, suffix), String.valueOf(id));
            }
        }
    }

    private void storeRecipeUids(Properties props, Map<String, String> uids, String suffix) {
        for (Map.Entry<String, String> e : uids.entrySet()) {
            if (e.getValue() != null && !e.getValue().isBlank())
                props.setProperty("UID." + buildAssociationKey(e.getKey(), suffix), e.getValue());
        }
    }

    private String getRecipeUidForTarget(String formulaKey, String target) {
        if ("LEFT".equals(target)) return recipeUidByFormuleLeft.get(formulaKey);
        if ("RIGHT".equals(target)) return recipeUidByFormuleRight.get(formulaKey);
        if ("BOTH".equals(target)) {
            String l = recipeUidByFormuleLeft.get(formulaKey);
            String r = recipeUidByFormuleRight.get(formulaKey);
            return l != null && l.equals(r) ? l : null;
        }
        return recipeUidByFormule.get(formulaKey);
    }

    private String getRecipeUidForTicket(TicketEditorPanel ticket) {
        String key = getSelectedFormuleKey();
        return getRecipeUidForTarget(key,
                chkSyncLabels.isSelected() ? "SYNC" : ticket == ticketRight ? "RIGHT" : "LEFT");
    }

    private String cleanRecipeValue(String recipe) {
        return recipe == null ? "" : recipe.trim();
    }

    private boolean hasRecipe(String recipe) {
        String r = cleanRecipeValue(recipe);
        return !r.isEmpty() && !"-".equals(r);
    }

    private String getAssociatedRecipeForCurrentFormule() {
        String recipe = recipeByFormule.get(getSelectedFormuleKey());
        return cleanRecipeValue(recipe);
    }

    private String getAssociatedRecipeForLeftTicket() {
        String recipe = recipeByFormuleLeft.get(getSelectedFormuleKey());
        return cleanRecipeValue(recipe);
    }

    private String getAssociatedRecipeForRightTicket() {
        String recipe = recipeByFormuleRight.get(getSelectedFormuleKey());
        return cleanRecipeValue(recipe);
    }

    private String getAssociatedRecipeForTicket(TicketEditorPanel ticket) {
        if (chkSyncLabels.isSelected()) return getAssociatedRecipeForCurrentFormule();
        if (ticket == ticketRight) return getAssociatedRecipeForRightTicket();
        return getAssociatedRecipeForLeftTicket();
    }

    private void initializeIndependentRecipesFromSynchronizedRecipe() {
        String formulaKey = getSelectedFormuleKey();
        String syncRecipe = getAssociatedRecipeForCurrentFormule();
        if (!hasRecipe(syncRecipe)) return;
        Integer syncId = recipeIdByFormule.get(formulaKey);
        if (!hasRecipe(recipeByFormuleLeft.get(formulaKey))) {
            recipeByFormuleLeft.put(formulaKey, syncRecipe);
            if (syncId != null) recipeIdByFormuleLeft.put(formulaKey, syncId);
            String uid = recipeUidByFormule.get(formulaKey);
            if (uid != null) recipeUidByFormuleLeft.put(formulaKey, uid);
        }
        if (!hasRecipe(recipeByFormuleRight.get(formulaKey))) {
            recipeByFormuleRight.put(formulaKey, syncRecipe);
            if (syncId != null) recipeIdByFormuleRight.put(formulaKey, syncId);
            String uid = recipeUidByFormule.get(formulaKey);
            if (uid != null) recipeUidByFormuleRight.put(formulaKey, uid);
        }
        saveRecipeAssociations();
    }

    private void updateAssociatedRecipeLabel() {
        String formulaKey = getSelectedFormuleKey();
        if (chkSyncLabels.isSelected()) {
            String recipe = formatRecipeWithId(getAssociatedRecipeForCurrentFormule(), recipeIdByFormule.get(formulaKey));
            lblAssociatedRecipe.setText(recipe.isEmpty() ? "Recette associée : -" : "Recette associée : " + recipe);
        } else {
            String left = formatRecipeWithId(getAssociatedRecipeForLeftTicket(), recipeIdByFormuleLeft.get(formulaKey));
            String right = formatRecipeWithId(getAssociatedRecipeForRightTicket(), recipeIdByFormuleRight.get(formulaKey));
            lblAssociatedRecipe.setText("Gauche : " + (left.isEmpty() ? "-" : left) + "   |   Droite : " + (right.isEmpty() ? "-" : right));
        }
        ticketLeft.refreshBarcode();
        ticketRight.refreshBarcode();
    }

    private String formatRecipeWithId(String recipe, Integer id) {
        String r = cleanRecipeValue(recipe);
        if (r.isEmpty() || id == null) return r;
        return r + " (N° " + id + ")";
    }

    private String askAssociationTargetWhenUnsynchronized() {
        String[] options = {"Étiquette gauche", "Étiquette droite", "Les deux étiquettes", "Annuler"};
        int answer = JOptionPane.showOptionDialog(this,
                "Les deux étiquettes ne sont pas synchronisées.\nQuelle association voulez-vous modifier ?",
                "Association recette",
                JOptionPane.DEFAULT_OPTION,
                JOptionPane.QUESTION_MESSAGE,
                null,
                options,
                options[0]);
        if (answer == 0) return "LEFT";
        if (answer == 1) return "RIGHT";
        if (answer == 2) return "BOTH";
        return "";
    }

    private String getCurrentRecipeForTarget(String formulaKey, String target) {
        if ("LEFT".equals(target)) return cleanRecipeValue(recipeByFormuleLeft.get(formulaKey));
        if ("RIGHT".equals(target)) return cleanRecipeValue(recipeByFormuleRight.get(formulaKey));
        if ("BOTH".equals(target)) {
            String left = cleanRecipeValue(recipeByFormuleLeft.get(formulaKey));
            String right = cleanRecipeValue(recipeByFormuleRight.get(formulaKey));
            return left.equals(right) ? left : "";
        }
        return cleanRecipeValue(recipeByFormule.get(formulaKey));
    }

    private String buildDialogFormulaName(String formulaKey, String target) {
        if ("LEFT".equals(target)) return formulaKey + " - étiquette gauche";
        if ("RIGHT".equals(target)) return formulaKey + " - étiquette droite";
        if ("BOTH".equals(target)) return formulaKey + " - les deux étiquettes";
        return formulaKey;
    }

    private void setRecipeForTarget(String formulaKey, String target, String selectedRecipe, Integer selectedRecipeId, String selectedUid) {
        String recipe = selectedRecipe == null ? "" : selectedRecipe.trim();
        Integer id = recipe.isEmpty() ? null : selectedRecipeId;
        String uid = recipe.isEmpty() ? null : selectedUid;
        if ("LEFT".equals(target)) {
            if (recipe.isEmpty()) recipeByFormuleLeft.remove(formulaKey); else recipeByFormuleLeft.put(formulaKey, recipe);
            if (id == null) recipeIdByFormuleLeft.remove(formulaKey); else recipeIdByFormuleLeft.put(formulaKey, id);
            if (uid == null) recipeUidByFormuleLeft.remove(formulaKey); else recipeUidByFormuleLeft.put(formulaKey, uid);
        } else if ("RIGHT".equals(target)) {
            if (recipe.isEmpty()) recipeByFormuleRight.remove(formulaKey); else recipeByFormuleRight.put(formulaKey, recipe);
            if (id == null) recipeIdByFormuleRight.remove(formulaKey); else recipeIdByFormuleRight.put(formulaKey, id);
            if (uid == null) recipeUidByFormuleRight.remove(formulaKey); else recipeUidByFormuleRight.put(formulaKey, uid);
        } else if ("BOTH".equals(target)) {
            if (recipe.isEmpty()) {
                recipeByFormuleLeft.remove(formulaKey);
                recipeByFormuleRight.remove(formulaKey);
            } else {
                recipeByFormuleLeft.put(formulaKey, recipe);
                recipeByFormuleRight.put(formulaKey, recipe);
            }
            if (uid == null) { recipeUidByFormuleLeft.remove(formulaKey); recipeUidByFormuleRight.remove(formulaKey); }
            else { recipeUidByFormuleLeft.put(formulaKey, uid); recipeUidByFormuleRight.put(formulaKey, uid); }
            if (id == null) {
                recipeIdByFormuleLeft.remove(formulaKey);
                recipeIdByFormuleRight.remove(formulaKey);
            } else {
                recipeIdByFormuleLeft.put(formulaKey, id);
                recipeIdByFormuleRight.put(formulaKey, id);
            }
        } else {
            if (recipe.isEmpty()) recipeByFormule.remove(formulaKey); else recipeByFormule.put(formulaKey, recipe);
            if (id == null) recipeIdByFormule.remove(formulaKey); else recipeIdByFormule.put(formulaKey, id);
            if (uid == null) recipeUidByFormule.remove(formulaKey); else recipeUidByFormule.put(formulaKey, uid);
        }
    }

    private Integer getCurrentRecipeIdForTarget(String formulaKey, String target) {
        if ("LEFT".equals(target)) return recipeIdByFormuleLeft.get(formulaKey);
        if ("RIGHT".equals(target)) return recipeIdByFormuleRight.get(formulaKey);
        if ("BOTH".equals(target)) {
            Integer left = recipeIdByFormuleLeft.get(formulaKey);
            Integer right = recipeIdByFormuleRight.get(formulaKey);
            return left != null && left.equals(right) ? left : null;
        }
        return recipeIdByFormule.get(formulaKey);
    }

    private void associateRecipeToCurrentFormule() {
        final String formulaKey = getSelectedFormuleKey();
        final String target;
        if (chkSyncLabels.isSelected()) {
            target = "SYNC";
        } else {
            String selectedTarget = askAssociationTargetWhenUnsynchronized();
            if (selectedTarget.isEmpty()) return;
            target = selectedTarget;
        }
        final String currentRecipe = getCurrentRecipeForTarget(formulaKey, target);
        final Integer currentRecipeId = getCurrentRecipeIdForTarget(formulaKey, target);

        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        SwingWorker<List<RecipeRow>, Void> worker = new SwingWorker<List<RecipeRow>, Void>() {
            protected List<RecipeRow> doInBackground() throws Exception {
                return loadRecipesFromDb();
            }

            protected void done() {
                setCursor(Cursor.getDefaultCursor());
                try {
                    List<RecipeRow> recipes = get();
                    RecipeSelectionDialog dialog = new RecipeSelectionDialog(TicketFormula.this, buildDialogFormulaName(formulaKey, target), recipes, currentRecipe, currentRecipeId);
                    dialog.setVisible(true);
                    if (!dialog.isSaved()) return;

                    setRecipeForTarget(formulaKey, target, dialog.getSelectedRecipe(), dialog.getSelectedRecipeId(), dialog.getSelectedRecipeUid());
                    saveRecipeAssociations();
                    updateAssociatedRecipeLabel();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    JOptionPane.showMessageDialog(TicketFormula.this,
                            "Erreur de lecture des recettes depuis SRV-BAMBURY / MONDO / dbo.Recipes : " + fullError(ex),
                            "Association recette",
                            JOptionPane.ERROR_MESSAGE);
                }
            }
        };
        worker.execute();
    }

    // V21.00: elargi de "private" a "package" + "static" (n'utilise que les constantes
    // statiques RECIPES_DB_URL/USER/PASS, aucun etat d'instance) pour que ProdMelBanb.java
    // puisse appeler TicketFormula.loadRecipesFromDb() sans instancier TicketFormula, et
    // reutiliser ainsi le meme dialogue/la meme requete dbo.Recipes que "ASSOCIER RECETTE".
    static List<RecipeRow> loadRecipesFromDb() throws Exception {
        Class.forName("com.microsoft.sqlserver.jdbc.SQLServerDriver");
        DriverManager.setLoginTimeout(5);

        String sql =
                "SELECT Id, CONVERT(varchar(36), RecipeUID) AS RecipeUID, LTRIM(RTRIM(Descrizione)) AS Descrizione " +
                "FROM dbo.Recipes " +
                "WHERE Descrizione IS NOT NULL AND LTRIM(RTRIM(Descrizione)) <> '' " +
                "ORDER BY LTRIM(RTRIM(Descrizione)), Id";

        List<RecipeRow> result = new ArrayList<RecipeRow>();
        try (Connection conn = DriverManager.getConnection(RECIPES_DB_URL, RECIPES_DB_USER, RECIPES_DB_PASS);
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                int id = rs.getInt("Id");
                String descrizione = rs.getString("Descrizione");
                if (descrizione != null && !descrizione.trim().isEmpty()) {
                    result.add(new RecipeRow(id, descrizione, rs.getString("RecipeUID")));
                }
            }
        }
        return result;
    }

    private void copyCurrentFormule() {
        FormuleData source = ticketLeft.captureFormuleDefinition();
        String currentName = getSelectedFormule();
        FormuleEditDialog dialog = new FormuleEditDialog(this, currentName, source);
        dialog.setVisible(true);
        if (!dialog.isSaved()) return;

        String newName = dialog.getFormuleName().trim().toUpperCase();
        if (newName.isEmpty()) return;
        if (formulaModel.getIndexOf(newName) >= 0) {
            int answer = JOptionPane.showConfirmDialog(this,
                    "La formule \"" + newName + "\" existe déjà.\nVoulez-vous la remplacer ?",
                    "Formule existante", JOptionPane.YES_NO_OPTION);
            if (answer != JOptionPane.YES_OPTION) return;
        } else {
            formulaModel.addElement(newName);
        }
        copiedFormules.put(newName, dialog.getFormuleData().copy());
        saveCopiedFormule(newName, copiedFormules.get(newName));
        cmbFormule.setSelectedItem(newName);
        ticketLeft.applyFormuleDefaults();
        ticketRight.applyFormuleDefaults();
    }

    private static String toBase32(byte[] data) {
        final String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
        StringBuilder out = new StringBuilder((data.length * 8 + 4) / 5);
        int buffer = 0, bits = 0;
        for (byte b : data) {
            buffer = (buffer << 8) | (b & 0xff);
            bits += 8;
            while (bits >= 5) {
                bits -= 5;
                out.append(alphabet.charAt((buffer >> bits) & 31));
            }
        }
        if (bits > 0) out.append(alphabet.charAt((buffer << (5 - bits)) & 31));
        return out.toString();
    }

    private static String[] comboChoicesForName(String name) {
        if ("COULEUR".equals(name)) return COULEUR_CHOICES;
        if ("TITANE".equals(name)) return TITANE_CHOICES;
        if ("SILANO".equals(name)) return SILANO_CHOICES;
        if ("HUILE".equals(name)) return HUILE_CHOICES;
        if ("GRANULES".equals(name)) return TITANE_CHOICES;
        return new String[] {""};
    }

    static class FormuleEditDialog extends JDialog {
        private final JTextField txtName = new JTextField();
        private final JTextField txtTemp = new JTextField();
        private final DefaultListModel<LineData> lineModel = new DefaultListModel<LineData>();
        private final JList<LineData> lineList = new JList<LineData>(lineModel);
        private boolean saved = false;

        FormuleEditDialog(JFrame owner, String currentName, FormuleData source) {
            super(owner, "Copier une formule", true);
            setSize(760, 560);
            setLocationRelativeTo(owner);
            setLayout(new BorderLayout(8, 8));

            JPanel top = new JPanel(new GridLayout(2, 2, 6, 6));
            top.setBorder(new EmptyBorder(10, 10, 0, 10));
            top.add(new JLabel("Nom de la nouvelle formule :"));
            txtName.setText((currentName == null ? "" : currentName.trim().toUpperCase()) + " COPIER");
            top.add(txtName);
            top.add(new JLabel("Température :"));
            txtTemp.setText(source == null ? "" : source.temperature);
            top.add(txtTemp);
            add(top, BorderLayout.NORTH);

            lineList.setCellRenderer((list, value, index, isSelected, cellHasFocus) -> {
                JLabel l = new JLabel(formatLine(value));
                l.setOpaque(true);
                l.setBorder(new EmptyBorder(4, 6, 4, 6));
                l.setBackground(isSelected ? list.getSelectionBackground() : Color.WHITE);
                l.setForeground(isSelected ? list.getSelectionForeground() : Color.BLACK);
                return l;
            });
            if (source != null) for (LineData line : source.lines) lineModel.addElement(line.copy());
            add(new JScrollPane(lineList), BorderLayout.CENTER);

            JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT));
            JButton add = new JButton("Ajouter ligne");
            JButton edit = new JButton("Modifier ligne");
            JButton remove = new JButton("Supprimer ligne");
            JButton up = new JButton("Monter");
            JButton down = new JButton("Descendre");
            add.addActionListener(e -> addLine());
            edit.addActionListener(e -> editSelectedLine());
            remove.addActionListener(e -> removeSelectedLine());
            up.addActionListener(e -> moveSelected(-1));
            down.addActionListener(e -> moveSelected(1));
            buttons.add(add); buttons.add(edit); buttons.add(remove); buttons.add(up); buttons.add(down);

            JPanel south = new JPanel(new BorderLayout());
            south.add(buttons, BorderLayout.CENTER);
            JPanel okCancel = new JPanel(new FlowLayout(FlowLayout.RIGHT));
            JButton ok = new JButton("Enregistrer la formule");
            JButton cancel = new JButton("Annuler");
            ok.addActionListener(e -> { saved = true; setVisible(false); });
            cancel.addActionListener(e -> setVisible(false));
            okCancel.add(ok); okCancel.add(cancel);
            south.add(okCancel, BorderLayout.SOUTH);
            add(south, BorderLayout.SOUTH);
        }

        boolean isSaved() { return saved; }
        String getFormuleName() { return txtName.getText() == null ? "" : txtName.getText(); }
        FormuleData getFormuleData() {
            FormuleData d = new FormuleData();
            d.temperature = txtTemp.getText() == null ? "" : txtTemp.getText().trim();
            for (int i = 0; i < lineModel.size(); i++) d.lines.add(lineModel.get(i).copy());
            return d;
        }

        private String formatLine(LineData l) {
            if (l == null) return "";
            String t = l.type == LineType.CUSTOM_COMBO ? "COMBO" : l.type.toString();
            String base = t + " | " + nullToEmpty(l.label) + " | " + nullToEmpty(l.value) + " | " + nullToEmpty(l.unit);
            if (l.choices != null) base += " | valeurs=" + Arrays.toString(l.choices);
            return base;
        }

        private void addLine() {
            LineData l = askLine(null);
            if (l != null) lineModel.addElement(l);
        }
        private void editSelectedLine() {
            int idx = lineList.getSelectedIndex();
            if (idx < 0) return;
            LineData l = askLine(lineModel.get(idx));
            if (l != null) lineModel.set(idx, l);
        }
        private void removeSelectedLine() {
            int idx = lineList.getSelectedIndex();
            if (idx >= 0) lineModel.remove(idx);
        }
        private void moveSelected(int delta) {
            int idx = lineList.getSelectedIndex();
            int ni = idx + delta;
            if (idx < 0 || ni < 0 || ni >= lineModel.size()) return;
            LineData l = lineModel.remove(idx);
            lineModel.add(ni, l);
            lineList.setSelectedIndex(ni);
        }

        private LineData askLine(LineData old) {
            String[] modes = {"TITRE", "TEXTE LIBRE", "VALEUR FIXE", "LISTE DÉROULANTE"};
            String initialMode = "TEXTE LIBRE";
            if (old != null) {
                if (old.type == LineType.TITLE) initialMode = "TITRE";
                else if (old.type == LineType.FIXED_VALUE) initialMode = "VALEUR FIXE";
                else if (old.type == LineType.CUSTOM_COMBO || old.type == LineType.SILANO || old.type == LineType.HUILE || old.type == LineType.COULEUR || old.type == LineType.TITANE || old.type == LineType.GRANULES) initialMode = "LISTE DÉROULANTE";
            }
            String mode = (String) JOptionPane.showInputDialog(this, "Type de ligne :", "Ligne", JOptionPane.QUESTION_MESSAGE, null, modes, initialMode);
            if (mode == null) return null;

            JTextField label = new JTextField(old == null ? "" : nullToEmpty(old.label));
            JTextField value = new JTextField(old == null ? "" : nullToEmpty(old.value));
            JTextField unit = new JTextField(old == null ? "" : nullToEmpty(old.unit));
            JPanel p = new JPanel(new GridLayout(3, 2, 6, 6));
            p.add(new JLabel("Texte/Étiquette :")); p.add(label);
            p.add(new JLabel("Valeur :")); p.add(value);
            p.add(new JLabel("Unité :")); p.add(unit);
            if (JOptionPane.showConfirmDialog(this, p, "Détails de la ligne", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return null;

            if ("TITRE".equals(mode)) return new LineData(LineType.TITLE, label.getText(), "", "");
            if ("VALEUR FIXE".equals(mode)) return new LineData(LineType.FIXED_VALUE, label.getText(), value.getText(), unit.getText());
            if ("TEXTE LIBRE".equals(mode)) return new LineData(LineType.TEXT_VALUE, label.getText(), value.getText(), unit.getText());

            String[] comboOptions = {"COULEUR", "TITANE", "SILANO", "HUILE", "GRANULES", "CRÉER UNE NOUVELLE LISTE"};
            String comboName = (String) JOptionPane.showInputDialog(this, "Utiliser une liste existante ou créer une nouvelle liste ?", "Liste déroulante", JOptionPane.QUESTION_MESSAGE, null, comboOptions, comboOptions[0]);
            if (comboName == null) return null;
            if ("CRÉER UNE NOUVELLE LISTE".equals(comboName)) {
                String vals = JOptionPane.showInputDialog(this, "Saisissez les valeurs séparées par des virgules", "");
                if (vals == null) return null;
                String[] choices = buildCustomChoices(vals);
                return new LineData(LineType.CUSTOM_COMBO, label.getText(), value.getText(), unit.getText(), choices);
            }
            LineType type = LineType.valueOf(comboName);
            return new LineData(type, label.getText(), value.getText(), unit.getText(), comboChoicesForName(comboName));
        }

        private static String[] buildCustomChoices(String vals) {
            String[] parts = vals == null ? new String[0] : vals.split(",");
            List<String> out = new ArrayList<String>();
            out.add("");
            for (String part : parts) {
                String v = part.trim().toUpperCase();
                if (!v.isEmpty()) out.add(v);
            }
            return out.toArray(new String[0]);
        }
        private static String nullToEmpty(String s) { return s == null ? "" : s; }
    }


    static class RecipeSelectionDialog extends JDialog {
        private final JTextField txtFilter = new JTextField();
        private final javax.swing.table.DefaultTableModel tableModel =
                new javax.swing.table.DefaultTableModel(new Object[]{"N°", "Recette"}, 0) {
                    @Override
                    public boolean isCellEditable(int row, int column) {
                        return false;
                    }
                };
        private final JTable recipeTable = new JTable(tableModel);
        private final List<RecipeRow> allRecipes;
        private final List<RecipeRow> visibleRecipes = new ArrayList<RecipeRow>();
        private boolean saved = false;
        private boolean associationCleared = false;

        RecipeSelectionDialog(JFrame owner, String formulaName, List<RecipeRow> recipes, String currentRecipe, Integer currentRecipeId) {
            super(owner, "Associer une recette à " + formulaName, true);
            this.allRecipes = recipes == null ? new ArrayList<RecipeRow>() : new ArrayList<RecipeRow>(recipes);
            setSize(760, 540);
            setLocationRelativeTo(owner);
            setLayout(new BorderLayout(8, 8));

            JPanel top = new JPanel(new BorderLayout(6, 6));
            top.setBorder(new EmptyBorder(10, 10, 0, 10));
            top.add(new JLabel("Rechercher dans dbo.Recipes (N° ou Descrizione) :"), BorderLayout.NORTH);
            txtFilter.setFont(new Font("SansSerif", Font.PLAIN, 18));
            top.add(txtFilter, BorderLayout.CENTER);
            add(top, BorderLayout.NORTH);

            recipeTable.setFont(new Font("SansSerif", Font.PLAIN, 18));
            recipeTable.setRowHeight(28);
            recipeTable.getTableHeader().setFont(new Font("SansSerif", Font.BOLD, 16));
            recipeTable.getTableHeader().setReorderingAllowed(false);
            recipeTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            recipeTable.getColumnModel().getColumn(0).setPreferredWidth(80);
            recipeTable.getColumnModel().getColumn(0).setMaxWidth(110);
            recipeTable.getColumnModel().getColumn(1).setPreferredWidth(600);
            add(new JScrollPane(recipeTable), BorderLayout.CENTER);

            JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
            JButton clear = new JButton("Supprimer l’association");
            JButton ok = new JButton("Associer");
            JButton cancel = new JButton("Annuler");
            clear.addActionListener(e -> {
                recipeTable.clearSelection();
                associationCleared = true;
                saved = true;
                setVisible(false);
            });
            ok.addActionListener(e -> {
                if (recipeTable.getSelectedRow() < 0) {
                    JOptionPane.showMessageDialog(this, "Sélectionnez une recette ou utilisez 'Supprimer l’association'.");
                    return;
                }
                saved = true;
                setVisible(false);
            });
            cancel.addActionListener(e -> setVisible(false));
            buttons.add(clear);
            buttons.add(ok);
            buttons.add(cancel);
            add(buttons, BorderLayout.SOUTH);

            txtFilter.getDocument().addDocumentListener(new DocumentListener() {
                public void insertUpdate(DocumentEvent e) { refreshList(); }
                public void removeUpdate(DocumentEvent e) { refreshList(); }
                public void changedUpdate(DocumentEvent e) { refreshList(); }
            });
            recipeTable.addMouseListener(new MouseAdapter() {
                public void mouseClicked(MouseEvent e) {
                    if (e.getClickCount() == 2 && recipeTable.getSelectedRow() >= 0) {
                        saved = true;
                        setVisible(false);
                    }
                }
            });

            refreshList();
            selectRecipe(currentRecipe, currentRecipeId);
        }

        private void refreshList() {
            String filter = txtFilter.getText() == null ? "" : txtFilter.getText().trim().toUpperCase();
            RecipeRow selected = getSelectedRow();
            tableModel.setRowCount(0);
            visibleRecipes.clear();
            for (RecipeRow recipe : allRecipes) {
                if (recipe == null) continue;
                boolean visible = filter.isEmpty()
                        || recipe.descrizione.toUpperCase().contains(filter)
                        || String.valueOf(recipe.id).contains(filter);
                if (visible) {
                    visibleRecipes.add(recipe);
                    tableModel.addRow(new Object[]{Integer.valueOf(recipe.id), recipe.descrizione});
                }
            }
            if (selected != null) selectRecipe(selected.descrizione, Integer.valueOf(selected.id));
            if (tableModel.getRowCount() > 0 && recipeTable.getSelectedRow() < 0) {
                recipeTable.setRowSelectionInterval(0, 0);
            }
        }

        private void selectRecipe(String descrizione, Integer id) {
            String d = descrizione == null ? "" : descrizione.trim();
            int byDescription = -1;
            for (int i = 0; i < visibleRecipes.size(); i++) {
                RecipeRow row = visibleRecipes.get(i);
                if (id != null && row.id == id.intValue()) {
                    selectRow(i);
                    return;
                }
                if (byDescription < 0 && !d.isEmpty() && row.descrizione.equalsIgnoreCase(d)) {
                    byDescription = i;
                }
            }
            if (byDescription >= 0) selectRow(byDescription);
        }

        private void selectRow(int index) {
            recipeTable.setRowSelectionInterval(index, index);
            recipeTable.scrollRectToVisible(recipeTable.getCellRect(index, 0, true));
        }

        private RecipeRow getSelectedRow() {
            int row = recipeTable.getSelectedRow();
            if (row < 0 || row >= visibleRecipes.size()) return null;
            return visibleRecipes.get(row);
        }

        boolean isSaved() { return saved; }

        String getSelectedRecipe() {
            if (associationCleared) return null;
            RecipeRow row = getSelectedRow();
            return row == null ? null : row.descrizione;
        }

        Integer getSelectedRecipeId() {
            if (associationCleared) return null;
            RecipeRow row = getSelectedRow();
            return row == null ? null : Integer.valueOf(row.id);
        }
        String getSelectedRecipeUid() {
            if (associationCleared) return null;
            RecipeRow row = getSelectedRow();
            return row == null ? null : row.uid;
        }
    }

    private boolean validateLotNumberBeforePrint() {
        boolean leftOk = ticketLeft.hasLotNumber();
        boolean rightOk = ticketRight.hasLotNumber();
        if (leftOk && rightOk) return true;

        String message;
        if (!leftOk && !rightOk) {
            message = "Le numéro de lot est obligatoire pour les deux étiquettes avant de pouvoir imprimer le ticket.";
        } else if (!leftOk) {
            message = "Le numéro de lot est obligatoire pour l'étiquette gauche avant de pouvoir imprimer le ticket.";
        } else {
            message = "Le numéro de lot est obligatoire pour l'étiquette droite avant de pouvoir imprimer le ticket.";
        }

        JOptionPane.showMessageDialog(this,
                message,
                "Lot obligatoire",
                JOptionPane.WARNING_MESSAGE);
        return false;
    }

    private boolean validateRecipeAssociationBeforePrint() {
        updateAssociatedRecipeLabel();

        if (chkSyncLabels.isSelected()) {
            if (hasRecipe(getAssociatedRecipeForCurrentFormule())) return true;
        } else {
            boolean leftOk = hasRecipe(getAssociatedRecipeForLeftTicket());
            boolean rightOk = hasRecipe(getAssociatedRecipeForRightTicket());
            if (leftOk && rightOk) return true;

            String message;
            if (!leftOk && !rightOk) {
                message = "L'association d'une recette est obligatoire pour les deux étiquettes avant de pouvoir imprimer le ticket.";
            } else if (!leftOk) {
                message = "L'association d'une recette est obligatoire pour l'étiquette gauche avant de pouvoir imprimer le ticket.";
            } else {
                message = "L'association d'une recette est obligatoire pour l'étiquette droite avant de pouvoir imprimer le ticket.";
            }
            JOptionPane.showMessageDialog(this,
                    message,
                    "Association recette obligatoire",
                    JOptionPane.WARNING_MESSAGE);
            return false;
        }

        JOptionPane.showMessageDialog(this,
                "L'association d'une recette est obligatoire avant de pouvoir imprimer le ticket.",
                "Association recette obligatoire",
                JOptionPane.WARNING_MESSAGE);
        return false;
    }

    private void printTicket() {
        if (!validateLotNumberBeforePrint()) return;
        if (!validateRecipeAssociationBeforePrint()) return;
        if (!validateRecipesUpToDateBeforePrint()) return;

        try {
            // Stampa dinamica Java2D: le righe vengono spaziate in base al numero reale
            // di righe della formula, evitando sovrapposizioni con TEMPERATURE e barcode.
            printTicketJava2D();
        } catch (Exception ex) {
            ex.printStackTrace();
            JOptionPane.showMessageDialog(this,
                    "Erreur d’impression des étiquettes : " + fullError(ex),
                    "Impression",
                    JOptionPane.ERROR_MESSAGE);
        }
    }

    /**
     * Avant chaque impression, compare les recettes associées avec dbo.Recipes.
     * Si une recette associée a été renommée ou supprimée dans la base,
     * demande de refaire l'association (sinon l'impression est annulée) :
     * l'étiquette et son QR doivent toujours porter le nom actuel de la recette.
     */
    // V21.02: mai usare un vecchio numero ID per indovinare l'identita della ricetta.
    // Le associazioni legacy vanno riconfermate una volta sola.
    private boolean validateRecipesUpToDateBeforePrint() {
        List<String> targets = new ArrayList<>();
        if (chkSyncLabels.isSelected()) targets.add("SYNC");
        else { targets.add("LEFT"); targets.add("RIGHT"); }
        List<RecipeRow> dbRecipes;
        try { dbRecipes = loadRecipesFromDb(); }
        catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Vérification SQL impossible : " + fullError(ex)
                    + "\nImpression bloquée.", "Sécurité recette", JOptionPane.ERROR_MESSAGE);
            return false;
        }
        String key = getSelectedFormuleKey();
        boolean changed = false;
        for (String target : targets) {
            String previousName = getCurrentRecipeForTarget(key, target);
            String uid = getRecipeUidForTarget(key, target);
            RecipeRow match = null;
            if (uid != null && !uid.isBlank()) {
                for (RecipeRow row : dbRecipes) if (uid.equalsIgnoreCase(row.uid)) { match = row; break; }
                if (match == null) {
                    JOptionPane.showMessageDialog(this, "RecipeUID introuvable ou recette supprimée.\n"
                            + "Association à refaire; impression bloquée.", "Sécurité recette", JOptionPane.ERROR_MESSAGE);
                    return false;
                }
                // Il nome e il numero visibili vengono aggiornati, l'identita resta UID.
                if (!match.descrizione.equals(previousName)
                        || !Integer.valueOf(match.id).equals(getCurrentRecipeIdForTarget(key, target))) {
                    setRecipeForTarget(key, target, match.descrizione, match.id, match.uid);
                    changed = true;
                }
                continue;
            }
            JOptionPane.showMessageDialog(this,
                    "Association ancienne sans identifiant permanent pour " + target
                    + ".\nSélectionnez à nouveau la recette correcte avant d'imprimer.",
                    "Association RecipeUID obligatoire", JOptionPane.WARNING_MESSAGE);
            RecipeSelectionDialog dialog = new RecipeSelectionDialog(this,
                    buildDialogFormulaName(key, target), dbRecipes, previousName, null);
            dialog.setVisible(true);
            if (!dialog.isSaved() || !hasRecipe(dialog.getSelectedRecipe())) {
                saveIfAssociationsChanged(changed);
                return false;
            }
            setRecipeForTarget(key, target, dialog.getSelectedRecipe(),
                    dialog.getSelectedRecipeId(), dialog.getSelectedRecipeUid());
            changed = true;
        }
        saveIfAssociationsChanged(changed);
        return true;
    }

    private void saveIfAssociationsChanged(boolean associationsChanged) {
        if (!associationsChanged) return;
        saveRecipeAssociations();
        updateAssociatedRecipeLabel();
    }

    private void printTicketJava2D() throws PrinterException {
        if (!validateLotNumberBeforePrint()) return;
        if (!validateRecipeAssociationBeforePrint()) return;

        PrinterJob job = PrinterJob.getPrinterJob();
        job.setJobName("Formule Ticket");
        job.setPrintable(new TicketPrintable(ticketLeft, ticketRight), createA4(job));
        if (job.printDialog()) job.print();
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

    private String resolveTicketJasperPath() {
        String[] candidates = new String[] {
                "C:\\_Tools\\Banbury\\ticket_formula.jasper",
                "C:\\_tools\\Banbury\\ticket_formula.jasper",
                "C:\\_Tools\\banbury\\ticket_formula.jasper",
                "C:\\_tools\\banbury\\ticket_formula.jasper",
                "C:\\_Tools\\Banbury\\reports\\ticket_formula.jasper",
                "C:\\_tools\\Banbury\\reports\\ticket_formula.jasper"
        };
        for (String path : candidates) {
            java.io.File f = new java.io.File(path);
            if (f.exists() && f.isFile()) {
                return f.getAbsolutePath();
            }
        }
        throw new RuntimeException("ticket_formula.jasper introuvable. "
                + "Compilez le rapport dans Jaspersoft Studio (clic droit -> Compile Report) "
                + "et copiez ticket_formula.jasper dans C:\\_Tools\\Banbury\\. "
                + "Chemins recherchés : " + Arrays.toString(candidates));
    }

    private Map<String, Object> buildJasperParameters() {
        Map<String, Object> params = new HashMap<String, Object>();
        appendTicketParams(params, "L", ticketLeft);
        appendTicketParams(params, "R", ticketRight);

        // Il report Jasper usa queste due immagini per mantenere il ticket
        // uguale alla stampa Java2D originale, ma con impaginazione Jasper.
        params.put("L_ticketImage", createTicketReportImage(ticketLeft, 520, 1200));
        params.put("R_ticketImage", createTicketReportImage(ticketRight, 520, 1200));
        return params;
    }

    private void appendTicketParams(Map<String, Object> params, String prefix, TicketEditorPanel ticket) {
        params.put(prefix + "_formule", ticket.getFormuleHeaderText());
        params.put(prefix + "_temperature", ticket.getTemperatureText());
        params.put(prefix + "_lot", ticket.getLotText());
        params.put(prefix + "_suffixe", ticket.getSuffixeText());
        params.put(prefix + "_serieMel", ticket.getSerieMelText());
        params.put(prefix + "_couche", ticket.getCoucheText());
        params.put(prefix + "_passage", ticket.getPassageText());
        params.put(prefix + "_couleur", ticket.getClaireFonceText());
        params.put(prefix + "_seq", ticket.getSeqText());
        String barcodeValue = ticket.buildBarcodeData();
        if (barcodeValue == null || barcodeValue.trim().isEmpty()) {
            barcodeValue = "0000000000";
        }

        // Il report Jasper riceve sia il payload testuale sia l'immagine QR.
        // Il QR e' piu' adatto del Code128 per payload lunghi con molti campi.
        params.put(prefix + "_barcode", barcodeValue);
        params.put(prefix + "_qrImage", createQRCode(barcodeValue, 420));
        for (int i = 0; i < 14; i++) {
            String value = i < ticket.getRowEditors().size() ? ticket.getRowEditors().get(i).getBarcodeText() : "";
            params.put(prefix + "_line" + (i + 1), value);
        }
    }


    private BufferedImage createTicketReportImage(TicketEditorPanel ticket, int width, int height) {
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g2 = img.createGraphics();
        try {
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(Color.WHITE);
            g2.fillRect(0, 0, width, height);

            TicketPrintable helper = new TicketPrintable(ticket, ticket);
            helper.drawTicketLabel(g2, 0, 0, width, height, ticket);
        } finally {
            g2.dispose();
        }
        return rotateClockwise(img);
    }

    private static BufferedImage rotateClockwise(BufferedImage src) {
        int w = src.getWidth();
        int h = src.getHeight();
        BufferedImage dst = new BufferedImage(h, w, BufferedImage.TYPE_INT_RGB);
        Graphics2D g2 = dst.createGraphics();
        try {
            g2.setColor(Color.WHITE);
            g2.fillRect(0, 0, h, w);
            g2.translate(h, 0);
            g2.rotate(Math.PI / 2.0);
            g2.drawImage(src, 0, 0, null);
        } finally {
            g2.dispose();
        }
        return dst;
    }

    private PageFormat createA4(PrinterJob job) {
        PageFormat pf = job.defaultPage();
        pf.setOrientation(PageFormat.LANDSCAPE);
        Paper paper = new Paper();
        double portraitW = 210 * 72.0 / 25.4;
        double portraitH = 297 * 72.0 / 25.4;
        paper.setSize(portraitW, portraitH);
        paper.setImageableArea(0, 0, portraitW, portraitH);
        pf.setPaper(paper);
        return pf;
    }

    private static String[] buildHuileChoices() {
        java.util.List<String> out = new java.util.ArrayList<String>();
        out.add("");
        for (int i = 1; i <= 109; i++) out.add(String.format(java.util.Locale.US, "%.1f", i / 10.0));
        for (int i = 11; i <= 30; i++) out.add(String.valueOf(i));
        return out.toArray(new String[0]);
    }

    private static String[] buildSilanoChoices() {
        java.util.List<String> out = new java.util.ArrayList<String>();
        out.add("");
        for (int i = 1; i <= 109; i++) out.add(String.format(java.util.Locale.US, "%.1f", i / 10.0));
        for (int i = 11; i <= 30; i++) out.add(String.valueOf(i));
        return out.toArray(new String[0]);
    }

    private static String[] buildTitaneChoices() {
        java.util.List<String> out = new java.util.ArrayList<String>();
        out.add("");
        for (int i = 5; i <= 100; i += 5) out.add(String.valueOf(i));
        for (int i = 1; i <= 100; i++) out.add(String.valueOf(i));
        return out.toArray(new String[0]);
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new TicketFormula().setVisible(true));
    }

    enum LineType { TITLE, FIXED_VALUE, TEXT_VALUE, SILANO, HUILE, COULEUR, TITANE, GRANULES, CUSTOM_COMBO }

    static class RecipeRow {
        final int id;
        final String descrizione;
        final String uid;

        RecipeRow(int id, String descrizione, String uid) {
            this.id = id;
            this.uid = uid;
            this.descrizione = descrizione == null ? "" : descrizione.trim();
        }
    }

    static class FormuleData {
        String temperature = "";
        List<LineData> lines = new ArrayList<LineData>();
        FormuleData label2; // contenu différent pour l'étiquette 2 (ex. S.T.HEAVY GRIS PHASE B), sinon null
        FormuleData copy() {
            FormuleData d = new FormuleData();
            d.temperature = temperature;
            if (label2 != null) d.label2 = label2.copy();
            for (LineData l : lines) d.lines.add(l.copy());
            return d;
        }
    }

    static class LineData {
        LineType type;
        String label;
        String value;
        String unit;
        String[] choices;
        LineData(LineType type, String label, String value, String unit) {
            this(type, label, value, unit, null);
        }
        LineData(LineType type, String label, String value, String unit, String[] choices) {
            this.type = type;
            this.label = label;
            this.value = value;
            this.unit = unit;
            this.choices = choices == null ? null : Arrays.copyOf(choices, choices.length);
        }
        LineData copy() { return new LineData(type, label, value, unit, choices); }
    }

    class TicketEditorPanel extends JPanel {
        private final String title;
        private final int labelNumber;
        private final JPanel rowsPanel = new JPanel();
        private final BarcodePanel barcodePanel = new BarcodePanel();

        private final JTextField txtLotYear = new JTextField();
        private final JTextField txtLotCode = new JTextField();
        private final JTextField txtSuffixe = new JTextField();
        private final JComboBox<String> cmbNumeroMelange = new JComboBox<>(
                new String[]{"", "SERIE A", "A", "A1", "A2", "A3", "A4", "SERIE B", "SERIE C", "SERIE D", "SERIE E", "SERIE F", "SERIE G", "SERIE H", "SERIE I", "SERIE J", "SERIE K", "SERIE L", "L", "L1", "L2", "L3", "L4", "SERIE M", "SERIE R"});
        private final JComboBox<String> cmbClaireFonce = new JComboBox<>(new String[]{"", "CLAIR", "FONCÉ", "MEDIUM"});
        private final JComboBox<String> cmbCouche = new JComboBox<>(new String[]{"", "SUP", "INF"});
        // V21.01: champ libre (majuscules) affiche a droite du combo COUCHE reduit,
        // imprime tel quel sur l'etiquette (voir drawTicketLabel).
        private final JTextField txtCoucheNote = new JTextField();
        private final JComboBox<String> cmbPassage = new JComboBox<>(new String[]{"1ere", "2ème", "3ème", "4ème", "PhDi"});
        private final JTextField txtNombreMelangeSeq = new JTextField();
        private final List<RowEditor> rowEditors = new ArrayList<RowEditor>();
        private JLabel lblFormuleHeader;
        private EditableLabel lblTemperatureValue = new EditableLabel("150");
        private boolean applyingDefaults = false;
        private boolean applyingSyncValues = false;
        private Runnable changeCallback;

        TicketEditorPanel(String title, int labelNumber) {
            this.title = title;
            this.labelNumber = labelNumber;
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setBackground(Color.WHITE);
            setBorder(new CompoundBorder(new LineBorder(Color.BLACK, 1), new EmptyBorder(12, 55, 28, 55)));
            setPreferredSize(new Dimension(680, 860));
            buildUi();
            initLotFields();
            installListeners();
        }

        private void buildUi() {
            add(rule());
            add(formulaHeaderLine());
            add(rule());
            add(Box.createVerticalStrut(34));

            rowsPanel.setLayout(new BoxLayout(rowsPanel, BoxLayout.Y_AXIS));
            rowsPanel.setBackground(Color.WHITE);
            rowsPanel.setAlignmentX(Component.CENTER_ALIGNMENT);
            add(rowsPanel);

            add(Box.createVerticalStrut(12));
            add(temperatureLine());
            add(Box.createVerticalStrut(22));

            add(bottomInfoQrPanel());
        }

        private JComponent rule() {
            JPanel p = new JPanel();
            p.setBackground(Color.BLACK);
            p.setMaximumSize(new Dimension(540, 2));
            p.setPreferredSize(new Dimension(540, 2));
            p.setAlignmentX(Component.CENTER_ALIGNMENT);
            return p;
        }

        private JComponent formulaHeaderLine() {
            JPanel p = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
            p.setBackground(Color.WHITE);
            p.setMaximumSize(new Dimension(620, 48));
            lblFormuleHeader = new JLabel(getPanelFormuleHeaderText());
            lblFormuleHeader.setFont(new Font("SansSerif", Font.BOLD, 24));
            lblFormuleHeader.setHorizontalAlignment(SwingConstants.CENTER);
            lblFormuleHeader.setPreferredSize(new Dimension(540, 34));
            p.add(lblFormuleHeader);
            return p;
        }

        private JComponent temperatureLine() {
            JPanel p = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 0));
            p.setBackground(Color.WHITE);
            p.setMaximumSize(new Dimension(620, 34));
            JLabel label = new JLabel("TEMPERATURE :");
            setLineFont(label);
            lblTemperatureValue.setFont(new Font("SansSerif", Font.BOLD, 20));
            lblTemperatureValue.setPreferredSize(new Dimension(70, 28));
            lblTemperatureValue.setHorizontalAlignment(SwingConstants.CENTER);
            lblTemperatureValue.setOnChange(this::fieldChanged);
            JLabel deg = new JLabel("°");
            setLineFont(deg);
            p.add(label);
            p.add(lblTemperatureValue);
            p.add(deg);
            return p;
        }

        private void setupField(JTextField field, int width, int maxChars) {
            field.setFont(new Font("SansSerif", Font.BOLD, 15));
            field.setHorizontalAlignment(JTextField.CENTER);
            field.setPreferredSize(new Dimension(width, 28));
            field.setMargin(new Insets(0, 0, 0, 0));
            if (maxChars > 0) field.setDocument(new LimitedUppercaseDocument(maxChars));
        }

        private void setupCombo(JComboBox<String> combo, int width) {
            combo.setFont(new Font("SansSerif", Font.BOLD, 15));
            combo.setPreferredSize(new Dimension(width, 28));
            combo.setBackground(Color.WHITE);
            combo.addActionListener(e -> fieldChanged());
        }


        private JComponent bottomInfoQrPanel() {
            JPanel p = new JPanel(null);
            p.setBackground(Color.WHITE);
            Dimension panelSize = new Dimension(620, 260);
            p.setPreferredSize(panelSize);
            p.setMaximumSize(panelSize);
            p.setMinimumSize(panelSize);
            p.setAlignmentX(Component.CENTER_ALIGNMENT);

            // Layout v19.05: riga N LOT/N Mel piu alta, suffixe spostato a sinistra,
            // QR invariato a destra per evitare sovrapposizioni in stampa.
            JLabel lotLabel = new JLabel("N LOT :");
            lotLabel.setFont(new Font("SansSerif", Font.BOLD, 22));
            lotLabel.setBounds(8, 20, 94, 32);

            setupField(txtLotYear, 50, 2);
            txtLotYear.setFont(new Font("SansSerif", Font.BOLD, 18));
            txtLotYear.setEditable(false);
            txtLotYear.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            txtLotYear.setToolTipText("Double clic pour modifier l'année");
            txtLotYear.setBounds(104, 18, 50, 32);
            txtLotYear.addMouseListener(new MouseAdapter() {
                public void mouseClicked(MouseEvent e) {
                    if (e.getClickCount() == 2) editLotYear();
                }
            });

            JLabel slash = new JLabel("/");
            slash.setFont(new Font("SansSerif", Font.BOLD, 22));
            slash.setHorizontalAlignment(SwingConstants.CENTER);
            slash.setBounds(160, 18, 18, 32);

            setupField(txtLotCode, 82, 8);
            txtLotCode.setFont(new Font("SansSerif", Font.BOLD, 18));
            txtLotCode.setBounds(184, 18, 82, 32);

            JLabel seqLabel = new JLabel("N Mel ou SEQ :");
            seqLabel.setFont(new Font("SansSerif", Font.BOLD, 18));
            seqLabel.setBounds(296, 20, 132, 30);
            setupField(txtNombreMelangeSeq, 56, 3);
            txtNombreMelangeSeq.setFont(new Font("SansSerif", Font.BOLD, 17));
            txtNombreMelangeSeq.setBounds(430, 18, 56, 32);

            JLabel serieLabel = new JLabel("N. Serie:");
            serieLabel.setFont(new Font("SansSerif", Font.BOLD, 13));
            serieLabel.setBounds(8, 83, 70, 28);
            cmbNumeroMelange.setFont(new Font("SansSerif", Font.BOLD, 13));
            cmbNumeroMelange.setBackground(Color.WHITE);
            cmbNumeroMelange.setBounds(82, 80, 82, 32);

            JLabel suffixeLabel = new JLabel("SUFFIXE :");
            suffixeLabel.setFont(new Font("SansSerif", Font.BOLD, 13));
            suffixeLabel.setBounds(172, 83, 74, 28);
            setupField(txtSuffixe, 24, 1);
            txtSuffixe.setFont(new Font("SansSerif", Font.BOLD, 14));
            txtSuffixe.setBounds(248, 80, 26, 32);

            JLabel coucheLabel = new JLabel("COUCHE :");
            coucheLabel.setFont(new Font("SansSerif", Font.BOLD, 13));
            coucheLabel.setBounds(8, 122, 72, 28);
            setupCombo(cmbCouche, 60);
            cmbCouche.setFont(new Font("SansSerif", Font.BOLD, 13));
            cmbCouche.setBounds(82, 119, 60, 32);

            // V21.01: champ libre en majuscules a droite du combo COUCHE (reduit),
            // imprime sur l'etiquette juste apres la valeur COUCHE.
            setupField(txtCoucheNote, 210, 22);
            txtCoucheNote.setFont(new Font("SansSerif", Font.BOLD, 13));
            txtCoucheNote.setHorizontalAlignment(JTextField.LEFT);
            txtCoucheNote.setBounds(150, 119, 210, 32);

            JLabel couleurLabel = new JLabel("COULEUR:");
            couleurLabel.setFont(new Font("SansSerif", Font.BOLD, 13));
            couleurLabel.setBounds(8, 163, 72, 28);
            setupCombo(cmbClaireFonce, 92);
            cmbClaireFonce.setFont(new Font("SansSerif", Font.BOLD, 13));
            cmbClaireFonce.setBounds(82, 160, 92, 32);

            JLabel passageLabel = new JLabel("PASSAGE :");
            passageLabel.setFont(new Font("SansSerif", Font.BOLD, 13));
            passageLabel.setBounds(90, 205, 82, 28);
            setupCombo(cmbPassage, 80);
            cmbPassage.setFont(new Font("SansSerif", Font.BOLD, 13));
            cmbPassage.setBounds(174, 202, 80, 32);

            // QR invariato: stessa dimensione e stessa posizione della v19.03.
            barcodePanel.setBounds(392, 38, 170, 190);

            p.add(lotLabel);
            p.add(txtLotYear);
            p.add(slash);
            p.add(txtLotCode);
            p.add(seqLabel);
            p.add(txtNombreMelangeSeq);
            p.add(serieLabel);
            p.add(cmbNumeroMelange);
            p.add(suffixeLabel);
            p.add(txtSuffixe);
            p.add(coucheLabel);
            p.add(cmbCouche);
            p.add(txtCoucheNote);
            p.add(couleurLabel);
            p.add(cmbClaireFonce);
            p.add(passageLabel);
            p.add(cmbPassage);
            p.add(barcodePanel);
            return p;
        }

        private JComponent lotSuffixSerieLine() {
            // Layout fisso: con FlowLayout il combo SERIE MEL. poteva uscire dalla riga
            // e rimanere invisibile nello spazio a destra. Le coordinate lo mantengono
            // esattamente dopo la label "SERIE MEL. :".
            JPanel p = new JPanel(null);
            p.setBackground(Color.WHITE);
            Dimension lineSize = new Dimension(620, 34);
            p.setPreferredSize(lineSize);
            p.setMaximumSize(lineSize);
            p.setMinimumSize(lineSize);
            p.setAlignmentX(Component.CENTER_ALIGNMENT);

            JLabel lotLabel = new JLabel("N LOT :");
            lotLabel.setFont(new Font("SansSerif", Font.BOLD, 20));
            lotLabel.setBounds(0, 0, 82, 28);

            setupField(txtLotYear, 58, 2);
            txtLotYear.setFont(new Font("SansSerif", Font.BOLD, 20));
            txtLotYear.setEditable(false);
            txtLotYear.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            txtLotYear.setToolTipText("Double clic pour modifier l'année");
            txtLotYear.setBounds(88, 0, 58, 28);
            txtLotYear.addMouseListener(new MouseAdapter() {
                public void mouseClicked(MouseEvent e) {
                    if (e.getClickCount() == 2) editLotYear();
                }
            });

            JLabel slash = new JLabel("/");
            slash.setFont(new Font("SansSerif", Font.BOLD, 22));
            slash.setHorizontalAlignment(SwingConstants.CENTER);
            slash.setBounds(150, 0, 18, 28);

            setupField(txtLotCode, 96, 8);
            txtLotCode.setFont(new Font("SansSerif", Font.BOLD, 20));
            txtLotCode.setBounds(172, 0, 96, 28);

            JLabel suffixeLabel = new JLabel("SUFFIXE :");
            suffixeLabel.setFont(new Font("SansSerif", Font.BOLD, 15));
            suffixeLabel.setBounds(292, 0, 78, 28);

            setupField(txtSuffixe, 28, 1);
            txtSuffixe.setBounds(374, 0, 28, 28);

            JLabel serieLabel = new JLabel("N. Serie :");
            serieLabel.setFont(new Font("SansSerif", Font.BOLD, 15));
            serieLabel.setBounds(410, 0, 96, 28);

            cmbNumeroMelange.setFont(new Font("SansSerif", Font.BOLD, 15));
            cmbNumeroMelange.setBackground(Color.WHITE);
            cmbNumeroMelange.setBounds(470, 0, 95, 28);

            p.add(lotLabel);
            p.add(txtLotYear);
            p.add(slash);
            p.add(txtLotCode);
            p.add(suffixeLabel);
            p.add(txtSuffixe);
            p.add(serieLabel);
            p.add(cmbNumeroMelange);
            return p;
        }

        private JComponent couchePassageLine() {
            JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
            p.setBackground(Color.WHITE);
            p.setMaximumSize(new Dimension(620, 34));
            p.setAlignmentX(Component.CENTER_ALIGNMENT);
            JLabel coucheLabel = new JLabel("COUCHE :");
            coucheLabel.setFont(new Font("SansSerif", Font.BOLD, 15));
            setupCombo(cmbCouche, 150);
            JLabel passageLabel = new JLabel("PASSAGE :");
            passageLabel.setFont(new Font("SansSerif", Font.BOLD, 15));
            setupCombo(cmbPassage, 90);
            p.add(coucheLabel); p.add(cmbCouche); p.add(Box.createHorizontalStrut(16));
            p.add(passageLabel); p.add(cmbPassage);
            return p;
        }

        private JComponent claireFonceSeqLine() {
            JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
            p.setBackground(Color.WHITE);
            p.setMaximumSize(new Dimension(620, 34));
            p.setAlignmentX(Component.CENTER_ALIGNMENT);
            JLabel couleurLabel = new JLabel("COULEUR:");
            couleurLabel.setFont(new Font("SansSerif", Font.BOLD, 15));
            setupCombo(cmbClaireFonce, 100);
            JLabel seqLabel = new JLabel("N Mel ou SEQ :");
            seqLabel.setFont(new Font("SansSerif", Font.BOLD, 20));
            setupField(txtNombreMelangeSeq, 70, 3);
            txtNombreMelangeSeq.setFont(new Font("SansSerif", Font.BOLD, 20));
            p.add(couleurLabel); p.add(cmbClaireFonce); p.add(Box.createHorizontalStrut(16));
            p.add(seqLabel); p.add(txtNombreMelangeSeq);
            return p;
        }

        private void initLotFields() {
            txtLotYear.setText(new SimpleDateFormat("yy").format(new Date()));
        }

        private void editLotYear() {
            String v = JOptionPane.showInputDialog(this, "Modifier l’année du lot", txtLotYear.getText());
            if (v != null) {
                String clean = v.trim().toUpperCase();
                if (clean.length() > 2) clean = clean.substring(clean.length() - 2);
                txtLotYear.setText(clean);
                fieldChanged();
            }
        }

        private void installListeners() {
            addDocListener(txtLotYear);
            addDocListener(txtLotCode);
            addDocListener(txtSuffixe);
            cmbNumeroMelange.addActionListener(e -> fieldChanged());
            cmbCouche.addActionListener(e -> fieldChanged());
            cmbPassage.addActionListener(e -> fieldChanged());
            cmbClaireFonce.addActionListener(e -> fieldChanged());
            addDocListener(txtNombreMelangeSeq);
            addDocListener(txtCoucheNote);
        }

        private void addDocListener(JTextField f) {
            f.getDocument().addDocumentListener(new DocumentListener() {
                public void insertUpdate(DocumentEvent e) { fieldChanged(); }
                public void removeUpdate(DocumentEvent e) { fieldChanged(); }
                public void changedUpdate(DocumentEvent e) { fieldChanged(); }
            });
        }

        void setChangeCallback(Runnable changeCallback) {
            this.changeCallback = changeCallback;
        }

        private void fieldChanged() {
            refreshBarcode();
            if (!applyingDefaults && !applyingSyncValues && changeCallback != null) changeCallback.run();
        }

        private void setLineFont(JComponent c) {
            c.setFont(new Font("SansSerif", Font.BOLD, 19));
        }

        void applyFormuleDefaults() {
            applyingDefaults = true;
            try {
                FormuleData data = getFormuleData(getSelectedFormule(), labelNumber);
                rowsPanel.removeAll();
                rowEditors.clear();
                for (LineData line : data.lines) {
                    RowEditor editor = new RowEditor(line);
                    rowEditors.add(editor);
                    rowsPanel.add(editor);
                }
                lblTemperatureValue.setText(data.temperature);
                rowsPanel.revalidate();
                rowsPanel.repaint();
            } finally {
                applyingDefaults = false;
            }
            refreshBarcode();
        }

        FormuleData captureFormuleDefinition() {
            FormuleData d = new FormuleData();
            d.temperature = lblTemperatureValue.getText();
            for (RowEditor editor : rowEditors) d.lines.add(editor.toLineData());
            return d;
        }

        void refreshBarcode() {
            if (lblFormuleHeader != null) lblFormuleHeader.setText(getPanelFormuleHeaderText());
            barcodePanel.setValue(buildBarcodeData());
            revalidate();
            repaint();
        }

        String buildBarcodeData() {
            // Format QR v20.00 con separatori fissi ";".
            // Ordine campi letto da PLC3_Recette:
            // recette;lot;suffixe;serie;nbrMelange;couleur;champVide2;passage;couche;
            // Esempio: ROMANSOLID;26/0410;1;7;1;FONCE;;1ER;INF;
            String recette = cleanBanbBarcodePart(getAssociatedRecipeForTicket(this));
            String lot = buildBanbLabelLotText();
            String suffixe = cleanBanbBarcodePart(txtSuffixe.getText());
            String melange = cleanBanbBarcodePart(normalizeSerieMelForBarcode(val(cmbNumeroMelange)));
            String nbrMelange = cleanBanbBarcodePart(txtNombreMelangeSeq.getText());
            String couleur = cleanBanbBarcodePart(getClaireFonceText());
            String passage = cleanBanbBarcodePart(normalizeBanbLabelPassage(val(cmbPassage)));
            String couche = cleanBanbBarcodePart(val(cmbCouche));

            String uid = getRecipeUidForTicket(this);
            String payload = recette + ";" + lot + ";" + suffixe + ";" + melange + ";" + nbrMelange + ";" + couleur + ";;" + passage + ";" + couche + ";";
            // QR robusto: Base32 usa solo A-Z e 2-7, niente simboli FR/AZERTY.
            // RecipeUID presente obbligatoriamente per evitare lookup per descrizione.
            if (uid == null || uid.isBlank()) {
                // Never produce a valid-looking QR without a stable database identity.
                return "RECIPEUID_MANQUANT_REASSOCIER_RECETTE";
            }
            uid = java.util.UUID.fromString(uid.trim()).toString();
            return "MQR2" + toBase32((payload + "RECIPEUID=" + uid + ";").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }

        private String buildBanbLabelLotText() {
            String y = txtLotYear.getText() == null ? "" : txtLotYear.getText().trim().toUpperCase();
            String c = txtLotCode.getText() == null ? "" : txtLotCode.getText().trim().toUpperCase();
            if (y.isEmpty()) return cleanBanbBarcodePart(c);
            if (c.isEmpty()) return cleanBanbBarcodePart(y + "/");
            return cleanBanbBarcodePart(y + "/" + c);
        }

        private String normalizeBanbLabelPassage(String passage) {
            String p = passage == null ? "" : passage.trim();
            if (p.equalsIgnoreCase("1ere") || p.equalsIgnoreCase("1ère")) return "1ER";
            return p;
        }

        private String normalizeSerieMelForBarcode(String value) {
            String v = value == null ? "" : value.trim();
            if (v.toUpperCase().startsWith("SERIE ")) {
                v = v.substring("SERIE ".length()).trim();
            }
            return v;
        }

        private String cleanBanbBarcodePart(String value) {
            String v = cleanBarcodeText(value);
            return v.replace(" ", "").trim();
        }

        boolean hasLotNumber() {
            String c = txtLotCode.getText() == null ? "" : txtLotCode.getText().trim();
            return !c.isEmpty();
        }

        String getLotText() {
            String y = txtLotYear.getText() == null ? "" : txtLotYear.getText().trim().toUpperCase();
            String c = txtLotCode.getText() == null ? "" : txtLotCode.getText().trim().toUpperCase();
            if (y.isEmpty()) return c;
            if (c.isEmpty()) return y + " /";
            return y + " / " + c;
        }

        String getFormuleHeaderText() {
            return getPanelFormuleHeaderText();
        }

        /**
         * Titre de l'etiquette : identique au titre partage, avec le suffixe
         * PHASE A / PHASE B pour les formules a contenu different par etiquette.
         */
        private String getPanelFormuleHeaderText() {
            String header = getSharedFormuleHeaderText();
            if (hasPerLabelDefaults(getSelectedFormule())) {
                return header + (labelNumber == 2 ? " PHASE B" : " PHASE A");
            }
            return header;
        }

        String getAssociatedRecipeText() {
            return getAssociatedRecipeForTicket(this);
        }

        String getTemperatureText() { return lblTemperatureValue.getText(); }
        String getSuffixeText() { return txtSuffixe.getText(); }
        String getSerieMelText() { return val(cmbNumeroMelange); }
        String getCoucheText() { return val(cmbCouche); }
        String getCoucheNoteText() { return txtCoucheNote.getText(); }
        String getPassageText() { return val(cmbPassage); }
        String getClaireFonceText() { return val(cmbClaireFonce); }
        String getSeqText() { return txtNombreMelangeSeq.getText(); }
        EditableState captureEditableState() {
            EditableState state = new EditableState();
            state.lotYear = txtLotYear.getText();
            state.lotCode = txtLotCode.getText();
            state.suffixe = txtSuffixe.getText();
            state.numeroMelange = val(cmbNumeroMelange);
            state.couche = val(cmbCouche);
            state.coucheNote = txtCoucheNote.getText();
            state.passage = val(cmbPassage);
            state.claireFonce = val(cmbClaireFonce);
            state.nombreMelangeSeq = txtNombreMelangeSeq.getText();
            state.temperature = lblTemperatureValue.getText();
            for (RowEditor editor : rowEditors) state.rowValues.add(editor.getEditableValue());
            return state;
        }

        void applyEditableState(EditableState state) {
            applyEditableState(state, true);
        }

        void applyEditableState(EditableState state, boolean includeFormulaContent) {
            if (state == null) return;
            applyingSyncValues = true;
            try {
                txtLotYear.setText(state.lotYear);
                txtLotCode.setText(state.lotCode);
                txtSuffixe.setText(state.suffixe);
                cmbNumeroMelange.setSelectedItem(state.numeroMelange);
                cmbCouche.setSelectedItem(state.couche);
                txtCoucheNote.setText(state.coucheNote);
                cmbPassage.setSelectedItem(state.passage);
                cmbClaireFonce.setSelectedItem(state.claireFonce);
                txtNombreMelangeSeq.setText(state.nombreMelangeSeq);
                if (includeFormulaContent) {
                    lblTemperatureValue.setText(state.temperature);
                    int count = Math.min(rowEditors.size(), state.rowValues.size());
                    for (int i = 0; i < count; i++) rowEditors.get(i).setEditableValue(state.rowValues.get(i));
                }
            } finally {
                applyingSyncValues = false;
            }
            refreshBarcode();
        }

        List<RowEditor> getRowEditors() { return rowEditors; }

        class RowEditor extends JPanel {
            private final LineData data;
            private EditableLabel titleLabel;
            private EditableLabel fixedValue;
            private JTextField textField;
            private JComboBox<String> combo;

            RowEditor(LineData data) {
                this.data = data;
                setBackground(Color.WHITE);
                setMaximumSize(new Dimension(620, 34));
                setLayout(new FlowLayout(FlowLayout.CENTER, 10, 0));
                build();
            }

            private void build() {
                if (data.type == LineType.TITLE) {
                    titleLabel = new EditableLabel(data.label);
                    titleLabel.setFont(new Font("SansSerif", Font.BOLD, 22));
                    titleLabel.setHorizontalAlignment(SwingConstants.CENTER);
                    titleLabel.setPreferredSize(new Dimension(580, 30));
                    titleLabel.setOnChange(TicketEditorPanel.this::fieldChanged);
                    add(titleLabel);
                    return;
                }

                JLabel label = new JLabel(data.label == null ? "" : data.label);
                setLineFont(label);
                add(label);

                if (data.type == LineType.FIXED_VALUE) {
                    fixedValue = new EditableLabel(data.value);
                    fixedValue.setFont(new Font("SansSerif", Font.BOLD, 19));
                    fixedValue.setHorizontalAlignment(SwingConstants.CENTER);
                    fixedValue.setPreferredSize(new Dimension(230, 28));
                    fixedValue.setOnChange(TicketEditorPanel.this::fieldChanged);
                    add(fixedValue);
                } else if (data.type == LineType.SILANO) {
                    combo = new JComboBox<String>(SILANO_CHOICES);
                    combo.setEditable(true);
                    combo.setSelectedItem(data.value);
                    setLineFont(combo);
                    combo.setPreferredSize(new Dimension(115, 28));
                    combo.addActionListener(e -> fieldChanged());
                    add(combo);
                } else if (data.type == LineType.HUILE) {
                    combo = new JComboBox<String>(HUILE_CHOICES);
                    combo.setEditable(true);
                    combo.setSelectedItem(data.value);
                    setLineFont(combo);
                    combo.setPreferredSize(new Dimension(115, 28));
                    combo.addActionListener(e -> fieldChanged());
                    add(combo);
                } else if (data.type == LineType.COULEUR) {
                    combo = new JComboBox<String>(COULEUR_CHOICES);
                    combo.setEditable(true);
                    combo.setSelectedItem(data.value);
                    setLineFont(combo);
                    combo.setPreferredSize(new Dimension(310, 28));
                    combo.addActionListener(e -> fieldChanged());
                    add(combo);
                } else if (data.type == LineType.TITANE) {
                    combo = new JComboBox<String>(TITANE_CHOICES);
                    combo.setEditable(true);
                    combo.setSelectedItem(formatTitaneValue(data.value));
                    setLineFont(combo);
                    combo.setPreferredSize(new Dimension(160, 28));
                    combo.addActionListener(e -> {
                        normalizeTitaneCombo();
                        fieldChanged();
                    });
                    add(combo);
                } else if (data.type == LineType.GRANULES) {
                    combo = new JComboBox<String>(TITANE_CHOICES);
                    combo.setEditable(true);
                    combo.setSelectedItem(data.value);
                    setLineFont(combo);
                    combo.setPreferredSize(new Dimension(160, 28));
                    combo.addActionListener(e -> fieldChanged());
                    add(combo);
                } else if (data.type == LineType.CUSTOM_COMBO) {
                    combo = new JComboBox<String>(data.choices == null ? new String[] {""} : data.choices);
                    combo.setEditable(true);
                    combo.setSelectedItem(data.value);
                    setLineFont(combo);
                    combo.setPreferredSize(new Dimension(180, 28));
                    combo.addActionListener(e -> fieldChanged());
                    add(combo);
                } else {
                    textField = new JTextField(isSiliceLine() ? formatSiliceValue(data.value) : (data.value == null ? "" : data.value));
                    setLineFont(textField);
                    textField.setHorizontalAlignment(JTextField.CENTER);
                    textField.setPreferredSize(new Dimension(150, 28));
                    if (isSiliceLine()) {
                        textField.addActionListener(e -> normalizeSiliceTextField());
                        textField.addFocusListener(new FocusAdapter() {
                            public void focusLost(FocusEvent e) {
                                normalizeSiliceTextField();
                            }
                        });
                    }
                    addDocListener(textField);
                    add(textField);
                }

                if (data.unit != null && data.unit.length() > 0) {
                    JLabel unit = new JLabel(data.unit);
                    setLineFont(unit);
                    add(unit);
                }
            }

            LineData toLineData() {
                LineData out = data.copy();
                if (data.type == LineType.TITLE && titleLabel != null) out.label = titleLabel.getText();
                else if (fixedValue != null) out.value = fixedValue.getText();
                else if (textField != null) out.value = isSiliceLine() ? formatSiliceValue(textField.getText()) : textField.getText();
                else if (combo != null) out.value = isTitaneLine() ? formatTitaneValue(val(combo)) : val(combo);
                return out;
            }

            String getEditableValue() {
                if (data.type == LineType.TITLE && titleLabel != null) return titleLabel.getText();
                if (fixedValue != null) return fixedValue.getText();
                if (textField != null) return isSiliceLine() ? formatSiliceValue(textField.getText()) : textField.getText();
                if (combo != null) return isTitaneLine() ? formatTitaneValue(val(combo)) : val(combo);
                return "";
            }

            void setEditableValue(String value) {
                String v = value == null ? "" : value;
                if (data.type == LineType.TITLE && titleLabel != null) titleLabel.setText(v);
                else if (fixedValue != null) fixedValue.setText(v);
                else if (textField != null) textField.setText(isSiliceLine() ? formatSiliceValue(v) : v);
                else if (combo != null) combo.setSelectedItem(isTitaneLine() ? formatTitaneValue(v) : v);
            }

            private boolean isTitaneLine() {
                return data.type == LineType.TITANE;
            }

            private boolean isSiliceLine() {
                String label = data.label == null ? "" : data.label.toUpperCase();
                return data.type == LineType.TEXT_VALUE && label.contains("SILICE");
            }

            private String formatTitaneValue(String value) {
                String v = value == null ? "" : value.trim();
                if (v.isEmpty()) return "";
                v = v.replaceAll("(?i)\\s*KG\\.?$", "").trim();
                return v.isEmpty() ? "" : v + " Kg";
            }

            private String formatSiliceValue(String value) {
                String v = value == null ? "" : value.trim();
                if (v.isEmpty()) return "";
                v = v.replaceAll("(?i)\\s*(KG|KGS|X|SACS?)\\.?$", "").trim();
                return v.isEmpty() ? "" : v + " X";
            }

            private void normalizeTitaneCombo() {
                if (combo == null || !isTitaneLine()) return;
                String formatted = formatTitaneValue(val(combo));
                if (!formatted.equals(val(combo))) combo.setSelectedItem(formatted);
            }

            private void normalizeSiliceTextField() {
                if (textField == null || !isSiliceLine()) return;
                String formatted = formatSiliceValue(textField.getText());
                if (!formatted.equals(textField.getText())) textField.setText(formatted);
                fieldChanged();
            }

            String getBarcodeText() {
                if (data.type == LineType.TITLE) return titleLabel.getText();
                String value = "";
                if (fixedValue != null) value = fixedValue.getText();
                if (textField != null) value = isSiliceLine() ? formatSiliceValue(textField.getText()) : textField.getText();
                if (combo != null) value = isTitaneLine() ? formatTitaneValue(val(combo)) : val(combo);
                String label = data.label == null ? "" : data.label;
                String unit = data.unit == null ? "" : data.unit;
                return (label + " " + value + " " + unit).trim();
            }
        }
    }

    static class EditableState {
        String lotYear = "";
        String lotCode = "";
        String suffixe = "";
        String numeroMelange = "";
        String couche = "";
        String coucheNote = "";
        String passage = "";
        String claireFonce = "";
        String nombreMelangeSeq = "";
        String temperature = "";
        List<String> rowValues = new ArrayList<String>();
    }

    static class LimitedUppercaseDocument extends PlainDocument {
        private final int maxLength;
        private final DocumentFilter uppercaseLimitFilter = new DocumentFilter() {
            public void insertString(FilterBypass fb, int offset, String string, AttributeSet attr) throws BadLocationException {
                replace(fb, offset, 0, string, attr);
            }
            public void replace(FilterBypass fb, int offset, int length, String text, AttributeSet attrs) throws BadLocationException {
                if (text == null) text = "";
                text = text.toUpperCase();
                int available = maxLength - (fb.getDocument().getLength() - length);
                if (available <= 0) return;
                if (text.length() > available) text = text.substring(0, available);
                super.replace(fb, offset, length, text, attrs);
            }
        };
        LimitedUppercaseDocument(int maxLength) {
            this.maxLength = maxLength;
            setDocumentFilter(uppercaseLimitFilter);
        }
    }

    static class EditableLabel extends JLabel {
        private Runnable onChange;
        EditableLabel(String text) {
            super(text);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText("Double-clic pour modifier");
            addMouseListener(new MouseAdapter() {
                public void mouseClicked(MouseEvent e) {
                    if (e.getClickCount() == 2) editText();
                }
            });
        }
        void setOnChange(Runnable onChange) { this.onChange = onChange; }
        private void editText() {
            String v = JOptionPane.showInputDialog(this, "Modifier la valeur", getText());
            if (v != null) {
                setText(v);
                if (onChange != null) onChange.run();
            }
        }
    }

    static class BarcodePanel extends JPanel {
        private String value = "";
        BarcodePanel() { setBackground(Color.WHITE); }
        void setValue(String value) { this.value = value == null ? "" : value; repaint(); }
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setColor(Color.WHITE);
                g2.fillRect(0, 0, getWidth(), getHeight());
                int qrSize = Math.max(135, Math.min(getWidth() - 14, getHeight() - 14));
                BufferedImage img = createQRCode(value, qrSize);
                int qrX = getWidth() - qrSize - 7;
                int qrY = getHeight() - qrSize - 7;
                g2.drawImage(img, qrX, qrY, qrSize, qrSize, null);
            } finally {
                g2.dispose();
            }
        }
    }

    static BufferedImage createQRCode(String value, int size) {
        int qrSize = Math.max(80, size);
        try {
            String cleanValue = cleanBarcodePayloadText(value);
            if (cleanValue.trim().isEmpty()) cleanValue = "USIEN_TICKET_EMPTY";
            Map<com.google.zxing.EncodeHintType, Object> hints = new HashMap<com.google.zxing.EncodeHintType, Object>();
            hints.put(com.google.zxing.EncodeHintType.MARGIN, 2);
            hints.put(com.google.zxing.EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
            hints.put(com.google.zxing.EncodeHintType.CHARACTER_SET, "ISO-8859-1");
            BitMatrix matrix = new QRCodeWriter().encode(cleanValue, BarcodeFormat.QR_CODE, qrSize, qrSize, hints);
            BufferedImage img = new BufferedImage(qrSize, qrSize, BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < qrSize; y++) {
                for (int x = 0; x < qrSize; x++) img.setRGB(x, y, matrix.get(x, y) ? 0x000000 : 0xFFFFFF);
            }
            return img;
        } catch (Throwable ex) {
            BufferedImage img = new BufferedImage(qrSize, qrSize, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            g.setColor(Color.WHITE); g.fillRect(0, 0, qrSize, qrSize);
            g.setColor(Color.BLACK); g.drawString("ERREUR QR", 10, qrSize / 2);
            g.dispose();
            return img;
        }
    }

    class TicketPrintable implements Printable {
        private final TicketEditorPanel left;
        private final TicketEditorPanel right;
        TicketPrintable(TicketEditorPanel left, TicketEditorPanel right) {
            this.left = left;
            this.right = right;
        }

        public int print(Graphics graphics, PageFormat pageFormat, int pageIndex) {
            if (pageIndex > 0) return NO_SUCH_PAGE;
            Graphics2D g2 = (Graphics2D) graphics.create();
            try {
                g2.translate(pageFormat.getImageableX(), pageFormat.getImageableY());
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g2.setColor(Color.WHITE);
                g2.fillRect(0, 0, (int) pageFormat.getImageableWidth(), (int) pageFormat.getImageableHeight());

                int pageW = (int) pageFormat.getImageableWidth();
                int pageH = (int) pageFormat.getImageableHeight();
                int margin = 20;
                int gap = 18;
                int labelW = (pageW - (margin * 2) - gap) / 2;
                int labelH = pageH - (margin * 2);

                drawTicketLabel(g2, margin, margin, labelW, labelH, left);
                drawTicketLabel(g2, margin + labelW + gap, margin, labelW, labelH, right);
                return PAGE_EXISTS;
            } finally {
                g2.dispose();
            }
        }

        void drawTicketLabel(Graphics2D g2, int x, int y, int w, int h, TicketEditorPanel ticket) {
            int lineX = x + 15;
            int lineW = w - 30;
            int curY = y + 18;
            g2.setColor(Color.BLACK);
            g2.drawLine(lineX, curY, lineX + lineW, curY);

            curY += 34;
            g2.setFont(new Font("SansSerif", Font.BOLD, 19));
            drawCentered(g2, ticket.getFormuleHeaderText(), lineX, curY, lineW);
            String associatedRecipe = ticket.getAssociatedRecipeText();
            if (associatedRecipe != null && !associatedRecipe.trim().isEmpty()) {
                curY += 17;
                g2.setFont(new Font("SansSerif", Font.BOLD, 10));
                drawCentered(g2, associatedRecipe, lineX, curY, lineW);
                g2.setFont(new Font("SansSerif", Font.BOLD, 19));
            }
            curY += 18;
            g2.drawLine(lineX, curY, lineX + lineW, curY);
            curY += 34;

            // Zona inferiore fissa: dati lotto + barcode rimangono sempre in basso.
            // Le righe formula usano solo lo spazio disponibile sopra questa zona.
            int footerY = y + h - 155;
            int rowCount = ticket.getRowEditors().size();
            int availableRowsHeight = Math.max(1, footerY - curY - 38);
            int rowStep = rowCount <= 0 ? 23 : Math.min(23, Math.max(14, availableRowsHeight / rowCount));
            int rowFontSize = rowStep >= 21 ? 16 : (rowStep >= 18 ? 14 : 12);

            g2.setFont(new Font("SansSerif", Font.BOLD, rowFontSize));
            for (TicketEditorPanel.RowEditor r : ticket.getRowEditors()) {
                drawCentered(g2, r.getBarcodeText(), lineX, curY, lineW);
                curY += rowStep;
            }

            curY += Math.max(4, rowStep / 3);
            g2.setFont(new Font("SansSerif", Font.BOLD, 16));
            drawCentered(g2, "TEMPERATURE :   " + ticket.getTemperatureText() + "°", lineX, curY, lineW);

            // Riparte dalla zona inferiore fissa: layout v19.05 come preview,
            // con QR invariato e campi compatti fuori dall'area QR.
            curY = y + h - 170;
            int leftBaseX = lineX;

            int y1 = curY + 10;
            int y2 = curY + 58;
            int y3 = curY + 86;
            int y4 = curY + 114;
            int y5 = curY + 145;

            g2.setFont(new Font("SansSerif", Font.BOLD, 13));
            drawInline(g2, leftBaseX + 0, leftBaseX + 65, y1, "N LOT", ticket.getLotText());
            drawInline(g2, leftBaseX + 220, leftBaseX + 318, y1, "N Mel ou SEQ", ticket.getSeqText());

            g2.setFont(new Font("SansSerif", Font.BOLD, 9));
            drawInline(g2, leftBaseX + 0, leftBaseX + 52, y2, "N. Serie", ticket.getSerieMelText());
            drawInline(g2, leftBaseX + 105, leftBaseX + 160, y2, "SUFFIXE", ticket.getSuffixeText());
            drawInline(g2, leftBaseX + 0, leftBaseX + 55, y3, "COUCHE", ticket.getCoucheText());
            // V21.01: champ libre COUCHE, sans label, imprime juste apres la valeur COUCHE.
            g2.drawString(ticket.getCoucheNoteText() == null ? "" : ticket.getCoucheNoteText(), leftBaseX + 100, y3);
            drawInline(g2, leftBaseX + 0, leftBaseX + 60, y4, "COULEUR", ticket.getClaireFonceText());
            drawInline(g2, leftBaseX + 42, leftBaseX + 105, y5, "PASSAGE", ticket.getPassageText());

            int qrSize = 140;
            int qrX = x + w - qrSize - 35;
            int qrY = y + h - qrSize - 12;
            BufferedImage img = createQRCode(ticket.buildBarcodeData(), qrSize);
            g2.drawImage(img, qrX, qrY, qrSize, qrSize, null);
        }

        private void drawCentered(Graphics2D g2, String s, int x, int baseline, int w) {
            FontMetrics fm = g2.getFontMetrics();
            String value = s == null ? "" : s;
            g2.drawString(value, x + (w - fm.stringWidth(value)) / 2, baseline);
        }

        private void drawInline(Graphics2D g2, int labelX, int valueX, int y, String label, String value) {
            g2.drawString(label + " :", labelX, y);
            g2.drawString(value == null ? "" : value, valueX, y);
        }
    }
}