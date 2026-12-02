package SOCGUI;

import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

public class SecureClientGui {

    private static final int MAX_CHARS = 200_000; // evita che la console cresca all'infinito

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("Secure Client OPC UA Console");
            frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
            frame.setSize(900, 600);

            JTextArea consoleArea = new JTextArea();
            consoleArea.setEditable(false);
            consoleArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
            ((javax.swing.text.DefaultCaret) consoleArea.getCaret())
                .setUpdatePolicy(javax.swing.text.DefaultCaret.ALWAYS_UPDATE);
            frame.getContentPane().add(new JScrollPane(consoleArea), BorderLayout.CENTER);

            // Reindirizza console -> JTextArea (UTF-8)
            PrintStream ps = new PrintStream(new TextAreaOutputStream(consoleArea), true, StandardCharsets.UTF_8);
            System.setOut(ps);
            System.setErr(ps);

            frame.setVisible(true);
            System.out.println("Avvio client OPC UA...");

            Thread worker = new Thread(() -> {
                try {
                    SecureClient.run();
                } catch (Throwable t) {
                    System.out.println("ERRORE FATALE: " + t);
                    t.printStackTrace();
                }
            }, "opc-client");
            worker.setDaemon(true);
            worker.start();

            frame.addWindowListener(new WindowAdapter() {
                @Override
                public void windowClosing(WindowEvent e) {
                    SecureClient.stop();
                    try {
                        worker.join(5000);
                    } catch (InterruptedException ignored) {
                    }
                    frame.dispose();
                    System.exit(0);
                }
            });
        });
    }

    /** Raccoglie i byte, li decodifica in UTF-8 a ogni flush/a capo e li scrive nella JTextArea. */
    static class TextAreaOutputStream extends OutputStream {
        private final JTextArea textArea;
        private final ByteArrayOutputStream buf = new ByteArrayOutputStream();

        TextAreaOutputStream(JTextArea textArea) {
            this.textArea = textArea;
        }

        @Override
        public synchronized void write(int b) {
            buf.write(b);
            if (b == '\n') {
                flush();
            }
        }

        @Override
        public synchronized void write(byte[] b, int off, int len) {
            buf.write(b, off, len);
            if (len > 0 && b[off + len - 1] == '\n') {
                flush();
            }
        }

        @Override
        public synchronized void flush() {
            if (buf.size() == 0) {
                return;
            }
            String text = buf.toString(StandardCharsets.UTF_8);
            buf.reset();
            SwingUtilities.invokeLater(() -> {
                textArea.append(text);
                int excess = textArea.getDocument().getLength() - MAX_CHARS;
                if (excess > 0) {
                    textArea.replaceRange("", 0, excess);
                }
            });
        }
    }
}
