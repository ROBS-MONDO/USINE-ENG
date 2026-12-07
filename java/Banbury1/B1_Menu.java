package Banbury1;

import java.awt.*;
import java.awt.event.*;
import java.awt.geom.GeneralPath;
import javax.swing.*;

/**
 * Menu iniziale di Banbury 1: stesso aspetto di Main0 (Banbury 2, postazione con due scelte),
 * solo MIXER e RECETTES. Intestazione "Banbury 1" al centro, logo MONDO ridotto a destra.
 */
public class B1_Menu extends JFrame {

    private static final String TITLE = "Banbury 1 Haut Synoptique";
    private static final double LOGO_SCALE = 0.55;
    private static final int LOGO_W = 300;

    private final Runnable openMixer;
    private final Runnable openRecipes;
    private boolean openingWindow = false;
    private boolean exitDialogOpen = false;
    private final GraphicsDevice graphicsDevice;

    public B1_Menu(Runnable openMixer, Runnable openRecipes) {
        this.openMixer = openMixer;
        this.openRecipes = openRecipes;

        setTitle("Banbury 1 - Menu - " + B1_Main.VERSION);
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        setUndecorated(true);
        setResizable(false);
        graphicsDevice = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice();

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                confirmAndExit();
            }
        });

        setContentPane(new DotBackgroundPanel());
        setLayout(new BorderLayout());

        JPanel content = new JPanel();
        content.setOpaque(false);
        content.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
        content.setLayout(new GridLayout(3, 1, 0, 10));
        content.add(createHeaderPanel());
        content.add(createMachinePanel("MIXER"));
        content.add(createMachinePanel("RECETTES"));
        add(content, BorderLayout.CENTER);

        registerExitKeyCombination();
        enterFullScreen();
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
        } catch (Exception ignored) {
        }
    }

    private void leaveFullScreen() {
        if (graphicsDevice != null && graphicsDevice.getFullScreenWindow() == this) {
            graphicsDevice.setFullScreenWindow(null);
        }
    }

    private void confirmAndExit() {
        if (exitDialogOpen) {
            return;
        }
        exitDialogOpen = true;
        boolean wasExclusive = graphicsDevice != null && graphicsDevice.getFullScreenWindow() == this;
        try {
            if (wasExclusive) {
                graphicsDevice.setFullScreenWindow(null);
            }
            int result = JOptionPane.showConfirmDialog(null, "Vuoi uscire dal programma?", "Conferma uscita",
                    JOptionPane.YES_NO_OPTION);
            if (result == JOptionPane.YES_OPTION) {
                System.exit(0);
            }
        } finally {
            exitDialogOpen = false;
            if (wasExclusive) {
                enterFullScreen();
            }
        }
    }

    private void registerExitKeyCombination() {
        KeyStroke ks = KeyStroke.getKeyStroke(KeyEvent.VK_Q, KeyEvent.CTRL_DOWN_MASK | KeyEvent.SHIFT_DOWN_MASK);
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(ks, "exit");
        getRootPane().getActionMap().put("exit", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                confirmAndExit();
            }
        });
    }

    // intestazione: titolo al centro, logo MONDO piccolo a destra
    private JPanel createHeaderPanel() {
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
                g2.scale(LOGO_SCALE, LOGO_SCALE);
                drawSymbol(g2);
                drawText(g2);
                g2.dispose();
            }

            private void drawSymbol(Graphics2D g2) {
                int startX = 28, topY = 4, w = 16, gap = 7;
                for (int i = 0; i < 5; i++) {
                    int x = startX + i * (w + gap);
                    Shape blade = blade(x, topY, w, LOGO_HEIGHT);
                    Graphics2D glow = (Graphics2D) g2.create();
                    glow.setColor(new Color(0, 145, 255, 28));
                    glow.setStroke(new BasicStroke(4f));
                    glow.draw(blade);
                    glow.dispose();
                    g2.setPaint(new GradientPaint(x, topY, new Color(0, 110, 225),
                            x + w, topY + LOGO_HEIGHT, new Color(0, 180, 255)));
                    g2.fill(blade);
                    g2.setColor(new Color(80, 200, 255, 90));
                    g2.draw(blade);
                }
            }

            private Shape blade(int x, int y, int w, int h) {
                float midX = x + w / 2f, rightX = x + w, bottomY = y + h, midY = y + h / 2f;
                GeneralPath p = new GeneralPath();
                p.moveTo(midX, y);
                p.curveTo(x + w * 0.68f, y + h * 0.12f, rightX, y + h * 0.35f, rightX, midY);
                p.curveTo(rightX, y + h * 0.65f, x + w * 0.68f, y + h * 0.88f, midX, bottomY);
                p.curveTo(x + w * 0.32f, y + h * 0.88f, x, y + h * 0.65f, x, midY);
                p.curveTo(x, y + h * 0.35f, x + w * 0.32f, y + h * 0.12f, midX, y);
                p.closePath();
                return p;
            }

            private void drawText(Graphics2D g2) {
                g2.setFont(new Font("Arial", Font.BOLD, LOGO_HEIGHT));
                g2.setColor(new Color(0, 160, 255));
                g2.drawString("MONDO", 164, 68);
                g2.setColor(Color.BLACK);
                g2.drawString("MONDO", 160, 70);
            }
        };
        logo.setOpaque(false);
        logo.setPreferredSize(new Dimension(LOGO_W, 56));

        JLabel title = new JLabel(TITLE, SwingConstants.CENTER);
        title.setFont(new Font("Arial", Font.BOLD, 60));

        // il distanziatore a sinistra bilancia il logo: il titolo resta centrato
        panel.add(Box.createHorizontalStrut(LOGO_W), BorderLayout.WEST);
        panel.add(title, BorderLayout.CENTER);
        panel.add(logo, BorderLayout.EAST);
        return panel;
    }

    private JPanel createMachinePanel(String name) {
        JPanel panel = new SectionPanel();
        panel.setLayout(new GridBagLayout());
        JButton button = new JButton(name);
        button.setFont(new Font("Arial", Font.PLAIN, 40));
        button.setBorderPainted(false);
        button.setContentAreaFilled(false);
        button.setCursor(new Cursor(Cursor.HAND_CURSOR));
        button.addActionListener(e -> handleButtonClick(name));
        panel.add(button);
        return panel;
    }

    private void handleButtonClick(String name) {
        if (openingWindow) {
            return;
        }
        openingWindow = true;
        SwingUtilities.invokeLater(() -> {
            try {
                if ("MIXER".equals(name)) {
                    // il sinottico ha EXIT_ON_CLOSE: si chiude il menu e si apre il mixer
                    leaveFullScreen();
                    dispose();
                    openMixer.run();
                } else {
                    // l'editor ricette si apre sopra il menu, che resta disponibile
                    openRecipes.run();
                    openingWindow = false;
                }
            } catch (Exception ex) {
                openingWindow = false;
                ex.printStackTrace();
            }
        });
    }

    static class DotBackgroundPanel extends JPanel {
        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            g.setColor(Color.LIGHT_GRAY);
            g.fillRect(0, 0, getWidth(), getHeight());
        }
    }

    static class SectionPanel extends JPanel {
        SectionPanel() {
            setBorder(BorderFactory.createLineBorder(Color.BLACK, 4));
        }
    }
}
