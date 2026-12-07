package Banbury2;

import java.awt.*;
import java.awt.event.*;
import java.awt.geom.GeneralPath;
import java.io.BufferedReader;
import java.io.FileReader;
import javax.swing.*;

public class Main0 extends JFrame {

    private static final String VERSION = "V41.01";
    private static final double LOGO_SCALE = 0.55;
    private static final int LOGO_W = 300;

    private enum Postazione {
        POSTO0,
        POSTO1
    }

    private Postazione postazione = Postazione.POSTO0;

    private boolean openingWindow = false;
    private boolean exitDialogOpen = false;
    private GraphicsDevice graphicsDevice;
    private KeyEventDispatcher exitKeyDispatcher;

    public Main0() {
        detectPostazione();

        setTitle("Main0 - " + postazione + " - " + VERSION);
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        setUndecorated(true);
        setResizable(false);

        graphicsDevice = GraphicsEnvironment
                .getLocalGraphicsEnvironment()
                .getDefaultScreenDevice();

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                confirmAndExit();
            }

            @Override
            public void windowClosed(WindowEvent e) {
                unregisterExitKeyCombination();
            }
        });

        setContentPane(new DotBackgroundPanel());
        setLayout(new BorderLayout());

        JPanel content = new JPanel();
        content.setOpaque(false);
        content.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));

        int rows = (postazione == Postazione.POSTO0) ? 4 : 3;
        content.setLayout(new GridLayout(rows, 1, 0, 10));

        content.add(createLogoPanel());

        // BOTTONI DINAMICI
        content.add(createMachinePanel("MIXER"));

        if (postazione == Postazione.POSTO0) {
            content.add(createMachinePanel("EXTRUDEUSE"));
            content.add(createMachinePanel("TUNNEL"));
        } else {
            content.add(createMachinePanel("RECETTES"));
        }

        add(content, BorderLayout.CENTER);

        registerExitKeyCombination();
        enterFullScreen();
    }

    // =========================
    // LETTURA FILE POSTAZIONE
    // =========================
    private void detectPostazione() {
        String path = "C:\\_tools\\Banbury2\\icons\\postazione.txt";

        try (BufferedReader br = new BufferedReader(new FileReader(path))) {
            String line = br.readLine();

            if (line != null) {
                line = line.trim().toLowerCase();

                if (line.equals("posto1")) {
                    postazione = Postazione.POSTO1;
                } else {
                    postazione = Postazione.POSTO0;
                }
            }

        } catch (Exception e) {
            // fallback default
            postazione = Postazione.POSTO0;
        }
    }

    private void enterFullScreen() {
        try {
            if (graphicsDevice != null && graphicsDevice.isFullScreenSupported()) {
                graphicsDevice.setFullScreenWindow(this);
            } else {
                setExtendedState(JFrame.MAXIMIZED_BOTH);
            }
            toFront();
            requestFocus();
        } catch (Exception ignored) {}
    }

    private void confirmAndExit() {
        if (exitDialogOpen) return;

        exitDialogOpen = true;

        // In modalita' fullscreen esclusiva, l'apertura del dialog fa perdere
        // il focus alla finestra e Windows la abbassa dietro le altre finestre.
        // Usciamo dalla modalita' esclusiva prima di mostrare il dialog e la
        // ripristiniamo subito dopo, cosi' la finestra non si abbassa piu'.
        boolean wasExclusiveFullScreen =
                graphicsDevice != null && graphicsDevice.getFullScreenWindow() == this;

        try {
            if (wasExclusiveFullScreen) {
                graphicsDevice.setFullScreenWindow(null);
            }

            // parentComponent null => il dialog viene centrato sullo schermo
            // invece di posizionarsi in base ai bounds (non affidabili appena
            // usciti dalla modalita' fullscreen esclusiva) della finestra.
            int result = JOptionPane.showConfirmDialog(
                    null,
                    "Vuoi uscire dal programma?",
                    "Conferma uscita",
                    JOptionPane.YES_NO_OPTION
            );

            if (result == JOptionPane.YES_OPTION) {
                System.exit(0);
            }
        } finally {
            exitDialogOpen = false;

            if (wasExclusiveFullScreen) {
                enterFullScreen();
            }
        }
    }

    private void registerExitKeyCombination() {
        KeyStroke ks = KeyStroke.getKeyStroke(
                KeyEvent.VK_Q,
                KeyEvent.CTRL_DOWN_MASK | KeyEvent.SHIFT_DOWN_MASK
        );

        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(ks, "exit");

        getRootPane().getActionMap().put("exit", new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                confirmAndExit();
            }
        });
    }

    private void unregisterExitKeyCombination() {
        if (exitKeyDispatcher != null) {
            KeyboardFocusManager.getCurrentKeyboardFocusManager()
                    .removeKeyEventDispatcher(exitKeyDispatcher);
        }
    }

    private JPanel createLogoPanel() {
        JPanel panel = new SectionPanel();
        panel.setLayout(new BorderLayout());

        JPanel logo = new JPanel() {

            private final int LOGO_HEIGHT = 84;

            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);

                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

                g2.translate(0, 16); // un po' piu' in basso
                g2.scale(LOGO_SCALE, LOGO_SCALE); // logo ridotto, a destra
                drawMondoSymbol(g2);
                drawMondoText(g2);

                g2.dispose();
            }

            private void drawMondoSymbol(Graphics2D g2) {
                int startX = 28;
                int topY = 4;

                int shapeWidth = 16;
                int shapeHeight = LOGO_HEIGHT;
                int gap = 7;

                for (int i = 0; i < 5; i++) {
                    int x = startX + i * (shapeWidth + gap);

                    Shape blade = createBlade(x, topY, shapeWidth, shapeHeight);

                    Graphics2D glow = (Graphics2D) g2.create();
                    glow.setColor(new Color(0, 145, 255, 28));
                    glow.setStroke(new BasicStroke(4f));
                    glow.draw(blade);
                    glow.dispose();

                    GradientPaint gp = new GradientPaint(
                            x, topY, new Color(0, 110, 225),
                            x + shapeWidth, topY + shapeHeight,
                            new Color(0, 180, 255)
                    );

                    g2.setPaint(gp);
                    g2.fill(blade);

                    g2.setColor(new Color(80, 200, 255, 90));
                    g2.draw(blade);
                }
            }

            private Shape createBlade(int x, int y, int w, int h) {
                float midX = x + w / 2f;
                float rightX = x + w;
                float bottomY = y + h;
                float midY = y + h / 2f;

                GeneralPath p = new GeneralPath();

                p.moveTo(midX, y);

                p.curveTo(
                        x + w * 0.68f, y + h * 0.12f,
                        rightX, y + h * 0.35f,
                        rightX, midY
                );

                p.curveTo(
                        rightX, y + h * 0.65f,
                        x + w * 0.68f, y + h * 0.88f,
                        midX, bottomY
                );

                p.curveTo(
                        x + w * 0.32f, y + h * 0.88f,
                        x, y + h * 0.65f,
                        x, midY
                );

                p.curveTo(
                        x, y + h * 0.35f,
                        x + w * 0.32f, y + h * 0.12f,
                        midX, y
                );

                p.closePath();
                return p;
            }

            private void drawMondoText(Graphics2D g2) {
                String text = "MONDO";

                int tx = 160;
                int ty = 70;

                g2.setFont(new Font("Arial", Font.BOLD, LOGO_HEIGHT));

                g2.setColor(new Color(0, 160, 255));
                g2.drawString(text, tx + 4, ty - 2);

                g2.setColor(Color.BLACK);
                g2.drawString(text, tx, ty);
            }
        };

        logo.setOpaque(false);
        logo.setPreferredSize(new Dimension(LOGO_W, 56));

        // intestazione centrale; il distanziatore a sinistra bilancia il logo cosi' il titolo resta centrato
        // POSTO1 (Mixer + Recettes) = Haut Synoptique; POSTO0 (Mixer, Extrudeuse, Tunnel) = Bas Synoptique
        String titleText = (postazione == Postazione.POSTO1)
                ? "Banbury 2 Haut Synoptique"
                : "Banbury 2 Bas Synoptique";
        JLabel title = new JLabel(titleText, SwingConstants.CENTER);
        title.setFont(new Font("Arial", Font.BOLD, 60));

        panel.add(Box.createHorizontalStrut(LOGO_W), BorderLayout.WEST);
        panel.add(title, BorderLayout.CENTER);
        panel.add(logo, BorderLayout.EAST);
        return panel;
    }

    private JPanel createMachinePanel(String name) {
        JPanel panel = new SectionPanel();
        panel.setLayout(new GridBagLayout());

        JButton button = createButton(name);
        panel.add(button);

        return panel;
    }

    private JButton createButton(String text) {
        JButton button = new JButton(text);

        button.setFont(new Font("Arial", Font.PLAIN, 40));
        button.setBorderPainted(false);
        button.setContentAreaFilled(false);
        button.setCursor(new Cursor(Cursor.HAND_CURSOR));

        button.addActionListener(e -> handleButtonClick(text));

        return button;
    }

    private void handleButtonClick(String text) {
        if (openingWindow) return;

        openingWindow = true;

        SwingUtilities.invokeLater(() -> {
            try {
                JFrame next = null;

                switch (text) {
                    case "MIXER":
                        next = new PLC3_Main();
                        break;
                    case "EXTRUDEUSE":
                        next = new PLC4_Main();
                        break;
                    case "TUNNEL":
                        next = new PLC5_Main();
                        break;
                    case "RECETTES":
                        next = new MondoLuxRecipesJava();
                        break;
                }

                if (next != null) {
                    next.setVisible(true);

                    // Chiude solo questa finestra quando si apre la schermata successiva.
                    dispose();
                }

            } catch (Exception ex) {
                openingWindow = false;
                ex.printStackTrace();
            }
        });
    }

    static class DotBackgroundPanel extends JPanel {
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            g.setColor(Color.LIGHT_GRAY);
            g.fillRect(0, 0, getWidth(), getHeight());
        }
    }

    static class SectionPanel extends JPanel {
        public SectionPanel() {
            setBorder(BorderFactory.createLineBorder(Color.BLACK, 4));
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            new Main0().setVisible(true);
        });
    }
}