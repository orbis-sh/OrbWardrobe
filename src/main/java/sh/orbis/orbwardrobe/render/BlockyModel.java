package sh.orbis.orbwardrobe.render;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class BlockyModel {
    public record Vec3(double x, double y, double z) {
        public static final Vec3 ZERO = new Vec3(0, 0, 0);
        public static final Vec3 ONE = new Vec3(1, 1, 1);

        public Vec3 add(Vec3 o) {
            return new Vec3(x + o.x, y + o.y, z + o.z);
        }

        public Vec3 sub(Vec3 o) {
            return new Vec3(x - o.x, y - o.y, z - o.z);
        }

        public Vec3 scale(double s) {
            return new Vec3(x * s, y * s, z * s);
        }

        public Vec3 mul(Vec3 o) {
            return new Vec3(x * o.x, y * o.y, z * o.z);
        }

        public double dot(Vec3 o) {
            return x * o.x + y * o.y + z * o.z;
        }

        public Vec3 cross(Vec3 o) {
            return new Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x);
        }

        public Vec3 normalize() {
            double len = Math.sqrt(x * x + y * y + z * z);
            return len < 1e-12 ? ZERO : new Vec3(x / len, y / len, z / len);
        }
    }

    public record Quat(double x, double y, double z, double w) {
        public static final Quat IDENTITY = new Quat(0, 0, 0, 1);

        public Quat normalized() {
            double len = Math.sqrt(x * x + y * y + z * z + w * w);
            return len < 1e-12 ? IDENTITY : new Quat(x / len, y / len, z / len, w / len);
        }

        public Quat mul(Quat o) {
            return new Quat(
                    w * o.x + x * o.w + y * o.z - z * o.y,
                    w * o.y - x * o.z + y * o.w + z * o.x,
                    w * o.z + x * o.y - y * o.x + z * o.w,
                    w * o.w - x * o.x - y * o.y - z * o.z);
        }

        public Vec3 rotate(Vec3 v) {
            double tx = 2.0 * (y * v.z - z * v.y);
            double ty = 2.0 * (z * v.x - x * v.z);
            double tz = 2.0 * (x * v.y - y * v.x);
            return new Vec3(
                    v.x + w * tx + (y * tz - z * ty),
                    v.y + w * ty + (z * tx - x * tz),
                    v.z + w * tz + (x * ty - y * tx));
        }
    }

    public record FaceLayout(
            int offsetX, int offsetY, boolean mirrorX, boolean mirrorY, int angle) {}

    public record Shape(
            String type,
            Vec3 offset,
            Vec3 stretch,
            Vec3 size,
            String quadNormal,
            boolean isPiece,
            boolean visible,
            boolean doubleSided,
            String shadingMode,
            Map<String, FaceLayout> textureLayout) {}

    public record Node(
            String name, Vec3 position, Quat orientation, Shape shape, List<Node> children) {}

    public record BoneTransform(Vec3 worldPivot, Quat worldOrientation, Vec3 shapeOffset) {}

    private final List<Node> rootNodes;

    public BlockyModel(List<Node> rootNodes) {
        this.rootNodes = rootNodes;
    }

    public List<Node> rootNodes() {
        return rootNodes;
    }

    public static BlockyModel parse(byte[] utf8Json) {
        return parse(new String(utf8Json, StandardCharsets.UTF_8));
    }

    public static BlockyModel parse(String json) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        return new BlockyModel(parseNodes(root.getAsJsonArray("nodes")));
    }

    public Map<String, BoneTransform> computeSkeleton() {
        Map<String, BoneTransform> bones = new HashMap<>();
        collectSkeleton(rootNodes, Vec3.ZERO, Quat.IDENTITY, Vec3.ZERO, bones);
        return Collections.unmodifiableMap(bones);
    }

    private static void collectSkeleton(
            List<Node> nodes,
            Vec3 parentPivot,
            Quat parentQuat,
            Vec3 parentOffset,
            Map<String, BoneTransform> bones) {
        for (Node node : nodes) {
            Vec3 worldPivot = parentPivot.add(parentQuat.rotate(parentOffset.add(node.position())));
            Quat worldQuat = parentQuat.mul(node.orientation()).normalized();
            Vec3 offset = node.shape() != null ? node.shape().offset() : Vec3.ZERO;
            if (node.name() != null && !node.name().isEmpty()) {
                bones.putIfAbsent(node.name(), new BoneTransform(worldPivot, worldQuat, offset));
            }
            collectSkeleton(node.children(), worldPivot, worldQuat, offset, bones);
        }
    }

    private static List<Node> parseNodes(JsonArray arr) {
        if (arr == null || arr.isEmpty()) return List.of();

        List<Node> list = new ArrayList<>(arr.size());

        for (JsonElement el : arr) {
            if (!el.isJsonObject()) continue;

            JsonObject obj = el.getAsJsonObject();
            String name = getString(obj, "name", "");
            Vec3 pos = parseVec3(obj.getAsJsonObject("position"), Vec3.ZERO);
            Quat ori = parseQuat(obj.getAsJsonObject("orientation"));
            Shape shape = parseShape(obj.getAsJsonObject("shape"));
            List<Node> children = parseNodes(obj.getAsJsonArray("children"));

            list.add(new Node(name, pos, ori, shape, children));
        }

        return List.copyOf(list);
    }

    private static Shape parseShape(JsonObject obj) {
        if (obj == null) {
            return new Shape(
                    "none", Vec3.ZERO, Vec3.ONE, Vec3.ZERO, "+Z", false, true, false, "flat",
                    Map.of());
        }

        String type = getString(obj, "type", "none");
        Vec3 offset = parseVec3(obj.getAsJsonObject("offset"), Vec3.ZERO);
        Vec3 stretch = parseVec3(obj.getAsJsonObject("stretch"), Vec3.ONE);
        boolean visible = getBool(obj, "visible", true);
        boolean doubleSided = getBool(obj, "doubleSided", false);
        String shadingMode = getString(obj, "shadingMode", "flat");

        JsonObject settings = obj.getAsJsonObject("settings");
        Vec3 size =
                settings != null
                        ? parseVec3(settings.getAsJsonObject("size"), Vec3.ZERO)
                        : Vec3.ZERO;
        String quadNormal = settings != null ? getString(settings, "normal", "+Z") : "+Z";
        boolean isPiece = settings != null && getBool(settings, "isPiece", false);

        Map<String, FaceLayout> layouts = new LinkedHashMap<>();
        JsonObject tl = obj.getAsJsonObject("textureLayout");

        if (tl != null) {
            for (Map.Entry<String, JsonElement> entry : tl.entrySet()) {
                if (!entry.getValue().isJsonObject()) continue;

                JsonObject fl = entry.getValue().getAsJsonObject();
                JsonObject fOff = fl.getAsJsonObject("offset");
                JsonObject fMir = fl.getAsJsonObject("mirror");

                int ox = fOff != null ? getInt(fOff, "x", 0) : 0;
                int oy = fOff != null ? getInt(fOff, "y", 0) : 0;
                boolean mx = fMir != null && getBool(fMir, "x", false);
                boolean my = fMir != null && getBool(fMir, "y", false);
                int angle = getInt(fl, "angle", 0);

                layouts.put(entry.getKey(), new FaceLayout(ox, oy, mx, my, angle));
            }
        }

        return new Shape(
                type,
                offset,
                stretch,
                size,
                quadNormal,
                isPiece,
                visible,
                doubleSided,
                shadingMode,
                Collections.unmodifiableMap(layouts));
    }

    private static Vec3 parseVec3(JsonObject obj, Vec3 fallback) {
        if (obj == null) return fallback;
        return new Vec3(
                getDouble(obj, "x", fallback.x),
                getDouble(obj, "y", fallback.y),
                getDouble(obj, "z", fallback.z));
    }

    private static Quat parseQuat(JsonObject obj) {
        if (obj == null) return Quat.IDENTITY;
        return new Quat(
                        getDouble(obj, "x", 0),
                        getDouble(obj, "y", 0),
                        getDouble(obj, "z", 0),
                        getDouble(obj, "w", 1))
                .normalized();
    }

    private static String getString(JsonObject o, String key, String def) {
        JsonElement e = o.get(key);
        return e != null && !e.isJsonNull() ? e.getAsString() : def;
    }

    private static boolean getBool(JsonObject o, String key, boolean def) {
        JsonElement e = o.get(key);
        return e != null && !e.isJsonNull() ? e.getAsBoolean() : def;
    }

    private static int getInt(JsonObject o, String key, int def) {
        JsonElement e = o.get(key);
        return e != null && !e.isJsonNull() ? (int) Math.round(e.getAsDouble()) : def;
    }

    private static double getDouble(JsonObject o, String key, double def) {
        JsonElement e = o.get(key);
        return e != null && !e.isJsonNull() ? e.getAsDouble() : def;
    }
}
