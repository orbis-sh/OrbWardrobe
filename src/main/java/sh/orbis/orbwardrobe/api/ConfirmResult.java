package sh.orbis.orbwardrobe.api;

public record ConfirmResult(boolean allowed, String errorMessage) {
    public static ConfirmResult accept() {
        return new ConfirmResult(true, null);
    }

    public static ConfirmResult reject(String reason) {
        return new ConfirmResult(false, reason);
    }
}
