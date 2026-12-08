package burn;

import java.awt.*;
import java.nio.file.Path;
import javax.swing.*;

public final class BurnApp {
    public static void main(String[] args) {
        Path file = args.length == 0 ? Path.of("Burn.burn") : Path.of(args[0]);
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("Burn");
            frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            var status = new JLabel("Loading the Burn model…", SwingConstants.CENTER);
            frame.add(status);
            frame.setSize(960, 680);
            frame.setLocationRelativeTo(null);
            frame.setVisible(true);
            new SwingModelLoader(file, model -> {
                frame.setContentPane(new PredictionPanel(model));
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
