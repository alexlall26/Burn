package burn;

import java.awt.*;
import java.nio.file.Path;
import javax.swing.*;

public final class BurnApp {
    static JTabbedPane createTabs(ModelBundle model) {
        BurnStyle.install();
        var tabs = new JTabbedPane();
        var prediction = new PredictionPanel(model);
        var comparison = new ComparisonPanel(new ProfileMatcher(model), model.trainingReferences().schema());
        var plan = new LifestylePanel(model);
        tabs.addTab("Prediction", prediction);
        tabs.addTab("Compare Profiles", comparison);
        tabs.addTab("Lifestyle Plan", plan);
        Runnable updateLabels = () -> {
            for (int i=0;i<tabs.getTabCount();i++) {
                var label = (JLabel)tabs.getTabComponentAt(i);
                label.setForeground(i == tabs.getSelectedIndex() ? Color.WHITE : Color.BLACK);
            }
        };
        for (int i=0;i<tabs.getTabCount();i++) tabs.setTabComponentAt(i,new JLabel(tabs.getTitleAt(i)));
        updateLabels.run();
        tabs.setEnabledAt(2, false);
        tabs.setEnabledAt(1, false);
        prediction.addPropertyChangeListener("predictionSession", event -> {
            var session = (PredictionSession)event.getNewValue();
            comparison.setSession(session);
            plan.setSession(session);
            tabs.setEnabledAt(2, session != null);
            tabs.setEnabledAt(1, session != null);
            if (session == null) tabs.setSelectedIndex(0);
        });
        tabs.addChangeListener(event -> {
            updateLabels.run();
            if (tabs.getSelectedComponent() == comparison) comparison.showMatches();
        });
        return tabs;
    }

    public static void main(String[] args) {
        Path file = args.length == 0 ? Path.of("Burn.burn") : Path.of(args[0]);
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("Burn");
            frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            var status = new JLabel("Loading the Burn model…", SwingConstants.CENTER);
            frame.add(status);
            var screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
            frame.setSize(Math.min(1120,screen.width), Math.min(800,screen.height));
            frame.setLocationRelativeTo(null);
            frame.setVisible(true);
            new SwingModelLoader(file, model -> {
                var tabs = createTabs(model);
                var content = new JPanel(new BorderLayout());
                content.add(BurnStyle.masthead(),BorderLayout.NORTH);
                content.add(tabs);
                frame.setContentPane(content);
                frame.revalidate();
                frame.repaint();
            }, error -> {
                status.setText("Could not open the Burn model.");
                JOptionPane.showMessageDialog(frame, file + "\n" + error.getMessage(),
                        "Model loading failed", JOptionPane.ERROR_MESSAGE);
            }).execute();
        });
    }
}
