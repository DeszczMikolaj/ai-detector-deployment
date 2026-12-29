package detector.admin.application.view;

/** Stan wydania usługi oceny; najwyżej jedno {@link #RUNNING} naraz. */
public enum ReleaseStatus {
    RUNNING,
    SUCCEEDED,
    FAILED
}
