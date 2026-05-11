package com.websocket.ui;

import com.websocket.server.WsClientHandler;
import com.websocket.server.WsGateway;
import com.websocket.service.ClientRegistry;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.core.AppenderBase;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.security.SecureRandom;
import java.util.*;

@Component
public class AdminPanel extends JFrame {

    private JTextArea          logArea;
    private JTable             clientTable;
    private DefaultTableModel  tableModel;
    private final WsGateway      wsGateway;
    private final ClientRegistry clientRegistry;

    private static final int MAX_LOG_CHARS  = 200_000;
    private static final int TRIM_TO_CHARS  = 150_000;

    private static final String API_KEY_CHARS =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";

    private final java.util.LinkedHashMap<Integer, Object[]> displayedRows = new java.util.LinkedHashMap<>();
    private AppenderBase<ILoggingEvent> logbackAppender;

    public AdminPanel(WsGateway wsGateway, ClientRegistry clientRegistry) {
        this.wsGateway      = wsGateway;
        this.clientRegistry = clientRegistry;
    }

    @PostConstruct
    public void init() {
        if (java.awt.GraphicsEnvironment.isHeadless()) {
            LoggerFactory.getLogger(AdminPanel.class)
                .warn("Headless environment — Admin GUI disabled.");
            return;
        }
        try {
            SwingUtilities.invokeAndWait(() -> {
                setTitle("Spring Boot WebSocket Server Admin");
                setSize(900, 650);
                setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);

                // ── Log area ──────────────────────────────────────────────
                logArea = new JTextArea();
                logArea.setEditable(false);
                logArea.setFont(new Font("Monospaced", Font.PLAIN, 12));
                JScrollPane logScroll = new JScrollPane(logArea);
                logScroll.setBorder(BorderFactory.createTitledBorder("Server Logs"));
                setupLogbackAppender();

                // ── Client table ──────────────────────────────────────────
                String[] columns = {"ID", "Username", "IP", "Status"};
                tableModel = new DefaultTableModel(columns, 0) {
                    @Override public boolean isCellEditable(int r, int c) { return false; }
                };
                clientTable = new JTable(tableModel);
                clientTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
                JScrollPane tableScroll = new JScrollPane(clientTable);
                tableScroll.setBorder(BorderFactory.createTitledBorder("Active Clients"));

                // ── Buttons ───────────────────────────────────────────────

                // Generate API Key
                JButton genKeyBtn = new JButton("Generate API Key");
                genKeyBtn.setBackground(new Color(30, 130, 76));
                genKeyBtn.setForeground(Color.WHITE);
                genKeyBtn.addActionListener(e -> generateApiKey());

                // Kick Selected
                JButton kickBtn = new JButton("Kick Selected Client");
                kickBtn.addActionListener(e -> {
                    int row = clientTable.getSelectedRow();
                    if (row < 0) {
                        JOptionPane.showMessageDialog(this, "Please select a client to kick.",
                                "No Selection", JOptionPane.WARNING_MESSAGE);
                        return;
                    }
                    int id = (int) tableModel.getValueAt(row, 0);
                    WsClientHandler ch = wsGateway.getClient(id);
                    if (ch != null) {
                        kickBtn.setEnabled(false);
                        Thread t = new Thread(() -> {
                            LoggerFactory.getLogger(AdminPanel.class)
                                    .info("Admin GUI: kicking Client ID {} ('{}')", id, ch.username);
                            wsGateway.kickAndRevoke(id);
                            try { ch.awaitStop(500); } catch (InterruptedException ex) {
                                Thread.currentThread().interrupt();
                            }
                            SwingUtilities.invokeLater(() -> kickBtn.setEnabled(true));
                        }, "kick-client-" + id);
                        t.setDaemon(true);
                        t.start();
                    }
                });

                // Kick All
                JButton kickAllBtn = new JButton("Kick All Clients");
                kickAllBtn.setBackground(new Color(200, 60, 60));
                kickAllBtn.setForeground(Color.WHITE);
                kickAllBtn.addActionListener(e -> {
                    int count = wsGateway.getActiveClients().size();
                    if (count == 0) {
                        JOptionPane.showMessageDialog(this, "No clients currently connected.",
                                "No Clients", JOptionPane.INFORMATION_MESSAGE);
                        return;
                    }
                    int confirm = JOptionPane.showConfirmDialog(this,
                            "Kick ALL " + count + " connected client(s) and revoke their access?",
                            "Kick All — Confirm", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
                    if (confirm != JOptionPane.YES_OPTION) return;
                    kickAllBtn.setEnabled(false);
                    Thread t = new Thread(() -> {
                        LoggerFactory.getLogger(AdminPanel.class)
                                .info("Admin GUI: Kicking ALL {} connected clients.", count);
                        for (WsClientHandler ch : new java.util.ArrayList<>(wsGateway.getActiveClients().values())) {
                            wsGateway.kickAndRevoke(ch.clientId);
                            try { ch.awaitStop(300); } catch (InterruptedException ex) {
                                Thread.currentThread().interrupt();
                            }
                        }
                        LoggerFactory.getLogger(AdminPanel.class).info("Admin GUI: Kick-all complete.");
                        SwingUtilities.invokeLater(() -> kickAllBtn.setEnabled(true));
                    }, "kick-all-thread");
                    t.setDaemon(true);
                    t.start();
                });

                // Dispatch All / Selected (unchanged behaviour)
                JButton dispatchBtn = new JButton("Dispatch to All Clients");
                dispatchBtn.addActionListener(e -> {
                    int cnt = 0;
                    for (WsClientHandler ch : wsGateway.getActiveClients().values()) {
                        if (ch.dispatchStoredMessages()) cnt++;
                    }
                    LoggerFactory.getLogger(AdminPanel.class)
                            .info("Admin GUI dispatched stored MSGGs to {} active clients.", cnt);
                });

                JButton dispatchSelectedBtn = new JButton("Dispatch to Selected Client");
                dispatchSelectedBtn.addActionListener(e -> {
                    int row = clientTable.getSelectedRow();
                    if (row < 0) {
                        JOptionPane.showMessageDialog(this, "Please select a client.",
                                "No Selection", JOptionPane.WARNING_MESSAGE);
                        return;
                    }
                    int id = (int) tableModel.getValueAt(row, 0);
                    WsClientHandler ch = wsGateway.getClient(id);
                    if (ch != null && !ch.dispatchStoredMessages()) {
                        JOptionPane.showMessageDialog(this, "No stored messages for this client.",
                                "Empty", JOptionPane.INFORMATION_MESSAGE);
                    }
                });

                // ── Layout ────────────────────────────────────────────────
                JSplitPane splitPane = new JSplitPane(JSplitPane.VERTICAL_SPLIT, tableScroll, logScroll);
                splitPane.setDividerLocation(200);

                JPanel bottomPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
                bottomPanel.add(genKeyBtn);
                bottomPanel.add(kickBtn);
                bottomPanel.add(kickAllBtn);
                bottomPanel.add(dispatchBtn);
                bottomPanel.add(dispatchSelectedBtn);

                add(splitPane, BorderLayout.CENTER);
                add(bottomPanel, BorderLayout.SOUTH);

                javax.swing.Timer timer = new javax.swing.Timer(1000, ev -> refreshClients());
                timer.start();
                setVisible(true);
            });
        } catch (Exception ex) {
            LoggerFactory.getLogger(AdminPanel.class).error("Failed to initialize Admin Panel", ex);
        }
    }

    // ── Generate API Key ──────────────────────────────────────────────────────

    private void generateApiKey() {
        SecureRandom rng = new SecureRandom();
        StringBuilder sb = new StringBuilder("sk_");
        for (int i = 0; i < 32; i++) {
            sb.append(API_KEY_CHARS.charAt(rng.nextInt(API_KEY_CHARS.length())));
        }
        String apiKey = sb.toString();

        // Store as PENDING in clients.json
        clientRegistry.storePendingKey(apiKey);
        LoggerFactory.getLogger(AdminPanel.class)
                .info("Admin GUI: Generated new PENDING API key: {}", apiKey.substring(0, 8) + "...");

        // Show in a copyable dialog
        JTextArea ta = new JTextArea(apiKey);
        ta.setEditable(false);
        ta.setFont(new Font("Monospaced", Font.BOLD, 14));
        ta.setBackground(new Color(240, 240, 240));
        ta.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        JOptionPane.showMessageDialog(
                this,
                new Object[]{
                    "New API key generated and stored as PENDING.",
                    "Give this key to the client operator — it can only be used once:",
                    ta
                },
                "Generated API Key",
                JOptionPane.INFORMATION_MESSAGE
        );
    }

    // ── Logback appender ──────────────────────────────────────────────────────

    private void setupLogbackAppender() {
        LoggerContext lc = (LoggerContext) LoggerFactory.getILoggerFactory();
        ch.qos.logback.classic.Logger rootLogger = lc.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        logbackAppender = new AppenderBase<>() {
            @Override
            protected void append(ILoggingEvent event) {
                SwingUtilities.invokeLater(() -> {
                    if (logArea.getDocument().getLength() > MAX_LOG_CHARS) {
                        try {
                            int excess = logArea.getDocument().getLength() - TRIM_TO_CHARS;
                            logArea.getDocument().remove(0, excess);
                        } catch (javax.swing.text.BadLocationException ignored) {}
                    }
                    logArea.append(String.format("[%s] [%s] %s\n",
                            java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
                                    .format(java.time.Instant.ofEpochMilli(event.getTimeStamp())
                                            .atZone(java.time.ZoneId.systemDefault())),
                            event.getLevel(), event.getFormattedMessage()));
                    logArea.setCaretPosition(logArea.getDocument().getLength());
                });
            }
        };
        logbackAppender.setContext(lc);
        logbackAppender.start();
        rootLogger.addAppender(logbackAppender);
    }

    @PreDestroy
    public void destroy() {
        if (logbackAppender != null) {
            LoggerContext lc = (LoggerContext) LoggerFactory.getILoggerFactory();
            ch.qos.logback.classic.Logger rootLogger = lc.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
            rootLogger.detachAppender(logbackAppender);
            logbackAppender.stop();
            logbackAppender = null;
        }
        SwingUtilities.invokeLater(this::dispose);
    }

    // ── Client table refresh ──────────────────────────────────────────────────

    private void refreshClients() {
        int row        = clientTable.getSelectedRow();
        int selectedId = (row >= 0) ? (int) tableModel.getValueAt(row, 0) : -1;

        Map<Integer, WsClientHandler> live = new java.util.HashMap<>(wsGateway.getActiveClients());
        Set<Integer> liveIds = live.keySet();

        for (int i = tableModel.getRowCount() - 1; i >= 0; i--) {
            int rowId = (int) tableModel.getValueAt(i, 0);
            if (!liveIds.contains(rowId)) {
                tableModel.removeRow(i);
                displayedRows.remove(rowId);
            }
        }
        for (Map.Entry<Integer, WsClientHandler> entry : live.entrySet()) {
            WsClientHandler ch = entry.getValue();
            String status = ch.isConnected() ? (ch.paused.get() ? "PAUSED" : "ACTIVE") : "DISCONNECTED";
            Object[] newRow = {ch.clientId, ch.username != null ? ch.username : "(auth)", ch.ipAddress, status};
            Object[] existing = displayedRows.get(ch.clientId);
            if (existing == null) {
                tableModel.addRow(newRow);
                displayedRows.put(ch.clientId, newRow);
            } else if (!Arrays.equals(existing, newRow)) {
                for (int r = 0; r < tableModel.getRowCount(); r++) {
                    if ((int) tableModel.getValueAt(r, 0) == ch.clientId) {
                        for (int c = 0; c < newRow.length; c++) tableModel.setValueAt(newRow[c], r, c);
                        break;
                    }
                }
                displayedRows.put(ch.clientId, newRow);
            }
        }
        if (selectedId != -1) {
            for (int i = 0; i < tableModel.getRowCount(); i++) {
                if ((int) tableModel.getValueAt(i, 0) == selectedId) {
                    clientTable.setRowSelectionInterval(i, i);
                    break;
                }
            }
        }
    }
}
