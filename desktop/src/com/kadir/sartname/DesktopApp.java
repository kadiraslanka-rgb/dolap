package com.kadir.sartname;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.prefs.Preferences;

/** Şartname Karşılaştır — Windows masaüstü sürümü (Android sürümüyle aynı motor). */
public class DesktopApp extends JFrame {

    private static final String[] MODELS = {"gemini-3.5-flash", "gemini-2.5-pro", "gemini-2.5-flash", "gemini-3-flash-preview"};
    private static final String[] MODEL_LABELS = {"Gemini 3.5 Flash (önerilen, hızlı)", "Gemini 2.5 Pro (daha dikkatli, yavaş)", "Gemini 2.5 Flash", "Gemini 3 Flash (önizleme)"};
    private static final Color NAVY = new Color(0x1F3A5F), BLUE = new Color(0x1F4E9E), GREEN = new Color(0x2E7D32),
            BG = new Color(0xF3F5F9), GREY = new Color(0x55606E), RED = new Color(0xC62828);

    private final Preferences prefs = Preferences.userNodeForPackage(DesktopApp.class);
    private File targetFile, refFile, lastDir;
    private byte[] result;
    private String resultName;
    private volatile boolean busy;

    private JLabel targetLabel, refLabel, status, keyInfo;
    private JButton runBtn, downloadBtn;
    private JProgressBar progress;
    private JTextArea summary;
    private JScrollPane summaryScroll;

    public static void main(String[] args) {
        try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); } catch (Exception ignored) { }
        SwingUtilities.invokeLater(() -> new DesktopApp().setVisible(true));
    }

    DesktopApp() {
        super("Şartname Karşılaştır");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(720, 820);
        setMinimumSize(new Dimension(560, 640));
        setLocationRelativeTo(null);
        try { setIconImage(Toolkit.getDefaultToolkit().getImage(DesktopApp.class.getResource("/icon.png"))); } catch (Exception ignored) { }
        String ld = prefs.get("lastDir", "");
        if (!ld.isEmpty() && new File(ld).isDirectory()) lastDir = new File(ld);

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(BG);

        // üst bar
        JPanel bar = new JPanel(new BorderLayout());
        bar.setBackground(NAVY);
        bar.setBorder(new EmptyBorder(14, 20, 14, 14));
        JLabel title = new JLabel("Şartname Karşılaştır");
        title.setForeground(Color.WHITE);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 22f));
        bar.add(title, BorderLayout.WEST);
        JButton settings = new JButton("⚙ Ayarlar");
        settings.setFocusPainted(false);
        settings.addActionListener(e -> showSettings());
        bar.add(settings, BorderLayout.EAST);
        root.add(bar, BorderLayout.NORTH);

        JPanel col = new JPanel();
        col.setLayout(new BoxLayout(col, BoxLayout.Y_AXIS));
        col.setBackground(BG);
        col.setBorder(new EmptyBorder(18, 20, 20, 20));

        targetLabel = card(col, "1", "İçinde düzenleme yapılacak dosya", "Ör. müteahhitten gelen şartname", NAVY, true);
        col.add(Box.createVerticalStrut(12));
        refLabel = card(col, "2", "Örnek alınacak dosya", "Ör. MEKA şartnamesi", BLUE, false);
        col.add(Box.createVerticalStrut(10));

        JLabel legend = new JLabel("<html><div style='width:520px;color:#55606E'>Sonuç: ortak ifadeler <b>siyah</b> kalır, örnekte daha iyi olan yerlerde "
                + "<font color='#C62828'><b><s>eski ifade</s></b></font> ve yanına <font color='#1F4E9E'><b>örnekten gelen</b></font> yazılır; "
                + "eksik maddeler <font color='#1F4E9E'><b>mavi</b></font> eklenir.</div></html>");
        legend.setAlignmentX(LEFT_ALIGNMENT);
        col.add(legend);
        col.add(Box.createVerticalStrut(8));

        keyInfo = new JLabel();
        keyInfo.setAlignmentX(LEFT_ALIGNMENT);
        keyInfo.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        keyInfo.addMouseListener(new MouseAdapter() { @Override public void mouseClicked(MouseEvent e) { showSettings(); } });
        col.add(keyInfo);
        refreshKeyInfo();
        col.add(Box.createVerticalStrut(12));

        runBtn = bigButton("İŞLEMİ YAP", BLUE);
        runBtn.addActionListener(e -> start());
        col.add(runBtn);
        col.add(Box.createVerticalStrut(12));

        progress = new JProgressBar();
        progress.setIndeterminate(true);
        progress.setVisible(false);
        progress.setAlignmentX(LEFT_ALIGNMENT);
        progress.setMaximumSize(new Dimension(Integer.MAX_VALUE, 8));
        col.add(progress);

        status = new JLabel(" ");
        status.setForeground(NAVY);
        status.setFont(status.getFont().deriveFont(14f));
        status.setAlignmentX(LEFT_ALIGNMENT);
        status.setBorder(new EmptyBorder(8, 2, 8, 2));
        col.add(status);

        downloadBtn = bigButton("✔ HAZIR — KAYDET", GREEN);
        downloadBtn.setVisible(false);
        downloadBtn.addActionListener(e -> download());
        col.add(downloadBtn);
        col.add(Box.createVerticalStrut(12));

        summary = new JTextArea();
        summary.setEditable(false);
        summary.setLineWrap(true);
        summary.setWrapStyleWord(true);
        summary.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
        summary.setBorder(new EmptyBorder(10, 12, 10, 12));
        summaryScroll = new JScrollPane(summary);
        summaryScroll.setAlignmentX(LEFT_ALIGNMENT);
        summaryScroll.setPreferredSize(new Dimension(600, 200));
        summaryScroll.setVisible(false);
        col.add(summaryScroll);

        JScrollPane sp = new JScrollPane(col);
        sp.setBorder(null);
        sp.getVerticalScrollBar().setUnitIncrement(16);
        root.add(sp, BorderLayout.CENTER);
        setContentPane(root);

        if (keys().isEmpty()) status.setText("Başlamadan önce ⚙ Ayarlar'dan ücretsiz Gemini API anahtarını girin.");
    }

    private JLabel card(JPanel parent, String num, String head, String hint, Color badgeColor, boolean target) {
        JPanel card = new JPanel(new BorderLayout(14, 0));
        card.setBackground(Color.WHITE);
        card.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(new Color(0xDDE3EC), 1, true), new EmptyBorder(14, 14, 14, 14)));
        card.setAlignmentX(LEFT_ALIGNMENT);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 90));
        card.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        JLabel badge = new JLabel(num, SwingConstants.CENTER) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(badgeColor);
                g2.fillOval(0, 0, getWidth() - 1, getHeight() - 1);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        badge.setForeground(Color.WHITE);
        badge.setFont(badge.getFont().deriveFont(Font.BOLD, 18f));
        badge.setPreferredSize(new Dimension(44, 44));
        JPanel badgeBox = new JPanel(new GridBagLayout());
        badgeBox.setOpaque(false);
        badgeBox.add(badge);
        card.add(badgeBox, BorderLayout.WEST);

        JPanel texts = new JPanel(new GridLayout(2, 1));
        texts.setOpaque(false);
        JLabel h = new JLabel(head);
        h.setFont(h.getFont().deriveFont(Font.BOLD, 16f));
        h.setForeground(NAVY);
        texts.add(h);
        JLabel sel = new JLabel("📂 Dosya seçmek için tıklayın  ·  " + hint);
        sel.setForeground(new Color(0x7A8594));
        texts.add(sel);
        card.add(texts, BorderLayout.CENTER);

        card.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { pick(target); }
        });
        parent.add(card);
        return sel;
    }

    private JButton bigButton(String text, Color color) {
        JButton b = new JButton(text);
        b.setFont(b.getFont().deriveFont(Font.BOLD, 17f));
        b.setForeground(Color.WHITE);
        b.setBackground(color);
        b.setOpaque(true);
        b.setContentAreaFilled(true);
        b.setBorderPainted(false);
        b.setFocusPainted(false);
        b.setAlignmentX(LEFT_ALIGNMENT);
        b.setMaximumSize(new Dimension(Integer.MAX_VALUE, 54));
        b.setPreferredSize(new Dimension(600, 54));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setUI(new javax.swing.plaf.basic.BasicButtonUI());
        return b;
    }

    // ------------------------------------------------------------------ dosya seçimi

    private void pick(boolean target) {
        if (busy) return;
        JFileChooser fc = new JFileChooser(lastDir);
        fc.setDialogTitle(target ? "İçinde düzenleme yapılacak dosya" : "Örnek alınacak dosya");
        fc.setFileFilter(new FileNameExtensionFilter("Word dosyası (*.docx, *.doc)", "docx", "doc"));
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File f = fc.getSelectedFile();
        lastDir = f.getParentFile();
        if (lastDir != null) prefs.put("lastDir", lastDir.getAbsolutePath());
        if (target) { targetFile = f; targetLabel.setText("✅ " + f.getName()); targetLabel.setForeground(GREEN); }
        else { refFile = f; refLabel.setText("✅ " + f.getName()); refLabel.setForeground(GREEN); }
        resetResult();
    }

    // ------------------------------------------------------------------ işlem

    private void resetResult() {
        result = null;
        downloadBtn.setVisible(false);
        summaryScroll.setVisible(false);
        status.setText(" ");
        revalidate();
    }

    private void start() {
        if (busy) return;
        if (targetFile == null) { msg("Önce düzenleme yapılacak dosyayı seçin"); return; }
        if (refFile == null) { msg("Önce örnek alınacak dosyayı seçin"); return; }
        if (keys().isEmpty()) { showSettings(); return; }
        resetResult();
        busy = true;
        runBtn.setEnabled(false);
        progress.setVisible(true);
        final List<String> apiKeys = keys();
        final String model = model();
        new Thread(() -> {
            try {
                byte[] t = Files.readAllBytes(targetFile.toPath());
                byte[] r = Files.readAllBytes(refFile.toPath());
                Processor.Output out = Processor.run(t, targetFile.getName(), r, refFile.getName(), apiKeys, model,
                        m -> SwingUtilities.invokeLater(() -> status.setText("<html>" + esc(m).replace("\n", "<br>") + "</html>")));
                SwingUtilities.invokeLater(() -> done(out));
            } catch (Throwable e) {
                String m = e.getMessage() == null ? e.toString() : e.getMessage();
                SwingUtilities.invokeLater(() -> fail(m));
            }
        }, "isleme").start();
    }

    private static String esc(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }

    private void done(Processor.Output out) {
        busy = false;
        result = out.docx;
        resultName = out.fileName;
        progress.setVisible(false);
        runBtn.setEnabled(true);
        status.setText("Hazır: " + out.fileName);
        downloadBtn.setVisible(true);
        summary.setText(out.summary);
        summary.setCaretPosition(0);
        summaryScroll.setVisible(true);
        revalidate();
        repaint();
    }

    private void fail(String m) {
        busy = false;
        progress.setVisible(false);
        runBtn.setEnabled(true);
        status.setText(" ");
        JOptionPane.showMessageDialog(this, m, "İşlem yapılamadı", JOptionPane.ERROR_MESSAGE);
    }

    // ------------------------------------------------------------------ kaydetme

    private void download() {
        if (result == null) return;
        File dir = targetFile != null && targetFile.getParentFile() != null ? targetFile.getParentFile() : lastDir;
        JFileChooser fc = new JFileChooser(dir);
        fc.setDialogTitle("Düzenlenmiş dosyayı kaydet");
        fc.setSelectedFile(new File(dir, resultName));
        fc.setFileFilter(new FileNameExtensionFilter("Word dosyası (*.docx)", "docx"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File f = fc.getSelectedFile();
        if (!f.getName().toLowerCase().endsWith(".docx")) f = new File(f.getParentFile(), f.getName() + ".docx");
        if (f.exists() && JOptionPane.showConfirmDialog(this, f.getName() + " zaten var. Üzerine yazılsın mı?", "Kaydet",
                JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        try {
            Files.write(f.toPath(), result);
            int a = JOptionPane.showOptionDialog(this, f.getName() + "\n\n" + f.getParent() + " klasörüne kaydedildi.", "Kaydedildi",
                    JOptionPane.DEFAULT_OPTION, JOptionPane.INFORMATION_MESSAGE, null, new String[]{"Aç", "Klasörü aç", "Kapat"}, "Aç");
            if (a == 0) Desktop.getDesktop().open(f);
            else if (a == 1) Desktop.getDesktop().open(f.getParentFile());
        } catch (Exception e) {
            msg("Kaydedilemedi: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ ayarlar

    private List<String> keys() {
        List<String> l = new ArrayList<>();
        for (String k : prefs.get("keys", "").split("[\\s,;]+")) if (k.trim().length() > 10 && !l.contains(k.trim())) l.add(k.trim());
        return l;
    }

    private String model() { return prefs.get("model", MODELS[0]); }

    private void refreshKeyInfo() {
        int n = keys().size();
        keyInfo.setText(n == 0 ? "🔑 API anahtarı girilmemiş — tıklayın"
                : "🔑 " + n + " API anahtarı kayıtlı  ·  Model: " + model() + "  ·  değiştirmek için tıklayın");
        keyInfo.setForeground(n == 0 ? RED : GREY);
    }

    private void showSettings() {
        JPanel box = new JPanel();
        box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));
        JEditorPane info = new JEditorPane("text/html", "<html><body style='font-family:sans-serif;font-size:11pt;width:420px'>"
                + "Ücretsiz Gemini API anahtarını <a href='https://aistudio.google.com/apikey'>aistudio.google.com/apikey</a> "
                + "adresinden Google hesabınızla alıp aşağıya yapıştırın.<br><small>Not: Ücretsiz katmanda gönderilen metinler Google tarafından ürün geliştirme için kullanılabilir.</small></body></html>");
        info.setEditable(false);
        info.setOpaque(false);
        info.addHyperlinkListener(e -> {
            if (e.getEventType() == javax.swing.event.HyperlinkEvent.EventType.ACTIVATED) {
                try { Desktop.getDesktop().browse(e.getURL().toURI()); } catch (Exception ignored) { }
            }
        });
        info.setAlignmentX(LEFT_ALIGNMENT);
        box.add(info);
        box.add(Box.createVerticalStrut(8));
        JLabel kl = new JLabel("<html><div style='width:420px'>API anahtarları — her satıra bir tane. Birinin kotası dolunca otomatik olarak sıradakine geçilir.</div></html>");
        kl.setAlignmentX(LEFT_ALIGNMENT);
        box.add(kl);
        JTextArea k = new JTextArea(String.join("\n", keys()), 4, 40);
        k.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JScrollPane ks = new JScrollPane(k);
        ks.setAlignmentX(LEFT_ALIGNMENT);
        box.add(ks);
        box.add(Box.createVerticalStrut(10));
        JLabel ml = new JLabel("Model");
        ml.setAlignmentX(LEFT_ALIGNMENT);
        box.add(ml);
        JComboBox<String> cb = new JComboBox<>(MODEL_LABELS);
        for (int i = 0; i < MODELS.length; i++) if (MODELS[i].equals(model())) cb.setSelectedIndex(i);
        cb.setAlignmentX(LEFT_ALIGNMENT);
        box.add(cb);

        int r = JOptionPane.showConfirmDialog(this, box, "Ayarlar", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (r != JOptionPane.OK_OPTION) return;
        prefs.put("keys", k.getText().trim());
        prefs.put("model", MODELS[cb.getSelectedIndex()]);
        refreshKeyInfo();
        if (!keys().isEmpty() && !busy) status.setText(" ");
        msg(keys().size() + " anahtar kaydedildi");
    }

    private void msg(String s) { JOptionPane.showMessageDialog(this, s); }
}
