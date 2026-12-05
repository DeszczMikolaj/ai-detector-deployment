package detector.admin.persistence.ml;

/** Stan uruchomienia douczania (rys. 20); zgodny z RunStatus rekordów widoków panelu. */
public enum RunStatus {
    QUEUED, VALIDATING, GENERATING, EXTRACTING, TRAINING, EVALUATING, AWAITING_DECISION, PROMOTING, PROMOTED, REJECTED, FAILED, CANCELLED
}
