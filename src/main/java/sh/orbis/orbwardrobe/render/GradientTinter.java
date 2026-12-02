package sh.orbis.orbwardrobe.render;

import java.awt.image.BufferedImage;

public final class GradientTinter {
    private GradientTinter() {}

    public static BufferedImage apply(BufferedImage greyscale, BufferedImage gradientLut) {
        if (greyscale == null) throw new IllegalArgumentException("greyscale image is null");
        if (gradientLut == null) return copyToArgb(greyscale);

        int width = greyscale.getWidth();
        int height = greyscale.getHeight();
        int lutMaxX = gradientLut.getWidth() - 1;
        int[] lut = new int[256];

        for (int i = 0; i < 256; i++) {
            int sx = lutMaxX == 255 ? i : Math.min(lutMaxX, (i * lutMaxX + 127) / 255);
            lut[i] = gradientLut.getRGB(sx, 0) & 0x00FFFFFF;
        }

        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int argb = greyscale.getRGB(x, y);
                int a = (argb >>> 24) & 0xFF;

                if (a == 0) {
                    out.setRGB(x, y, 0);
                    continue;
                }

                int r = (argb >>> 16) & 0xFF;
                int g = (argb >>> 8) & 0xFF;
                int b = argb & 0xFF;

                if (r == g && g == b) {
                    out.setRGB(x, y, (a << 24) | lut[r]);
                } else {
                    out.setRGB(x, y, argb);
                }
            }
        }

        return out;
    }

    public static BufferedImage copyToArgb(BufferedImage src) {
        if (src.getType() == BufferedImage.TYPE_INT_ARGB) return src;

        BufferedImage out =
                new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);

        for (int y = 0; y < src.getHeight(); y++) {
            for (int x = 0; x < src.getWidth(); x++) {
                out.setRGB(x, y, src.getRGB(x, y));
            }
        }

        return out;
    }
}
