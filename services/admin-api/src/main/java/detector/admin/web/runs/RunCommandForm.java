package detector.admin.web.runs;

/**
 * Formularz potwierdzenia polecenia na uruchomieniu: w oknie dialogowym albo na osobnej stronie (bez JavaScriptu).
 *
 * @param action    fragment kluczy komunikatów {@code runs.<action>.*}: {@link #CANCEL} albo {@link #RETRY}
 * @param backUrl   strona, na którą prowadzi „Anuluj” poza oknem
 * @param formError komunikat konfliktu albo {@code null}
 */
public record RunCommandForm(String action, long runId, String postUrl, String backUrl, String formError) {

    static final String CANCEL = "cancel";
    static final String RETRY = "retry";

    static RunCommandForm cancel(long runId) {
        return new RunCommandForm(CANCEL, runId, "/admin/runs/" + runId + "/cancel", "/admin/runs/" + runId, null);
    }

    static RunCommandForm retry(long runId) {
        return new RunCommandForm(RETRY, runId, "/admin/runs/" + runId + "/chunks/retry",
                "/admin/runs/" + runId + "/jobs", null);
    }

    RunCommandForm withError(String message) {
        return new RunCommandForm(action, runId, postUrl, backUrl, message);
    }

    /** Anulowania nie da się cofnąć, więc przycisk jest oznaczony jako niebezpieczny. */
    public boolean danger() {
        return CANCEL.equals(action);
    }

    public String formId() {
        return action + "-form";
    }

    public String dialogId() {
        return action + "-dialog";
    }
}
