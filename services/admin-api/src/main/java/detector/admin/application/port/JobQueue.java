package detector.admin.application.port;

/** Kolejki AWS Batch (ADR-0010): {@code SPOT} — domyślna, {@code ONDEMAND} — tryb awaryjny. */
public enum JobQueue {
    SPOT,
    ONDEMAND
}
