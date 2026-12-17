package detector.admin.application.view;

/** Kod sprawdzenia próbki ({@code core.sample_check.check_code}, schemat R02). */
public enum CheckCode {
    TOKEN_RANGE,
    LANGUAGE_PL,
    ENCODING,
    EXACT_DUPLICATE,
    TEST_SET_DUPLICATE,
    LICENSE_DECLARED,
    MANUAL_REVIEW
}
