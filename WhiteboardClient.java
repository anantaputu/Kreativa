import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.util.Locale;

public class WhiteboardClient extends JFrame {
    private final String host;
    private final int port;

    private final int canvasWidth;
    private final int canvasHeight;
    private final int maxStrokeSize;

    private Socket socket;
    private DataInputStream in;
    private DataOutputStream out;

    private final DrawPanel drawPanel;
    private Color currentColor = Color.BLACK;
    private boolean isEraser = false;
    private float strokeWidth = 3.0f;

    public WhiteboardClient(String host, int port) {
        this.host = host;
        this.port = port;

        Dimension screenSize = Toolkit.getDefaultToolkit().getScreenSize();
        this.canvasWidth = Math.max(900, screenSize.width);
        this.canvasHeight = Math.max(600, screenSize.height - 80);
        this.maxStrokeSize = Math.max(15, Math.min(canvasWidth, canvasHeight) / 8);

        this.drawPanel = new DrawPanel(canvasWidth, canvasHeight);

        setTitle("Collaborative Whiteboard - " + host + ":" + port);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLayout(new BorderLayout());

        add(createToolbar(), BorderLayout.NORTH);
        add(drawPanel, BorderLayout.CENTER);

        setExtendedState(JFrame.MAXIMIZED_BOTH);
        setResizable(false);
        setVisible(true);

        connectToServer();
    }

    private JPanel createToolbar() {
        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 8));
        toolbar.setBackground(new Color(245, 246, 248));
        toolbar.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(210, 214, 220)));

        ButtonGroup toolGroup = new ButtonGroup();

        JToggleButton blackBtn = createToolButton("Hitam", Color.BLACK, true);
        blackBtn.addActionListener(e -> selectPenColor(Color.BLACK));

        JToggleButton redBtn = createToolButton("Merah", Color.RED, false);
        redBtn.addActionListener(e -> selectPenColor(Color.RED));

        JToggleButton blueBtn = createToolButton("Biru", Color.BLUE, false);
        blueBtn.addActionListener(e -> selectPenColor(Color.BLUE));

        JToggleButton greenBtn = createToolButton("Hijau", new Color(0, 140, 60), false);
        greenBtn.addActionListener(e -> selectPenColor(new Color(0, 140, 60)));

        JToggleButton eraserBtn = createToolButton("Penghapus", Color.WHITE, false);
        eraserBtn.addActionListener(e -> {
            isEraser = true;
            currentColor = Color.WHITE;
            drawPanel.repaint();
        });

        toolGroup.add(blackBtn);
        toolGroup.add(redBtn);
        toolGroup.add(blueBtn);
        toolGroup.add(greenBtn);
        toolGroup.add(eraserBtn);

        JSlider sizeSlider = new JSlider(1, maxStrokeSize, 3);
        sizeSlider.setOpaque(false);
        sizeSlider.setFocusable(false);
        sizeSlider.setPreferredSize(new Dimension(220, sizeSlider.getPreferredSize().height));

        JLabel sizeValueLabel = new JLabel("3 px (Maks: " + maxStrokeSize + " px)");
        sizeSlider.addChangeListener(e -> {
            strokeWidth = sizeSlider.getValue();
            sizeValueLabel.setText(sizeSlider.getValue() + " px (Maks: " + maxStrokeSize + " px)");
            drawPanel.repaint();
        });

        JButton clearBtn = new JButton("Clear Board");
        clearBtn.setFocusPainted(false);
        clearBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        clearBtn.setBackground(new Color(245, 246, 248));
        clearBtn.setForeground(new Color(180, 30, 30));
        clearBtn.addActionListener(e -> sendCommand("CLEAR"));

        toolbar.add(new JLabel("Warna:"));
        toolbar.add(blackBtn);
        toolbar.add(redBtn);
        toolbar.add(blueBtn);
        toolbar.add(greenBtn);
        toolbar.add(eraserBtn);
        toolbar.add(Box.createHorizontalStrut(8));
        toolbar.add(new JLabel("Ukuran:"));
        toolbar.add(sizeSlider);
        toolbar.add(sizeValueLabel);
        toolbar.add(Box.createHorizontalStrut(8));
        toolbar.add(clearBtn);

        return toolbar;
    }

    private void selectPenColor(Color color) {
        isEraser = false;
        currentColor = color;
        drawPanel.repaint();
    }

    private JToggleButton createToolButton(String text, Color swatchColor, boolean selected) {
        JToggleButton btn = new JToggleButton(text, selected);
        btn.setFocusPainted(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.setIcon(createColorIcon(swatchColor));
        btn.setIconTextGap(6);
        btn.setMargin(new Insets(5, 10, 5, 10));
        return btn;
    }

    private Icon createColorIcon(Color color) {
        return new Icon() {
            @Override
            public void paintIcon(Component c, Graphics g, int x, int y) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(color);
                g2.fillOval(x, y, getIconWidth() - 1, getIconHeight() - 1);
                g2.setColor(Color.GRAY);
                g2.drawOval(x, y, getIconWidth() - 1, getIconHeight() - 1);
                g2.dispose();
            }

            @Override
            public int getIconWidth() {
                return 12;
            }

            @Override
            public int getIconHeight() {
                return 12;
            }
        };
    }

    private void connectToServer() {
        try {
            socket = new Socket(host, port);
            in = new DataInputStream(socket.getInputStream());
            out = new DataOutputStream(socket.getOutputStream());

            Thread listenerThread = new Thread(this::listenFromServer, "Whiteboard-Listener");
            listenerThread.setDaemon(true);
            listenerThread.start();
        } catch (IOException e) {
            JOptionPane.showMessageDialog(
                    this,
                    "Gagal terhubung ke server " + host + ":" + port + "\n" + e.getMessage(),
                    "Koneksi Gagal",
                    JOptionPane.ERROR_MESSAGE
            );
            dispose();
        }
    }

    private void listenFromServer() {
        try {
            while (true) {
                String message = in.readUTF();
                processServerMessage(message);
            }
        } catch (IOException e) {
            SwingUtilities.invokeLater(() ->
                    JOptionPane.showMessageDialog(
                            this,
                            "Koneksi ke server terputus.",
                            "Terputus",
                            JOptionPane.WARNING_MESSAGE
                    )
            );
        }
    }

    private void processServerMessage(String message) {
        if ("CLEAR".equals(message)) {
            SwingUtilities.invokeLater(drawPanel::clearCanvas);
            return;
        }

        if (message.startsWith("DRAW|")) {
            String[] parts = message.split("\\|");
            if (parts.length == 7) {
                try {
                    int x1 = Integer.parseInt(parts[1]);
                    int y1 = Integer.parseInt(parts[2]);
                    int x2 = Integer.parseInt(parts[3]);
                    int y2 = Integer.parseInt(parts[4]);
                    Color color = new Color(Integer.parseInt(parts[5]));
                    float width = Float.parseFloat(parts[6]);

                    SwingUtilities.invokeLater(() -> drawPanel.drawSegment(x1, y1, x2, y2, color, width));
                } catch (NumberFormatException ignored) {
                }
            }
        }
    }

    private synchronized void sendCommand(String command) {
        try {
            if (out != null) {
                out.writeUTF(command);
                out.flush();
            }
        } catch (IOException e) {
            System.err.println("[CLIENT] Gagal mengirim data: " + e.getMessage());
        }
    }

    private class DrawPanel extends JPanel {
        private final BufferedImage canvas;
        private int lastX;
        private int lastY;
        private int cursorX;
        private int cursorY;
        private boolean showCursorIndicator = false;

        DrawPanel(int width, int height) {
            setPreferredSize(new Dimension(width, height));
            setBackground(Color.WHITE);
            canvas = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            clearCanvas();

            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    lastX = e.getX();
                    lastY = e.getY();
                    updateCursorPosition(e.getX(), e.getY());
                }

                @Override
                public void mouseEntered(MouseEvent e) {
                    updateCursorPosition(e.getX(), e.getY());
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    showCursorIndicator = false;
                    repaint();
                }
            });

            addMouseMotionListener(new MouseMotionAdapter() {
                @Override
                public void mouseMoved(MouseEvent e) {
                    updateCursorPosition(e.getX(), e.getY());
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    int x = e.getX();
                    int y = e.getY();

                    drawSegment(lastX, lastY, x, y, currentColor, strokeWidth);

                    String cmd = String.format(
                            Locale.US,
                            "DRAW|%d|%d|%d|%d|%d|%.1f",
                            lastX, lastY, x, y, currentColor.getRGB(), strokeWidth
                    );
                    sendCommand(cmd);

                    lastX = x;
                    lastY = y;
                    updateCursorPosition(x, y);
                }
            });
        }

        private void updateCursorPosition(int x, int y) {
            cursorX = x;
            cursorY = y;
            showCursorIndicator = true;
            repaint();
        }

        void drawSegment(int x1, int y1, int x2, int y2, Color color, float width) {
            Graphics2D g2 = canvas.createGraphics();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(color);
            g2.setStroke(new BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.drawLine(x1, y1, x2, y2);
            g2.dispose();
            repaint();
        }

        void clearCanvas() {
            Graphics2D g2 = canvas.createGraphics();
            g2.setColor(Color.WHITE);
            g2.fillRect(0, 0, canvas.getWidth(), canvas.getHeight());
            g2.dispose();
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            g.drawImage(canvas, 0, 0, null);

            if (showCursorIndicator) {
                drawCursorRing((Graphics2D) g.create());
            }
        }

        private void drawCursorRing(Graphics2D g2) {
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

                double diameter = Math.max(4.0, strokeWidth);
                double topLeftX = cursorX - diameter / 2.0;
                double topLeftY = cursorY - diameter / 2.0;
                Ellipse2D.Double circle = new Ellipse2D.Double(topLeftX, topLeftY, diameter, diameter);

                Color fillBase = isEraser ? new Color(120, 120, 120) : currentColor;
                Color borderBase = isEraser ? new Color(70, 70, 70) : currentColor;

                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.15f));
                g2.setColor(fillBase);
                g2.fill(circle);

                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.65f));
                g2.setColor(borderBase);
                g2.setStroke(new BasicStroke(1.25f));
                g2.draw(circle);
            } finally {
                g2.dispose();
            }
        }
    }

    public static void main(String[] args) {
        String host = args.length > 0 ? args[0] : "127.0.0.1";
        int port = args.length > 1 ? Integer.parseInt(args[1]) : 5555;
        SwingUtilities.invokeLater(() -> new WhiteboardClient(host, port));
    }
}