package vn.vifarm.core.telemetry;

class IngestRejectedException extends IllegalArgumentException {
    private final String reasonCode;

    IngestRejectedException(String reasonCode, String message) {
        super(message);
        this.reasonCode = reasonCode;
    }

    String reasonCode() {
        return reasonCode;
    }
}
