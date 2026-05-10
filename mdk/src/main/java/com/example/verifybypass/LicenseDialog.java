package com.example.verifybypass;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;
import java.awt.GraphicsEnvironment;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public class LicenseDialog {

    public static boolean tryShowBlockingDialog() {
        final CountDownLatch latch = new CountDownLatch(1);
        final boolean[] success = {false};

        // Multi-instance sharing: if another client already verified on this machine,
        // LicenseManager.init() would have loaded the valid license file.
        if (LicenseManager.isVerified()) {
            DebugLogger.log("[VerifyBypass] Already verified (shared license). Skipping dialog.");
            return true;
        }

        // 检测 headless 状态但不直接放弃，尝试创建窗口，失败再 fallback
        boolean headless;
        try {
            headless = GraphicsEnvironment.isHeadless();
        } catch (Throwable t) {
            headless = true;
            DebugLogger.err("[VerifyBypass] Headless check failed: " + t);
        }
        DebugLogger.log("[VerifyBypass] Swing dialog headless=" + headless);
        if (headless) {
            DebugLogger.err("[VerifyBypass] Headless JVM detected. Swing dialog unavailable.");
            return false;
        }

        try {
            SwingUtilities.invokeLater(() -> {
                try {
                    createAndShow(latch);
                    success[0] = true;
                } catch (Throwable t) {
                    DebugLogger.err("[VerifyBypass] Swing dialog failed to create: " + t);
                    DebugLogger.err("Dialog exception", t);
                }
            });
        } catch (Throwable t) {
            DebugLogger.err("[VerifyBypass] SwingUtilities.invokeLater failed: " + t);
            DebugLogger.err("Dialog exception", t);
            return false;
        }

        // 阻塞模组加载主线程，直到用户验证成功或窗口异常关闭
        DebugLogger.log("[VerifyBypass] Swing dialog blocking mod loading thread...");
        try {
            while (!latch.await(2, TimeUnit.SECONDS)) {
                // Still waiting for user to verify. Loop continues.
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        DebugLogger.log("[VerifyBypass] Swing dialog unblocked. success=" + success[0]);
        return success[0];
    }

    private static void createAndShow(final CountDownLatch latch) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {}

        JFrame frame = new JFrame("VerifyBypass 授权验证");
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.setAlwaysOnTop(true);
        frame.setResizable(false);
        frame.setSize(520, 300);
        frame.setLocationRelativeTo(null);
        frame.setIconImage(null);

        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                JOptionPane.showMessageDialog(
                    frame,
                    "必须输入有效卡密才能启动游戏。",
                    "验证失败",
                    JOptionPane.WARNING_MESSAGE
                );
            }
        });

        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setBorder(new EmptyBorder(24, 28, 24, 28));
        panel.setBackground(new Color(11, 15, 25));

        JLabel title = new JLabel("VerifyBypass", JLabel.CENTER);
        title.setFont(new Font("Microsoft YaHei", Font.BOLD, 20));
        title.setForeground(new Color(56, 189, 248));
        panel.add(title, BorderLayout.NORTH);

        JPanel center = new JPanel(new GridLayout(6, 1, 0, 5));
        center.setOpaque(false);

        JLabel hint1 = new JLabel("请输入卡密以继续启动游戏", JLabel.CENTER);
        hint1.setFont(new Font("Microsoft YaHei", Font.PLAIN, 14));
        hint1.setForeground(new Color(170, 170, 170));
        center.add(hint1);

        JLabel hint2 = new JLabel("未验证用户无法进入服务器", JLabel.CENTER);
        hint2.setFont(new Font("Microsoft YaHei", Font.PLAIN, 13));
        hint2.setForeground(new Color(239, 68, 68));
        center.add(hint2);

        JTextField keyField = new JTextField();
        keyField.setFont(new Font("Microsoft YaHei", Font.PLAIN, 15));
        keyField.setBackground(Color.WHITE);
        keyField.setForeground(Color.BLACK);
        keyField.setCaretColor(Color.BLACK);
        keyField.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(new Color(150, 150, 150), 1),
            BorderFactory.createEmptyBorder(8, 12, 8, 12)
        ));
        if (!LicenseManager.getSavedKey().isEmpty()) {
            keyField.setText(LicenseManager.getSavedKey());
        }
        center.add(keyField);

        JLabel statusLabel = new JLabel(" ", JLabel.CENTER);
        statusLabel.setFont(new Font("Microsoft YaHei", Font.PLAIN, 13));
        statusLabel.setForeground(Color.ORANGE);
        center.add(statusLabel);

        JLabel expireLabel = new JLabel(" ", JLabel.CENTER);
        expireLabel.setFont(new Font("Microsoft YaHei", Font.PLAIN, 12));
        expireLabel.setForeground(new Color(170, 170, 170));
        center.add(expireLabel);

        JLabel urlHint = new JLabel("作者: BaiJing", JLabel.CENTER);
        urlHint.setFont(new Font("Microsoft YaHei", Font.PLAIN, 11));
        urlHint.setForeground(new Color(100, 100, 100));
        center.add(urlHint);

        panel.add(center, BorderLayout.CENTER);

        JPanel btnPanel = new JPanel();
        btnPanel.setOpaque(false);
        JButton activateBtn = new JButton("激活卡密") {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                if (getModel().isPressed()) {
                    g2.setColor(new Color(2, 132, 199));
                } else if (getModel().isRollover()) {
                    g2.setColor(new Color(14, 165, 233));
                } else {
                    g2.setColor(new Color(56, 189, 248));
                }
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 10, 10);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        activateBtn.setFont(new Font("Microsoft YaHei", Font.BOLD, 14));
        activateBtn.setForeground(Color.WHITE);
        activateBtn.setFocusPainted(false);
        activateBtn.setBorderPainted(false);
        activateBtn.setContentAreaFilled(false);
        activateBtn.setPreferredSize(new Dimension(160, 40));
        activateBtn.setCursor(new Cursor(Cursor.HAND_CURSOR));

        activateBtn.addActionListener(e -> {
            String key = keyField.getText().trim();
            if (key.isEmpty()) {
                statusLabel.setText("请输入卡密");
                statusLabel.setForeground(new Color(239, 68, 68));
                return;
            }
            if (!activateBtn.isEnabled()) return;
            statusLabel.setText("正在验证，请稍候...");
            statusLabel.setForeground(Color.ORANGE);
            activateBtn.setEnabled(false);
            keyField.setEnabled(false);

            new Thread(() -> {
                final String[] errHolder = new String[1];
                try {
                    errHolder[0] = LicenseManager.activate(key);
                } catch (Throwable t) {
                    DebugLogger.err("Swing activate thread crashed", t);
                    errHolder[0] = "Network error: " + t.getClass().getSimpleName();
                }
                SwingUtilities.invokeLater(() -> {
                    try {
                        String err = errHolder[0];
                        activateBtn.setEnabled(true);
                        keyField.setEnabled(true);
                        if (err == null) {
                            String info = buildExpireInfo();
                            statusLabel.setText("激活成功！" + info);
                            statusLabel.setForeground(new Color(34, 197, 94));
                            expireLabel.setText("");
                            Timer timer = new Timer(1200, ev -> {
                                latch.countDown();
                                frame.dispose();
                            });
                            timer.setRepeats(false);
                            timer.start();
                        } else {
                            statusLabel.setText("激活失败: " + translateError(err));
                            statusLabel.setForeground(new Color(239, 68, 68));
                            if (err != null && (err.contains("expired") || err.contains("过期"))) {
                                expireLabel.setText("卡密已过期，请前往卡网购买新卡密");
                                expireLabel.setForeground(new Color(239, 68, 68));
                            }
                        }
                    } catch (Throwable t) {
                        DebugLogger.err("Swing activate callback crashed", t);
                    }
                });
            }, "VB-SwingActivate").start();
        });

        keyField.addActionListener(e -> activateBtn.doClick());
        btnPanel.add(activateBtn);
        panel.add(btnPanel, BorderLayout.SOUTH);

        frame.add(panel);
        frame.setVisible(true);
        keyField.requestFocusInWindow();
    }

    private static String buildExpireInfo() {
        String expire = LicenseManager.getExpireTime();
        if (expire == null || expire.isEmpty()) return "";
        try {
            String t = expire.replace(" ", "T");
            java.time.LocalDateTime exp = java.time.LocalDateTime.parse(t);
            java.time.LocalDateTime now = java.time.LocalDateTime.now();
            long days = java.time.temporal.ChronoUnit.DAYS.between(now, exp);
            long hours = java.time.temporal.ChronoUnit.HOURS.between(now, exp);
            if (days < 0) days = 0;
            if (hours < 0) hours = 0;
            String dateStr = expire.replace("T", " ");
            if (days > 0) {
                return "剩余 " + days + " 天 (到期: " + dateStr + ")";
            } else if (hours > 0) {
                return "剩余 " + hours + " 小时 (到期: " + dateStr + ")";
            } else {
                return "即将到期 (" + dateStr + ")";
            }
        } catch (Exception e) {
            return "";
        }
    }

    private static String translateError(String err) {
        if (err == null) return "";
        switch (err) {
            case "Invalid key": return "卡密不存在";
            case "Key disabled": return "卡密已被禁用";
            case "Key expired": return "卡密已过期";
            case "HWID mismatch": return "设备不匹配（请勿换机使用）";
            case "Client hash mismatch": return "客户端文件被篡改";
            case "Decryption error": return "通信加密异常";
            default:
                if (err.startsWith("Network error")) return "网络连接失败";
                return err;
        }
    }
}
