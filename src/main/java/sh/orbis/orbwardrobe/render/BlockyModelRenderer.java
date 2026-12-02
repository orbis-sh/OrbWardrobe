package sh.orbis.orbwardrobe.render;

import sh.orbis.orbwardrobe.render.BlockyModel.BoneTransform;
import sh.orbis.orbwardrobe.render.BlockyModel.FaceLayout;
import sh.orbis.orbwardrobe.render.BlockyModel.Node;
import sh.orbis.orbwardrobe.render.BlockyModel.Quat;
import sh.orbis.orbwardrobe.render.BlockyModel.Shape;
import sh.orbis.orbwardrobe.render.BlockyModel.Vec3;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import javax.imageio.ImageIO;

public final class BlockyModelRenderer {
    public static final int DEFAULT_SIZE = 128;
    private static final int SUPERSAMPLE = 2;
    private static final double FRAME_FILL = 0.84;

    private static final Vec3 KEY_LIGHT = new Vec3(0.42, 0.72, 0.55).normalize();
    private static final Vec3 FILL_LIGHT = new Vec3(-0.55, 0.25, 0.35).normalize();

    private BlockyModelRenderer() {}

    private record Quad(
            Vec3 v0,
            Vec3 v1,
            Vec3 v2,
            Vec3 v3,
            double u0,
            double v0t,
            double u1,
            double v1t,
            double u2,
            double v2t,
            double u3,
            double v3t,
            Vec3 normal,
            boolean doubleSided,
            boolean fullbright) {}

    public static BufferedImage render(
            BlockyModel model,
            BufferedImage texture,
            Map<String, BoneTransform> skeleton,
            int size,
            float yawDegrees,
            float pitchDegrees) {
        if (model == null || texture == null || size <= 0) {
            return new BufferedImage(
                    Math.max(1, size), Math.max(1, size), BufferedImage.TYPE_INT_ARGB);
        }

        List<Quad> quads = new ArrayList<>();
        collectQuads(
                model.rootNodes(),
                Vec3.ZERO,
                Quat.IDENTITY,
                Vec3.ZERO,
                skeleton == null ? Map.of() : skeleton,
                quads);

        if (quads.isEmpty()) {
            return new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        }

        double yaw = Math.toRadians(yawDegrees);
        double pitch = Math.toRadians(pitchDegrees);
        double cy = Math.cos(yaw), sy = Math.sin(yaw);
        double cp = Math.cos(pitch), sp = Math.sin(pitch);

        List<Quad> viewQuads = new ArrayList<>(quads.size());
        double minX = Double.POSITIVE_INFINITY, maxX = Double.NEGATIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;

        for (Quad q : quads) {
            Vec3 p0 = toView(q.v0, cy, sy, cp, sp);
            Vec3 p1 = toView(q.v1, cy, sy, cp, sp);
            Vec3 p2 = toView(q.v2, cy, sy, cp, sp);
            Vec3 p3 = toView(q.v3, cy, sy, cp, sp);
            Vec3 n = toView(q.normal, cy, sy, cp, sp).normalize();

            for (Vec3 p : new Vec3[] {p0, p1, p2, p3}) {
                if (p.x() < minX) minX = p.x();
                if (p.x() > maxX) maxX = p.x();
                if (p.y() < minY) minY = p.y();
                if (p.y() > maxY) maxY = p.y();
            }
            viewQuads.add(
                    new Quad(
                            p0,
                            p1,
                            p2,
                            p3,
                            q.u0,
                            q.v0t,
                            q.u1,
                            q.v1t,
                            q.u2,
                            q.v2t,
                            q.u3,
                            q.v3t,
                            n,
                            q.doubleSided,
                            q.fullbright));
        }

        double spanX = Math.max(1e-4, maxX - minX);
        double spanY = Math.max(1e-4, maxY - minY);
        double centerX = (minX + maxX) * 0.5;
        double centerY = (minY + maxY) * 0.5;

        int ssSize = size * SUPERSAMPLE;
        double scale = (ssSize * FRAME_FILL) / Math.max(spanX, spanY);

        int texW = texture.getWidth();
        int texH = texture.getHeight();
        int[] texPixels = texture.getRGB(0, 0, texW, texH, null, 0, texW);

        int[] colorBuf = new int[ssSize * ssSize];
        double[] depthBuf = new double[ssSize * ssSize];
        Arrays.fill(depthBuf, Double.NEGATIVE_INFINITY);

        viewQuads.sort(
                (a, b) -> {
                    double za = (a.v0.z() + a.v1.z() + a.v2.z() + a.v3.z()) * 0.25;
                    double zb = (b.v0.z() + b.v1.z() + b.v2.z() + b.v3.z()) * 0.25;
                    return Double.compare(za, zb);
                });

        for (Quad q : viewQuads) {
            rasterizeQuad(
                    q, centerX, centerY, scale, ssSize, texPixels, texW, texH, colorBuf, depthBuf,
                    false);
        }

        for (Quad q : viewQuads) {
            rasterizeQuad(
                    q, centerX, centerY, scale, ssSize, texPixels, texW, texH, colorBuf, depthBuf,
                    true);
        }

        return downsamplePremultiplied(colorBuf, ssSize, size);
    }

    public static byte[] toPngBytes(BufferedImage image) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream(8192);
        ImageIO.write(image, "PNG", baos);
        return baos.toByteArray();
    }

    private static Vec3 toView(Vec3 v, double cy, double sy, double cp, double sp) {
        double x1 = v.x() * cy - v.z() * sy;
        double y1 = v.y();
        double z1 = v.x() * sy + v.z() * cy;

        double y2 = y1 * cp - z1 * sp;
        double z2 = y1 * sp + z1 * cp;
        return new Vec3(x1, y2, z2);
    }

    private static void collectQuads(
            List<Node> nodes,
            Vec3 parentPivot,
            Quat parentQuat,
            Vec3 parentOffset,
            Map<String, BoneTransform> skeleton,
            List<Quad> out) {
        for (Node node : nodes) {
            Shape shape = node.shape();
            Vec3 worldPivot;
            Quat worldQuat;
            Vec3 childBaseOffset;

            BoneTransform bone =
                    shape != null && shape.isPiece() && node.name() != null
                            ? skeleton.get(node.name())
                            : null;

            if (bone != null) {
                worldPivot = bone.worldPivot();
                worldQuat = bone.worldOrientation();
                childBaseOffset = bone.shapeOffset();
            } else {
                worldPivot = parentPivot.add(parentQuat.rotate(parentOffset.add(node.position())));
                worldQuat = parentQuat.mul(node.orientation()).normalized();
                childBaseOffset = shape != null ? shape.offset() : Vec3.ZERO;
            }

            if (shape != null && shape.visible()) {
                Vec3 shapeCenter = worldPivot.add(worldQuat.rotate(shape.offset()));
                if ("box".equals(shape.type())) {
                    emitBox(shape, shapeCenter, worldQuat, out);
                } else if ("quad".equals(shape.type())) {
                    emitQuad(shape, shapeCenter, worldQuat, out);
                }
            }

            collectQuads(node.children(), worldPivot, worldQuat, childBaseOffset, skeleton, out);
        }
    }

    private static void emitBox(Shape shape, Vec3 center, Quat quat, List<Quad> out) {
        double rawX = Math.abs(shape.size().x());
        double rawY = Math.abs(shape.size().y());
        double rawZ = Math.abs(shape.size().z());
        if (rawX == 0 && rawY == 0 && rawZ == 0) return;

        double hx = rawX * Math.abs(shape.stretch().x()) * 0.5;
        double hy = rawY * Math.abs(shape.stretch().y()) * 0.5;
        double hz = rawZ * Math.abs(shape.stretch().z()) * 0.5;
        boolean ds = shape.doubleSided();
        boolean fb = "fullbright".equalsIgnoreCase(shape.shadingMode());

        Map<String, FaceLayout> tl = shape.textureLayout();
        emitFaceIfPresent(
                tl.get("front"),
                rawX,
                rawY,
                new Vec3(-hx, hy, hz),
                new Vec3(hx, hy, hz),
                new Vec3(hx, -hy, hz),
                new Vec3(-hx, -hy, hz),
                new Vec3(0, 0, 1),
                center,
                quat,
                ds,
                fb,
                out);
        emitFaceIfPresent(
                tl.get("back"),
                rawX,
                rawY,
                new Vec3(hx, hy, -hz),
                new Vec3(-hx, hy, -hz),
                new Vec3(-hx, -hy, -hz),
                new Vec3(hx, -hy, -hz),
                new Vec3(0, 0, -1),
                center,
                quat,
                ds,
                fb,
                out);
        emitFaceIfPresent(
                tl.get("left"),
                rawZ,
                rawY,
                new Vec3(hx, hy, hz),
                new Vec3(hx, hy, -hz),
                new Vec3(hx, -hy, -hz),
                new Vec3(hx, -hy, hz),
                new Vec3(1, 0, 0),
                center,
                quat,
                ds,
                fb,
                out);
        emitFaceIfPresent(
                tl.get("right"),
                rawZ,
                rawY,
                new Vec3(-hx, hy, -hz),
                new Vec3(-hx, hy, hz),
                new Vec3(-hx, -hy, hz),
                new Vec3(-hx, -hy, -hz),
                new Vec3(-1, 0, 0),
                center,
                quat,
                ds,
                fb,
                out);
        emitFaceIfPresent(
                tl.get("top"),
                rawX,
                rawZ,
                new Vec3(-hx, hy, -hz),
                new Vec3(hx, hy, -hz),
                new Vec3(hx, hy, hz),
                new Vec3(-hx, hy, hz),
                new Vec3(0, 1, 0),
                center,
                quat,
                ds,
                fb,
                out);
        emitFaceIfPresent(
                tl.get("bottom"),
                rawX,
                rawZ,
                new Vec3(-hx, -hy, hz),
                new Vec3(hx, -hy, hz),
                new Vec3(hx, -hy, -hz),
                new Vec3(-hx, -hy, -hz),
                new Vec3(0, -1, 0),
                center,
                quat,
                ds,
                fb,
                out);
    }

    private static void emitQuad(Shape shape, Vec3 center, Quat quat, List<Quad> out) {
        FaceLayout layout = shape.textureLayout().get("front");
        if (layout == null) return;
        double rawW = Math.abs(shape.size().x());
        double rawH = Math.abs(shape.size().y());
        if (rawW == 0 || rawH == 0) return;

        double sx = Math.abs(shape.stretch().x());
        double sy = Math.abs(shape.stretch().y());
        double sz = Math.abs(shape.stretch().z());
        boolean ds = shape.doubleSided();
        boolean fb = "fullbright".equalsIgnoreCase(shape.shadingMode());

        String normal = shape.quadNormal() == null ? "+Z" : shape.quadNormal();
        Vec3 tl, tr, br, bl, n;

        switch (normal) {
            case "-Z" -> {
                double hw = rawW * sx * 0.5, hh = rawH * sy * 0.5;
                tl = new Vec3(hw, hh, 0);
                tr = new Vec3(-hw, hh, 0);
                br = new Vec3(-hw, -hh, 0);
                bl = new Vec3(hw, -hh, 0);
                n = new Vec3(0, 0, -1);
            }

            case "+X" -> {
                double hw = rawW * sz * 0.5, hh = rawH * sy * 0.5;
                tl = new Vec3(0, hh, hw);
                tr = new Vec3(0, hh, -hw);
                br = new Vec3(0, -hh, -hw);
                bl = new Vec3(0, -hh, hw);
                n = new Vec3(1, 0, 0);
            }

            case "-X" -> {
                double hw = rawW * sz * 0.5, hh = rawH * sy * 0.5;
                tl = new Vec3(0, hh, -hw);
                tr = new Vec3(0, hh, hw);
                br = new Vec3(0, -hh, hw);
                bl = new Vec3(0, -hh, -hw);
                n = new Vec3(-1, 0, 0);
            }

            case "+Y" -> {
                double hw = rawW * sx * 0.5, hh = rawH * sz * 0.5;
                tl = new Vec3(-hw, 0, -hh);
                tr = new Vec3(hw, 0, -hh);
                br = new Vec3(hw, 0, hh);
                bl = new Vec3(-hw, 0, hh);
                n = new Vec3(0, 1, 0);
            }

            case "-Y" -> {
                double hw = rawW * sx * 0.5, hh = rawH * sz * 0.5;
                tl = new Vec3(-hw, 0, hh);
                tr = new Vec3(hw, 0, hh);
                br = new Vec3(hw, 0, -hh);
                bl = new Vec3(-hw, 0, -hh);
                n = new Vec3(0, -1, 0);
            }

            default -> {
                double hw = rawW * sx * 0.5, hh = rawH * sy * 0.5;
                tl = new Vec3(-hw, hh, 0);
                tr = new Vec3(hw, hh, 0);
                br = new Vec3(hw, -hh, 0);
                bl = new Vec3(-hw, -hh, 0);
                n = new Vec3(0, 0, 1);
            }
        }

        emitFaceIfPresent(layout, rawW, rawH, tl, tr, br, bl, n, center, quat, ds, fb, out);
    }

    private static void emitFaceIfPresent(
            FaceLayout layout,
            double faceW,
            double faceH,
            Vec3 localTL,
            Vec3 localTR,
            Vec3 localBR,
            Vec3 localBL,
            Vec3 localNormal,
            Vec3 center,
            Quat quat,
            boolean doubleSided,
            boolean fullbright,
            List<Quad> out) {
        if (layout == null || faceW <= 0 || faceH <= 0) return;
        double[] uv0 = mapUv(layout, 0, 0);
        double[] uv1 = mapUv(layout, faceW, 0);
        double[] uv2 = mapUv(layout, faceW, faceH);
        double[] uv3 = mapUv(layout, 0, faceH);

        Vec3 w0 = center.add(quat.rotate(localTL));
        Vec3 w1 = center.add(quat.rotate(localTR));
        Vec3 w2 = center.add(quat.rotate(localBR));
        Vec3 w3 = center.add(quat.rotate(localBL));
        Vec3 wn = quat.rotate(localNormal).normalize();

        out.add(
                new Quad(
                        w0,
                        w1,
                        w2,
                        w3,
                        uv0[0],
                        uv0[1],
                        uv1[0],
                        uv1[1],
                        uv2[0],
                        uv2[1],
                        uv3[0],
                        uv3[1],
                        wn,
                        doubleSided,
                        fullbright));
    }

    static double[] mapUv(FaceLayout layout, double du, double dv) {
        double mx = layout.mirrorX() ? -du : du;
        double my = layout.mirrorY() ? -dv : dv;
        int angle = ((layout.angle() % 360) + 360) % 360;
        double rx, ry;
        switch (angle) {
            case 90 -> {
                rx = -my;
                ry = mx;
            }
            case 180 -> {
                rx = -mx;
                ry = -my;
            }
            case 270 -> {
                rx = my;
                ry = -mx;
            }
            default -> {
                rx = mx;
                ry = my;
            }
        }
        return new double[] {layout.offsetX() + rx, layout.offsetY() + ry};
    }

    private static void rasterizeQuad(
            Quad q,
            double centerX,
            double centerY,
            double scale,
            int bufSize,
            int[] texPixels,
            int texW,
            int texH,
            int[] colorBuf,
            double[] depthBuf,
            boolean translucentPass) {
        boolean facingCamera = q.normal.z() > 0;
        if (!facingCamera && !q.doubleSided) return;

        Vec3 shadingNormal = facingCamera ? q.normal : q.normal.scale(-1.0);
        double shade;
        if (q.fullbright) {
            shade = 1.0;
        } else {
            double key = Math.max(0.0, shadingNormal.dot(KEY_LIGHT));
            double fill = Math.max(0.0, shadingNormal.dot(FILL_LIGHT));
            double hemi = 0.5 + 0.5 * shadingNormal.y();
            shade = Math.min(1.08, 0.52 + 0.44 * key + 0.14 * fill + 0.08 * hemi);
        }

        double half = bufSize * 0.5;
        double sx0 = (q.v0.x() - centerX) * scale + half;
        double sy0 = half - (q.v0.y() - centerY) * scale;
        double sx1 = (q.v1.x() - centerX) * scale + half;
        double sy1 = half - (q.v1.y() - centerY) * scale;
        double sx2 = (q.v2.x() - centerX) * scale + half;
        double sy2 = half - (q.v2.y() - centerY) * scale;
        double sx3 = (q.v3.x() - centerX) * scale + half;
        double sy3 = half - (q.v3.y() - centerY) * scale;

        rasterizeTriangle(
                sx0,
                sy0,
                q.v0.z(),
                q.u0,
                q.v0t,
                sx1,
                sy1,
                q.v1.z(),
                q.u1,
                q.v1t,
                sx2,
                sy2,
                q.v2.z(),
                q.u2,
                q.v2t,
                shade,
                bufSize,
                texPixels,
                texW,
                texH,
                colorBuf,
                depthBuf,
                translucentPass);
        rasterizeTriangle(
                sx0,
                sy0,
                q.v0.z(),
                q.u0,
                q.v0t,
                sx2,
                sy2,
                q.v2.z(),
                q.u2,
                q.v2t,
                sx3,
                sy3,
                q.v3.z(),
                q.u3,
                q.v3t,
                shade,
                bufSize,
                texPixels,
                texW,
                texH,
                colorBuf,
                depthBuf,
                translucentPass);
    }

    private static void rasterizeTriangle(
            double x0,
            double y0,
            double z0,
            double u0,
            double v0,
            double x1,
            double y1,
            double z1,
            double u1,
            double v1,
            double x2,
            double y2,
            double z2,
            double u2,
            double v2,
            double shade,
            int bufSize,
            int[] texPixels,
            int texW,
            int texH,
            int[] colorBuf,
            double[] depthBuf,
            boolean translucentPass) {
        double area = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0);
        if (Math.abs(area) < 1e-6) return;
        double invArea = 1.0 / area;

        int minX = Math.max(0, (int) Math.floor(Math.min(x0, Math.min(x1, x2))));
        int maxX = Math.min(bufSize - 1, (int) Math.ceil(Math.max(x0, Math.max(x1, x2))));
        int minY = Math.max(0, (int) Math.floor(Math.min(y0, Math.min(y1, y2))));
        int maxY = Math.min(bufSize - 1, (int) Math.ceil(Math.max(y0, Math.max(y1, y2))));

        for (int py = minY; py <= maxY; py++) {
            double cy = py + 0.5;
            int rowOffset = py * bufSize;
            for (int px = minX; px <= maxX; px++) {
                double cx = px + 0.5;
                double w0 = ((x1 - cx) * (y2 - cy) - (x2 - cx) * (y1 - cy)) * invArea;
                double w1 = ((x2 - cx) * (y0 - cy) - (x0 - cx) * (y2 - cy)) * invArea;
                double w2 = 1.0 - w0 - w1;
                if (w0 < -1e-4 || w1 < -1e-4 || w2 < -1e-4) continue;

                double z = w0 * z0 + w1 * z1 + w2 * z2;
                int idx = rowOffset + px;
                if (z <= depthBuf[idx]) continue;

                double u = w0 * u0 + w1 * u1 + w2 * u2;
                double v = w0 * v0 + w1 * v1 + w2 * v2;
                int tx = clamp((int) Math.floor(u), 0, texW - 1);
                int ty = clamp((int) Math.floor(v), 0, texH - 1);
                int argb = texPixels[ty * texW + tx];
                int a = (argb >>> 24) & 0xFF;
                if (a == 0) continue;

                if (!translucentPass) {
                    if (a < 250) continue;
                    int r = clamp((int) Math.round(((argb >>> 16) & 0xFF) * shade), 0, 255);
                    int g = clamp((int) Math.round(((argb >>> 8) & 0xFF) * shade), 0, 255);
                    int b = clamp((int) Math.round((argb & 0xFF) * shade), 0, 255);
                    depthBuf[idx] = z;
                    colorBuf[idx] = (0xFF << 24) | (r << 16) | (g << 8) | b;
                } else {
                    if (a >= 250) continue;
                    int sr = clamp((int) Math.round(((argb >>> 16) & 0xFF) * shade), 0, 255);
                    int sg = clamp((int) Math.round(((argb >>> 8) & 0xFF) * shade), 0, 255);
                    int sb = clamp((int) Math.round((argb & 0xFF) * shade), 0, 255);
                    colorBuf[idx] =
                            blendOver(colorBuf[idx], (a << 24) | (sr << 16) | (sg << 8) | sb);
                }
            }
        }
    }

    private static int blendOver(int dst, int src) {
        double sa = ((src >>> 24) & 0xFF) / 255.0;
        double da = ((dst >>> 24) & 0xFF) / 255.0;
        double outA = sa + da * (1.0 - sa);
        if (outA < 1e-6) return 0;

        double sr = (src >>> 16) & 0xFF, sg = (src >>> 8) & 0xFF, sb = src & 0xFF;
        double dr = (dst >>> 16) & 0xFF, dg = (dst >>> 8) & 0xFF, db = dst & 0xFF;

        int r = clamp((int) Math.round((sr * sa + dr * da * (1.0 - sa)) / outA), 0, 255);
        int g = clamp((int) Math.round((sg * sa + dg * da * (1.0 - sa)) / outA), 0, 255);
        int b = clamp((int) Math.round((sb * sa + db * da * (1.0 - sa)) / outA), 0, 255);
        int a = clamp((int) Math.round(outA * 255.0), 0, 255);

        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static BufferedImage downsamplePremultiplied(int[] ssBuf, int ssSize, int outSize) {
        BufferedImage out = new BufferedImage(outSize, outSize, BufferedImage.TYPE_INT_ARGB);
        int factor = ssSize / outSize;
        int samples = factor * factor;

        for (int y = 0; y < outSize; y++) {
            for (int x = 0; x < outSize; x++) {
                double aSum = 0, rSum = 0, gSum = 0, bSum = 0;

                for (int dy = 0; dy < factor; dy++) {
                    int row = (y * factor + dy) * ssSize + (x * factor);
                    for (int dx = 0; dx < factor; dx++) {
                        int argb = ssBuf[row + dx];
                        int a = (argb >>> 24) & 0xFF;
                        if (a == 0) continue;

                        double af = a / 255.0;
                        aSum += af;
                        rSum += ((argb >>> 16) & 0xFF) * af;
                        gSum += ((argb >>> 8) & 0xFF) * af;
                        bSum += (argb & 0xFF) * af;
                    }
                }

                double avgA = aSum / samples;
                if (avgA < 0.004) {
                    out.setRGB(x, y, 0);
                } else {
                    int r = clamp((int) Math.round(rSum / aSum), 0, 255);
                    int g = clamp((int) Math.round(gSum / aSum), 0, 255);
                    int b = clamp((int) Math.round(bSum / aSum), 0, 255);
                    int a = clamp((int) Math.round(avgA * 255.0), 0, 255);
                    out.setRGB(x, y, (a << 24) | (r << 16) | (g << 8) | b);
                }
            }
        }

        return out;
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : Math.min(v, hi);
    }
}
