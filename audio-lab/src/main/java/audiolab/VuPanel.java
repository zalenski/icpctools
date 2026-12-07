package audiolab;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Point2D;
import java.awt.RadialGradientPaint;

import javax.swing.JComponent;
import javax.swing.Timer;

/**
 * Stereo VU face. The audio thread has already stored levels in {@link VuMeter}.
 * This timer, about 60 frames a second, moves the needles and paints them.
 * The face is one cream, warm-white window across the top of the player:
 * L and R sit side by side, the scale runs from -20 to +3, red from 0 upward,
 * and each channel has a thin needle and a small lamp. No brand mark.
 */
public final class VuPanel extends JComponent {
    public static final int FRAME_MILLIS = 16;
    /** How long a lamp stays lit after a hot block, so a single peak is visible. */
    public static final double LAMP_HOLD_SECONDS = 1.0;
    /** Width of one meter face divided by its height. Kept while the window is resized. */
    public static final double MOVEMENT_ASPECT = 1.45;
    /** Scale, needles, labels, and lamps stay this fraction of the width in from each side. */
    public static final double EDGE_INSET_FRACTION = 0.03;
    /** Design width before the window has been laid out. */
    public static final int DESIGN_WIDTH = 720;

    private static final int MIN_HEIGHT = 156;
    private static final int MAX_HEIGHT = 280;
    private static final long HOLD_NANOS = (long) (LAMP_HOLD_SECONDS * 1_000_000_000.0);
    private static final double PLUS_3 = Math.pow(10.0, 3.0 / 20.0);
    private static final double ARC_LEFT = Math.toRadians(160.0);
    private static final double ARC_RIGHT = Math.toRadians(20.0);
    private static final int[] MARKS = {-20, -10, -7, -5, -3, -2, -1, 0, 1, 2, 3};

    private static final Color CREAM_TOP = new Color(255, 253, 248);
    private static final Color CREAM_BOTTOM = new Color(244, 236, 222);
    private static final Color BEZEL = new Color(120, 104, 88);
    private static final Color INK = new Color(28, 18, 12);
    private static final Color RED = new Color(176, 32, 28);
    private static final Color PIVOT = new Color(168, 126, 58);
    private static final Color LAMP_OFF = new Color(86, 48, 40);
    private static final Color LAMP_ON = new Color(255, 64, 40);

    private final VuMeter meter;
    private final VuNeedle left = new VuNeedle();
    private final VuNeedle right = new VuNeedle();
    private Timer timer;
    private long leftUntil;
    private long rightUntil;
    private boolean leftOn;
    private boolean rightOn;

    public VuPanel(VuMeter meter) {
        if (meter == null) {
            throw new IllegalArgumentException("meter");
        }
        this.meter = meter;
        setOpaque(true);
        setBackground(CREAM_TOP);
    }

    /**
     * Height of the full-width panel for a window content width.
     * Each face keeps {@link #MOVEMENT_ASPECT}; past {@code MAX_HEIGHT} the faces stop growing.
     */
    public static int heightForWidth(int width) {
        if (width < 2) {
            throw new IllegalArgumentException("width");
        }
        int inset = edgeInset(width);
        int gap = 36;
        int faceWidth = (width - (inset * 2) - gap) / 2;
        if (faceWidth < 80) {
            faceWidth = 80;
        }
        int faceHeight = (int) Math.round(faceWidth / MOVEMENT_ASPECT);
        int height = faceHeight + 36;
        if (height < MIN_HEIGHT) {
            height = MIN_HEIGHT;
        }
        if (height > MAX_HEIGHT) {
            height = MAX_HEIGHT;
        }
        return height;
    }

    @Override
    public Dimension getPreferredSize() {
        int width = laidOutWidth();
        return new Dimension(width, heightForWidth(width));
    }

    @Override
    public Dimension getMaximumSize() {
        return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
    }

    @Override
    public Dimension getMinimumSize() {
        return new Dimension(320, MIN_HEIGHT);
    }

    private int laidOutWidth() {
        if (getParent() != null && getParent().getWidth() > 1) {
            java.awt.Insets insets = getParent().getInsets();
            int width = getParent().getWidth() - insets.left - insets.right;
            if (width > 1) {
                return width;
            }
        }
        if (getWidth() > 1) {
            return getWidth();
        }
        return DESIGN_WIDTH;
    }

    public void stop() {
        if (timer != null) {
            timer.stop();
        }
    }

    @Override
    public void addNotify() {
        super.addNotify();
        if (timer == null) {
            timer = new Timer(FRAME_MILLIS, event -> {
                tick();
            });
            timer.start();
        }
    }

    @Override
    public void removeNotify() {
        stop();
        timer = null;
        super.removeNotify();
    }

    private void tick() {
        double dt = FRAME_MILLIS / 1000.0;
        float leftRms = meter.rms(0);
        float rightRms = meter.rms(1);
        left.step(VuMeter.deflection(leftRms), dt);
        right.step(VuMeter.deflection(rightRms), dt);
        long now = System.nanoTime();
        if (VuMeter.peakLed(leftRms, meter.peak(0))) {
            leftUntil = now + HOLD_NANOS;
        }
        if (VuMeter.peakLed(rightRms, meter.peak(1))) {
            rightUntil = now + HOLD_NANOS;
        }
        leftOn = now < leftUntil;
        rightOn = now < rightUntil;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            paintFace(g, getWidth(), getHeight(), left.position(), right.position(), leftOn, rightOn);
        } finally {
            g.dispose();
        }
    }

    /**
     * Draws the face at the given needle deflections ({@code 1} is 0 VU).
     * Used by the component and by a headless snapshot.
     */
    public static void paintFace(
            Graphics2D g,
            int width,
            int height,
            double leftDeflection,
            double rightDeflection,
            boolean leftLamp,
            boolean rightLamp) {
        if (g == null) {
            throw new IllegalArgumentException("graphics");
        }
        if (width < 2 || height < 2) {
            throw new IllegalArgumentException("size");
        }
        g.setPaint(new GradientPaint(0f, 0f, CREAM_TOP, 0f, height, CREAM_BOTTOM));
        g.fillRect(0, 0, width, height);
        float glowRadius = Math.max(width, height) * 0.55f;
        g.setPaint(new RadialGradientPaint(
                new Point2D.Float(width * 0.5f, height * 0.35f),
                glowRadius,
                new float[] {0f, 1f},
                new Color[] {new Color(255, 255, 252, 230), new Color(255, 250, 242, 0)}));
        g.fillRect(0, 0, width, height);
        g.setColor(new Color(255, 255, 255, 150));
        g.fillRect(0, 0, width, Math.max(2, height / 18));
        g.setColor(BEZEL);
        g.setStroke(new BasicStroke(1f));
        g.drawLine(0, height - 1, width, height - 1);

        int edge = edgeInset(width);
        int gap = 36;
        int availableWidth = width - gap;
        int availableHeight = height - 28;
        if (availableWidth < 2) {
            availableWidth = 2;
        }
        if (availableHeight < 2) {
            availableHeight = 2;
        }
        int movementWidth = availableWidth / 2;
        int movementHeight = availableHeight;
        int aspectWidth = (int) Math.round(movementHeight * MOVEMENT_ASPECT);
        if (movementWidth > aspectWidth) {
            movementWidth = aspectWidth;
        }
        for (int pass = 0; pass < 4; pass++) {
            int pair = (movementWidth * 2) + gap;
            int origin = (width - pair) / 2;
            int radius = radiusFor(movementWidth, movementHeight);
            int reach = outerReach(radius);
            int half = movementWidth / 2;
            int lampRight = origin + movementWidth + gap + half + reach;
            int lampLeft = origin + half - reach;
            int overflow = lampRight - (width - edge);
            int overflowLeft = edge - lampLeft;
            if (overflowLeft > overflow) {
                overflow = overflowLeft;
            }
            if (overflow <= 0) {
                break;
            }
            movementWidth -= overflow;
            if (movementWidth < 40) {
                movementWidth = 40;
                break;
            }
        }
        int aspectHeight = (int) Math.round(movementWidth / MOVEMENT_ASPECT);
        if (movementHeight > aspectHeight) {
            movementHeight = aspectHeight;
        }
        int pairWidth = (movementWidth * 2) + gap;
        int x0 = (width - pairWidth) / 2;
        int y0 = (height - movementHeight) / 2;
        if (y0 < 8) {
            y0 = 8;
        }
        paintMovement(g, x0, y0, movementWidth, movementHeight, leftDeflection, leftLamp, "L");
        paintMovement(g, x0 + movementWidth + gap, y0, movementWidth, movementHeight, rightDeflection, rightLamp, "R");
    }

    private static void paintMovement(
            Graphics2D g,
            int x,
            int y,
            int width,
            int height,
            double deflection,
            boolean lamp,
            String name) {
        int cx = x + (width / 2);
        int pivotY = y + height - Math.max(16, height / 8);
        int radius = Math.min(width / 2 - 8, pivotY - y - 4);
        if (radius < 20) {
            radius = 20;
        }
        g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(INK);
        drawArc(g, cx, pivotY, radius, 0.0, 1.0);
        g.setColor(RED);
        g.setStroke(new BasicStroke(3.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        drawArc(g, cx, pivotY, radius, 1.0, PLUS_3);

        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, Math.max(9, radius / 11)));
        for (int i = 0; i < MARKS.length; i++) {
            int mark = MARKS[i];
            double linear = Math.pow(10.0, mark / 20.0);
            boolean hot = mark >= 0;
            if (hot) {
                g.setColor(RED);
            } else {
                g.setColor(INK);
            }
            double angle = angleFor(linear);
            int tick = radius / 10;
            if (tick < 5) {
                tick = 5;
            }
            int x0 = (int) Math.round(cx + (Math.cos(angle) * (radius - tick)));
            int y0 = (int) Math.round(pivotY - (Math.sin(angle) * (radius - tick)));
            int x1 = (int) Math.round(cx + (Math.cos(angle) * radius));
            int y1 = (int) Math.round(pivotY - (Math.sin(angle) * radius));
            g.setStroke(new BasicStroke(1.4f));
            g.drawLine(x0, y0, x1, y1);
            if (mark == -2 || mark == 2) {
                continue;
            }
            String label = Integer.toString(mark);
            if (mark > 0) {
                label = "+" + label;
            }
            int labelRadius = radius + (radius / 7) + 8;
            int lx = (int) Math.round(cx + (Math.cos(angle) * labelRadius));
            int ly = (int) Math.round(pivotY - (Math.sin(angle) * labelRadius));
            int textWidth = g.getFontMetrics().stringWidth(label);
            int textHeight = g.getFontMetrics().getAscent();
            g.drawString(label, lx - (textWidth / 2), ly + (textHeight / 3));
        }

        double needleAngle = angleFor(deflection);
        int tip = radius - (radius / 12);
        int xTip = (int) Math.round(cx + (Math.cos(needleAngle) * tip));
        int yTip = (int) Math.round(pivotY - (Math.sin(needleAngle) * tip));
        int tail = radius / 9;
        int xTail = (int) Math.round(cx - (Math.cos(needleAngle) * tail));
        int yTail = (int) Math.round(pivotY + (Math.sin(needleAngle) * tail));
        g.setColor(new Color(40, 24, 12, 70));
        g.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.drawLine(xTail + 1, yTail + 2, xTip + 1, yTip + 2);
        g.setColor(INK);
        g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.drawLine(xTail, yTail, xTip, yTip);
        g.setColor(PIVOT);
        int hub = Math.max(5, radius / 18);
        g.fillOval(cx - hub, pivotY - hub, hub * 2, hub * 2);
        g.setColor(INK);
        g.fillOval(cx - (hub / 2), pivotY - (hub / 2), hub, hub);

        int lampSize = Math.max(8, radius / 12);
        int lampX = cx + (int) Math.round(Math.cos(ARC_RIGHT) * (radius + lampSize)) + lampSize;
        int lampY = y + 2;
        if (lamp) {
            g.setColor(new Color(255, 90, 50, 90));
            g.fillOval(lampX - 3, lampY - 3, lampSize + 6, lampSize + 6);
            g.setColor(LAMP_ON);
        } else {
            g.setColor(LAMP_OFF);
        }
        g.fillOval(lampX, lampY, lampSize, lampSize);
        g.setColor(INK);
        g.setStroke(new BasicStroke(1f));
        g.drawOval(lampX, lampY, lampSize, lampSize);

        g.setFont(new Font(Font.SERIF, Font.BOLD, Math.max(13, radius / 7)));
        g.setColor(INK);
        int nameWidth = g.getFontMetrics().stringWidth(name);
        g.drawString(name, cx - (nameWidth / 2), pivotY + (hub * 2) + g.getFontMetrics().getAscent());
    }

    private static void drawArc(Graphics2D g, int cx, int pivotY, int radius, double fromLinear, double toLinear) {
        double start = angleFor(toLinear);
        double end = angleFor(fromLinear);
        int extent = (int) Math.round(Math.toDegrees(end - start));
        if (extent < 1) {
            extent = 1;
        }
        g.drawArc(cx - radius, pivotY - radius, radius * 2, radius * 2, (int) Math.round(Math.toDegrees(start)), extent);
    }

    /** Pixels kept clear on one side so the lamp and the +3 label stay off the bezel. */
    static int edgeInset(int width) {
        int edge = (int) Math.round(width * EDGE_INSET_FRACTION);
        if (edge < 1) {
            edge = 1;
        }
        return edge;
    }

    private static int radiusFor(int movementWidth, int movementHeight) {
        int pivotDrop = Math.max(16, movementHeight / 8);
        int radius = Math.min(movementWidth / 2 - 8, movementHeight - pivotDrop - 4);
        if (radius < 20) {
            radius = 20;
        }
        return radius;
    }

    /** Distance from a face centre to the lamp or the outer label, including its glow. */
    private static int outerReach(int radius) {
        int lampSize = Math.max(8, radius / 12);
        int lampReach = (int) Math.round(Math.cos(ARC_RIGHT) * (radius + lampSize)) + (lampSize * 2) + 4;
        int labelRadius = radius + (radius / 7) + 8;
        int font = Math.max(9, radius / 11);
        int labelReach = (int) Math.round(Math.cos(ARC_RIGHT) * labelRadius) + font + 6;
        if (lampReach > labelReach) {
            return lampReach;
        }
        return labelReach;
    }

    /** Math angle, 0 pointing right, increasing counter-clockwise. */
    static double angleFor(double deflection) {
        double linear = deflection;
        if (linear < 0.0) {
            linear = 0.0;
        }
        double limit = PLUS_3 * 1.04;
        if (linear > limit) {
            linear = limit;
        }
        double fraction = linear / PLUS_3;
        return ARC_LEFT + ((ARC_RIGHT - ARC_LEFT) * fraction);
    }
}
